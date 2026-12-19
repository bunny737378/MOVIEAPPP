package wot.kairo.provider.controller

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.util.Log
import com.lagradost.cloudstream3.CommonActivity
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.network.CloudflareSession
import com.lagradost.cloudstream3.network.CloudflareVerifier
import com.lagradost.cloudstream3.plugins.SitePlugin
import com.lagradost.cloudstream3.ui.settings.extensions.RepositoryData
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.Qualities
import wot.kairo.provider.data.AddSourceOutcome
import wot.kairo.provider.data.AniSkipClient
import wot.kairo.provider.data.CacheBreakdown
import wot.kairo.provider.data.CacheCategory
import wot.kairo.provider.data.HomeLoadResult
import wot.kairo.provider.data.HomeSection
import wot.kairo.provider.data.InstalledPluginInfo
import wot.kairo.provider.data.MainPageRef
import wot.kairo.provider.data.MediaCardItem
import wot.kairo.provider.data.MetaEpisodeItem
import wot.kairo.provider.data.MetaUiData
import wot.kairo.provider.data.PageLoadResult
import wot.kairo.provider.data.ProviderInfo
import wot.kairo.provider.data.ProviderSearchGroup
import wot.kairo.provider.data.RepoInfo
import wot.kairo.provider.data.SitePluginInfo
import wot.kairo.provider.data.SkipSegmentInfo
import wot.kairo.provider.data.StreamServerItem
import wot.kairo.provider.data.StremioAddonInfo
import wot.kairo.provider.data.SubtitleTrackItem
import wot.kairo.provider.data.TmdbSuggestion
import wot.kairo.provider.data.TmdbSuggestionsApi
import wot.kairo.provider.data.toMainPageRef
import wot.kairo.provider.data.toMediaCardItem
import wot.kairo.provider.data.toMetaUiData
import okhttp3.OkHttpClient
import wot.kairo.provider.engine.AddSourceResult
import wot.kairo.provider.engine.ExtensionController
import wot.kairo.provider.engine.InstalledExtensionInfo
import wot.kairo.provider.engine.PluginIconCache
import wot.kairo.provider.engine.ProviderEntry
import wot.kairo.provider.engine.abbreviateProviderName
import wot.kairo.provider.stremio.StremioAddonRecord
import wot.kairo.provider.stremio.StremioClient
import wot.kairo.provider.stremio.StremioMainApiAdapter
import wot.kairo.provider.stremio.StremioRepository
import wot.kairo.provider.stremio.StremioStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Collections
import javax.net.ssl.SSLHandshakeException

/**
 * Single authoritative entry point between `:app` and `:provider`.
 * All provider setup, extension engine state, network calls, parsing, and Stremio/CloudStream execution
 * live behind this controller so `:app` interacts only with clean domain models.
 */
object ProviderController {
    private const val TAG = "ProviderController"
    const val DNS_PREF_KEY = "dns_pref"

    private val facadeScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val isBooting: StateFlow<Boolean>
        get() = ExtensionController.isBooting

    val loadingRepos: StateFlow<Set<String>>
        get() = ExtensionController.loadingRepos

    val isPreloadingRepos: StateFlow<Boolean>
        get() = ExtensionController.isPreloadingRepos

    val installingKeys: StateFlow<Set<String>>
        get() = ExtensionController.installingKeys

    val cloudflarePendingUrl: StateFlow<String?>
        get() = CloudflareVerifier.pendingVerificationUrl

    val cloudflareVerificationCounter: StateFlow<Long>
        get() = CloudflareVerifier.verificationCompleteCounter

    val repositories: StateFlow<List<RepoInfo>> = ExtensionController.repositories
        .map { list -> list.map { it.toRepoInfo() } }
        .stateIn(facadeScope, SharingStarted.Eagerly, emptyList())

    val repoPlugins: StateFlow<Map<String, List<SitePluginInfo>>> = ExtensionController.repoPlugins
        .map { map ->
            map.mapValues { (repoUrl, plugins) ->
                plugins.map { it.toSitePluginInfo(repoUrl) }
            }
        }
        .stateIn(facadeScope, SharingStarted.Eagerly, emptyMap())

    val loadedProviders: StateFlow<List<ProviderInfo>> = ExtensionController.loadedProviders
        .map { list -> list.map { it.toProviderInfo() } }
        .stateIn(facadeScope, SharingStarted.Eagerly, emptyList())

    val activeProvider: StateFlow<ProviderInfo?> = ExtensionController.activeProvider
        .map { it?.toProviderInfo() }
        .stateIn(facadeScope, SharingStarted.Eagerly, null)

    val installedPlugins: StateFlow<List<InstalledPluginInfo>> = ExtensionController.installedPlugins
        .map { list -> list.map { it.toInstalledPluginInfo() } }
        .stateIn(facadeScope, SharingStarted.Eagerly, emptyList())

    val stremioAddons: StateFlow<List<StremioAddonInfo>> = ExtensionController.stremioAddons
        .map { list -> list.map { it.toStremioAddonInfo() } }
        .stateIn(facadeScope, SharingStarted.Eagerly, emptyList())

    fun attachActivity(activity: Activity) {
        runCatching { CommonActivity.setActivityInstance(activity) }
    }

    fun detachActivity(activity: Activity) {
        runCatching {
            if (CommonActivity.activity === activity) {
                CommonActivity.setActivityInstance(null)
            }
        }
    }

    fun shouldAllowPluginDialogNow(): Boolean =
        System.currentTimeMillis() <= ExtensionController.pluginSettingsAllowedUntilMs

    suspend fun initialize(context: Context) {
        ExtensionController.initialize(context)
    }

    fun reinitNetworkClients(context: Context) {
        ExtensionController.reinitNetworkClients(context)
    }

    fun playbackOkHttpClient(): OkHttpClient = com.lagradost.cloudstream3.app.baseClient

    fun clearHttpCache(context: Context): Long =
        ExtensionController.clearHttpCache(context)

    fun getCacheBreakdown(context: Context): CacheBreakdown =
        ExtensionController.getCacheBreakdown(context)

    fun clearCacheCategory(context: Context, category: CacheCategory): Long =
        ExtensionController.clearCacheCategory(context, category)

    fun clearMetaItemCache(urls: Collection<String>) {
        ExtensionController.clearMetaItemCache(urls)
    }

    fun clearPlayerTempCaches(context: Context) {
        ExtensionController.clearPlayerTempCaches(context)
    }

    fun autoClearTempCaches(context: Context, maxAgeMs: Long = 1000L * 60L * 60L * 6L): Long =
        ExtensionController.autoClearTempCaches(context, maxAgeMs)

    suspend fun fetchAniSkipSegments(
        title: String,
        episodeNumber: Int,
        year: Int? = null,
        metaUrl: String? = null,
        isAnimeLike: Boolean = true
    ): List<SkipSegmentInfo> = AniSkipClient.fetchSkipSegments(
        title = title,
        episodeNumber = episodeNumber,
        year = year,
        metaUrl = metaUrl,
        isAnimeLike = isAnimeLike
    )

    fun cancelRepoPreload() {
        ExtensionController.cancelRepoPreload()
    }

    fun selectProvider(providerKey: String) {
        val entry = ExtensionController.getProviderByKey(providerKey) ?: return
        ExtensionController.selectProvider(entry)
    }

    fun getProviderByKey(providerKey: String?): ProviderInfo? =
        ExtensionController.getProviderByKey(providerKey)?.toProviderInfo()

    fun isPluginInstalled(repoUrl: String, internalName: String, pluginUrl: String): Boolean =
        ExtensionController.isPluginInstalled(repoUrl, internalName, pluginUrl)

    fun installedVersion(repoUrl: String, internalName: String, pluginUrl: String): Int? =
        ExtensionController.installedVersion(repoUrl, internalName, pluginUrl)

    suspend fun preloadAllRepositories(force: Boolean = false) {
        ExtensionController.preloadAllRepositories(force = force)
    }

    suspend fun addSourceFromInput(context: Context, rawInput: String): Result<AddSourceOutcome> {
        return ExtensionController.addSourceFromInput(context, rawInput).map { res ->
            when (res) {
                is AddSourceResult.RepositoryAdded -> AddSourceOutcome.RepositoryAdded(
                    repository = res.repository.toRepoInfo(),
                    plugins = res.plugins.map { it.toSitePluginInfo(res.repository.url) },
                    addedChildRepos = res.addedChildRepos,
                    isMetaRepoSynced = res.isMetaRepoSynced
                )
                is AddSourceResult.DirectPluginInstalled -> AddSourceOutcome.DirectPluginInstalled(
                    pluginName = res.pluginName,
                    addedApis = res.addedApis,
                    addedRepos = res.addedRepos,
                    wasUpdate = res.wasUpdate
                )
            }
        }
    }

    suspend fun loadRepositoryPlugins(repoUrl: String, force: Boolean = false): Result<List<SitePluginInfo>> {
        val repoData = ExtensionController.repositories.value.firstOrNull { it.url == repoUrl }
            ?: RepositoryData(iconUrl = null, name = repoUrl.substringAfterLast('/'), url = repoUrl)
        return ExtensionController.loadRepositoryPlugins(repoData, force = force)
            .map { list -> list.map { it.toSitePluginInfo(repoUrl) } }
    }

    suspend fun installPlugin(context: Context, plugin: SitePluginInfo): Result<String> {
        val sitePlugin = ExtensionController.repoPlugins.value[plugin.repoUrl]
            ?.firstOrNull { it.internalName == plugin.internalName && it.url == plugin.url }
            ?: SitePlugin(
                url = plugin.url,
                status = plugin.status,
                version = plugin.version,
                apiVersion = 1,
                name = plugin.name,
                internalName = plugin.internalName,
                authors = emptyList(),
                description = plugin.description,
                repositoryUrl = plugin.repoUrl,
                language = plugin.language,
                iconUrl = plugin.iconUrl,
                tvTypes = plugin.tvTypes,
                fileSize = null,
                fileHash = null
            )
        return ExtensionController.installPlugin(context, plugin.repoUrl, sitePlugin)
    }

    suspend fun uninstallPlugin(filePath: String): Result<Unit> =
        ExtensionController.uninstallPlugin(filePath)

    suspend fun uninstallPlugin(context: Context, repoUrl: String, internalName: String): Result<Unit> =
        ExtensionController.uninstallPlugin(context, repoUrl, internalName)

    suspend fun removeRepository(context: Context, repoUrl: String): Result<Unit> =
        ExtensionController.removeRepository(context, repoUrl)

    fun openPluginSettings(context: Context, filePath: String): Result<Unit> =
        ExtensionController.openPluginSettings(context, filePath)

    suspend fun addStremioAddon(context: Context, rawUrl: String): Result<StremioAddonInfo> =
        ExtensionController.addStremioAddon(context, rawUrl).map { it.toStremioAddonInfo() }

    suspend fun refreshStremioAddon(context: Context, manifestUrl: String): Result<StremioAddonInfo> =
        ExtensionController.refreshStremioAddon(context, manifestUrl).map { it.toStremioAddonInfo() }

    fun toggleStremioAddon(context: Context, manifestUrl: String): Boolean =
        ExtensionController.toggleStremioAddon(context, manifestUrl)

    fun removeStremioAddon(context: Context, manifestUrl: String) {
        ExtensionController.removeStremioAddon(context, manifestUrl)
    }

    fun normalizeStremioManifestUrl(rawUrl: String): String? =
        StremioClient.normalizeManifestUrl(rawUrl)

    fun configureStremioUrlFromRawInput(rawUrl: String): String? =
        StremioClient.configureUrlFromRawInput(rawUrl)

    fun getCachedIconPath(context: Context, url: String?): String? =
        PluginIconCache.getCachedIconFile(context, url)?.absolutePath

    fun abbreviateName(name: String): String = abbreviateProviderName(name)

    // ==================== CLOUDFLARE FACADE ====================

    fun cloudflareHostOf(url: String): String? = CloudflareSession.hostOf(url)

    fun cloudflareClearanceFor(url: String): String? = CloudflareVerifier.clearanceFor(url)

    fun cloudflareUserAgent(): String = CloudflareSession.effectiveUserAgent()

    fun isCloudflareChallengeTitle(title: String?): Boolean = CloudflareVerifier.isChallengeTitle(title)

    fun onCloudflareSolved(url: String) = CloudflareVerifier.onInteractiveSolved(url)

    fun dismissCloudflareVerification() = CloudflareVerifier.dismissVerification()

    // ==================== HOME / CATALOG API ====================

    suspend fun loadHomePageBatched(
        providerKey: String,
        onBatchLoaded: suspend (HomeLoadResult) -> Unit
    ): HomeLoadResult = withContext(Dispatchers.IO) {
        val entry = ExtensionController.getProviderByKey(providerKey)
            ?: return@withContext HomeLoadResult(
                featuredItems = emptyList(),
                sections = emptyList(),
                errorMessage = "Provider is not loaded."
            )
        val api = entry.api
        if (!api.hasMainPage) {
            return@withContext HomeLoadResult(
                featuredItems = emptyList(),
                sections = emptyList(),
                errorMessage = "${entry.shortDisplayName} does not expose a home feed. Try searching instead."
            )
        }

        val pages: List<MainPageData> = api.mainPage.ifEmpty {
            listOf(MainPageData(name = "Featured", data = "", horizontalImages = false))
        }

        val fetchedSections = mutableListOf<HomeSection>()
        var lastError: String? = null

        for (batch in pages.chunked(3)) {
            val batchResults = coroutineScope {
                batch.map { pageData ->
                    async {
                        try {
                            val req = MainPageRequest(
                                name = pageData.name,
                                data = pageData.data,
                                horizontalImages = pageData.horizontalImages
                            )
                            val response = withTimeoutOrNull(45_000L) {
                                api.getMainPage(1, req)
                            }
                            if (response != null) {
                                response.items.mapNotNull { homeList ->
                                    val items = homeList.list.map {
                                        it.toMediaCardItem(
                                            isHorizontal = homeList.isHorizontalImages || pageData.horizontalImages,
                                            apiKey = entry.key
                                        )
                                    }.distinctBy { it.url }
                                    if (items.isEmpty()) null else HomeSection(
                                        id = "${entry.key}_${pageData.name}_${homeList.name}",
                                        title = homeList.name.ifBlank { pageData.name.ifBlank { "Featured" } },
                                        items = items,
                                        isHorizontal = homeList.isHorizontalImages || pageData.horizontalImages,
                                        mainPageRef = pageData.toMainPageRef(),
                                        hasNext = response.hasNext
                                    )
                                }
                            } else {
                                emptyList()
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (t: Throwable) {
                            Log.w(TAG, "Page load failed for ${entry.displayName}/${pageData.name}", t)
                            lastError = formatFriendlyError(t, entry.shortDisplayName)
                            emptyList()
                        }
                    }
                }.awaitAll().flatten()
            }

            if (batchResults.isNotEmpty()) {
                fetchedSections.addAll(batchResults)
                val deduped = fetchedSections.distinctBy { it.title }
                val featured = deduped.firstOrNull()?.items?.take(7).orEmpty()
                onBatchLoaded(
                    HomeLoadResult(
                        featuredItems = featured,
                        sections = deduped,
                        errorMessage = null
                    )
                )
            }
        }

        val finalSections = fetchedSections.distinctBy { it.title }
        val finalFeatured = finalSections.firstOrNull()?.items?.take(7).orEmpty()
        HomeLoadResult(
            featuredItems = finalFeatured,
            sections = finalSections,
            errorMessage = if (finalSections.isEmpty()) {
                lastError ?: "No titles returned by ${entry.shortDisplayName}. Tap Retry or switch providers."
            } else null
        )
    }

    suspend fun loadHomeCategoryPage(
        apiKey: String,
        apiName: String,
        mainPageRef: MainPageRef,
        page: Int
    ): PageLoadResult = withContext(Dispatchers.IO) {
        val api = ExtensionController.resolveApi(apiKey, apiName)
            ?: return@withContext PageLoadResult(emptyList(), hasNext = false)
        val req = MainPageRequest(
            name = mainPageRef.name,
            data = mainPageRef.data,
            horizontalImages = mainPageRef.horizontalImages
        )
        val resp = withTimeoutOrNull(35_000L) { api.getMainPage(page, req) }
        val newItems = resp?.items?.flatMap { hl ->
            hl.list.map {
                it.toMediaCardItem(isHorizontal = hl.isHorizontalImages, apiKey = apiKey)
            }
        }.orEmpty()
        PageLoadResult(
            items = newItems,
            hasNext = resp?.hasNext == true && newItems.isNotEmpty()
        )
    }

    // ==================== SEARCH & SUGGESTIONS API ====================

    suspend fun suggestTmdb(query: String, limit: Int = 8): List<TmdbSuggestion> =
        TmdbSuggestionsApi.suggest(query, limit)

    fun supportsQuickSearch(providerKey: String?): Boolean {
        val entry = ExtensionController.getProviderByKey(providerKey) ?: return false
        return entry.api.hasQuickSearch
    }

    suspend fun quickSearch(providerKey: String, query: String): List<MediaCardItem> =
        withContext(Dispatchers.IO) {
            val entry = ExtensionController.getProviderByKey(providerKey) ?: return@withContext emptyList()
            if (!entry.api.hasQuickSearch) return@withContext emptyList()
            val res = withTimeoutOrNull(12_000L) { entry.api.quickSearch(query) }
            res.orEmpty()
                .map { it.toMediaCardItem(apiKey = entry.key) }
                .distinctBy { it.url }
                .take(8)
        }

    suspend fun searchProvider(
        apiKey: String?,
        apiName: String?,
        query: String,
        page: Int
    ): PageLoadResult = withContext(Dispatchers.IO) {
        val entry = ExtensionController.resolveProvider(apiKey, apiName)
        val api = entry?.api ?: ExtensionController.resolveApi(apiKey, apiName)
            ?: return@withContext PageLoadResult(emptyList(), hasNext = false)
        val resolvedKey = entry?.key ?: apiKey.orEmpty()
        val resp = withTimeoutOrNull(45_000L) { api.search(query, page) }
        val items = resp?.items
            ?.map { it.toMediaCardItem(apiKey = resolvedKey) }
            ?.distinctBy { it.url }
            .orEmpty()
        PageLoadResult(
            items = items,
            hasNext = resp?.hasNext == true && items.isNotEmpty()
        )
    }

    suspend fun searchAllProvidersRealtime(
        query: String,
        onGroupFound: suspend (ProviderSearchGroup) -> Unit
    ) = withContext(Dispatchers.IO) {
        val providers = ExtensionController.loadedProviders.value
        if (providers.isEmpty()) return@withContext

        coroutineScope {
            providers.map { entry ->
                async(Dispatchers.IO) {
                    try {
                        val respList = withTimeoutOrNull(35_000L) {
                            entry.api.search(query, 1)
                        }
                        val items = respList?.items
                            ?.map { it.toMediaCardItem(apiKey = entry.key) }
                            ?.distinctBy { it.url }
                            .orEmpty()
                        if (items.isNotEmpty()) {
                            onGroupFound(
                                ProviderSearchGroup(
                                    providerKey = entry.key,
                                    displayName = entry.shortDisplayName,
                                    apiName = entry.api.name,
                                    items = items,
                                    hasMore = respList?.hasNext == true
                                )
                            )
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        Log.w(TAG, "Global search error on ${entry.displayName}", t)
                    }
                }
            }.awaitAll()
        }
    }

    // ==================== META & STREAMS API ====================

    suspend fun loadMeta(item: MediaCardItem): MetaUiData = withContext(Dispatchers.IO) {
        val entry = ExtensionController.resolveProvider(item.apiKey, item.apiName)
        val api = entry?.api ?: ExtensionController.resolveApi(item.apiKey, item.apiName)
            ?: throw IllegalStateException("Provider \"${abbreviateProviderName(item.apiName)}\" is not loaded. Check Providers tab.")

        val shortName = entry?.shortDisplayName ?: abbreviateProviderName(api.name)
        val response = withTimeoutOrNull(45_000L) {
            api.load(item.url)
        } ?: throw IllegalStateException("$shortName timed out or returned empty details. Tap Retry to try again.")

        val resolvedKey = entry?.key ?: ExtensionController.providerKeyOf(api)
        response.toMetaUiData(
            apiKey = resolvedKey,
            sourceDisplayName = shortName
        )
    }

    suspend fun loadStreamsRealtime(
        meta: MetaUiData,
        episode: MetaEpisodeItem?,
        onServerFound: suspend (StreamServerItem) -> Unit,
        onSubtitlesUpdated: suspend (List<SubtitleTrackItem>) -> Unit
    ) = withContext(Dispatchers.IO) {
        val api = ExtensionController.resolveApi(meta.apiKey, meta.apiName)
            ?: throw IllegalStateException("Provider is not loaded.")

        if (api is StremioMainApiAdapter) {
            loadStremioStreamsRealtime(
                adapter = api,
                meta = meta,
                episode = episode,
                onServerFound = onServerFound,
                onSubtitlesUpdated = onSubtitlesUpdated
            )
        } else {
            loadCloudStreamLinksRealtime(
                api = api,
                meta = meta,
                episode = episode,
                onServerFound = onServerFound,
                onSubtitlesUpdated = onSubtitlesUpdated
            )
        }
    }

    private suspend fun loadStremioStreamsRealtime(
        adapter: StremioMainApiAdapter,
        meta: MetaUiData,
        episode: MetaEpisodeItem?,
        onServerFound: suspend (StreamServerItem) -> Unit,
        onSubtitlesUpdated: suspend (List<SubtitleTrackItem>) -> Unit
    ) {
        val parsed = parseStremioUrl(meta.url)
        val stremioType = parsed?.first ?: if (meta.isMovieLike) "movie" else "series"
        val fallbackItemId = parsed?.second ?: meta.movieDataUrl.orEmpty()
        val videoId = episode?.data?.takeIf { it.isNotBlank() } ?: fallbackItemId
        if (videoId.isBlank()) return

        val enabledAddons = StremioRepository.getEnabledAddons()
        val collectedSubs = Collections.synchronizedList(mutableListOf<SubtitleTrackItem>())
        val seenSubUrls = Collections.synchronizedSet(HashSet<String>())

        fun registerSubtitles(items: List<SubtitleTrackItem>): List<SubtitleTrackItem> {
            var addedAny = false
            synchronized(collectedSubs) {
                items.forEach { sub ->
                    val key = sub.url.trim()
                    if (key.isNotBlank() && seenSubUrls.add(key)) {
                        collectedSubs.add(sub)
                        addedAny = true
                    }
                }
                return if (addedAny) collectedSubs.toList() else emptyList()
            }
        }

        coroutineScope {
            val subDeferred = async(Dispatchers.IO) {
                runCatching {
                    StremioClient.fetchSubtitles(
                        allEnabledAddons = enabledAddons,
                        type = stremioType,
                        videoId = videoId
                    ).mapIndexed { idx, s ->
                        SubtitleTrackItem(
                            id = s.id.ifBlank { "stremio_addon_sub_$idx" },
                            label = formatSubtitleLabel(s.lang),
                            language = s.lang,
                            url = s.url,
                            mimeType = inferSubtitleMimeType(s.url)
                        )
                    }
                }.getOrDefault(emptyList())
            }

            StremioClient.fetchStreamsRealtime(
                preferredAddon = adapter.addon,
                allEnabledAddons = enabledAddons,
                type = stremioType,
                videoId = videoId,
                onAddonStreams = { _, batch ->
                    val batchSubs = batch.flatMap { st ->
                        st.subtitles.mapIndexed { idx, sub ->
                            SubtitleTrackItem(
                                id = sub.id.ifBlank { "stremio_stream_sub_$idx" },
                                label = formatSubtitleLabel(sub.lang),
                                language = sub.lang,
                                url = sub.url,
                                mimeType = inferSubtitleMimeType(sub.url),
                                headers = st.headers
                            )
                        }
                    }
                    val updatedSubs = registerSubtitles(batchSubs)
                    if (updatedSubs.isNotEmpty()) {
                        onSubtitlesUpdated(updatedSubs)
                    }
                    batch.mapNotNull { it.toStreamServerItem() }.forEach { server ->
                        onServerFound(server)
                    }
                }
            )

            val addonSubs = subDeferred.await()
            val updatedSubs = registerSubtitles(addonSubs)
            if (updatedSubs.isNotEmpty()) {
                onSubtitlesUpdated(updatedSubs)
            }
        }
    }

    private suspend fun loadCloudStreamLinksRealtime(
        api: MainAPI,
        meta: MetaUiData,
        episode: MetaEpisodeItem?,
        onServerFound: suspend (StreamServerItem) -> Unit,
        onSubtitlesUpdated: suspend (List<SubtitleTrackItem>) -> Unit
    ) {
        val targets: List<Pair<String, String?>> = if (episode != null) {
            val subUrl = episode.subData?.trim()?.takeIf { it.isNotBlank() }
            val dubUrl = episode.dubData?.trim()?.takeIf { it.isNotBlank() }
            when {
                subUrl != null && dubUrl != null && subUrl != dubUrl ->
                    listOf(subUrl to "Sub", dubUrl to "Dub")
                subUrl != null ->
                    listOf(subUrl to if (episode.hasSub) "Sub" else null)
                dubUrl != null ->
                    listOf(dubUrl to if (episode.hasDub) "Dub" else null)
                else ->
                    listOf(
                        episode.data to when {
                            episode.hasSub && !episode.hasDub -> "Sub"
                            episode.hasDub && !episode.hasSub -> "Dub"
                            else -> null
                        }
                    )
            }
        } else {
            val movieData = meta.movieDataUrl?.takeIf { it.isNotBlank() } ?: meta.url
            listOf(movieData to null)
        }

        val uniqueSubKeys = Collections.synchronizedSet(HashSet<String>())
        val collectedSubs = Collections.synchronizedList(mutableListOf<SubtitleTrackItem>())

        coroutineScope {
            targets.map { (targetData, audioTag) ->
                async(Dispatchers.IO) {
                    if (targetData.isBlank()) return@async
                    withTimeoutOrNull(45_000L) {
                        runCatching {
                            api.loadLinks(
                                data = targetData,
                                isCasting = false,
                                subtitleCallback = { subFile ->
                                    val cleanSubUrl = subFile.url.trim()
                                    if (cleanSubUrl.isNotBlank() && uniqueSubKeys.add("${cleanSubUrl}::${subFile.lang}")) {
                                        val langCode = subFile.langTag?.takeIf { it.isNotBlank() } ?: subFile.lang
                                        val track = SubtitleTrackItem(
                                            id = "cs_sub_${collectedSubs.size}_${cleanSubUrl.hashCode()}",
                                            label = formatSubtitleLabel(subFile.lang.ifBlank { langCode }),
                                            language = langCode,
                                            url = cleanSubUrl,
                                            mimeType = inferSubtitleMimeType(cleanSubUrl),
                                            headers = subFile.headers.orEmpty()
                                        )
                                        val snapshot = synchronized(collectedSubs) {
                                            collectedSubs.add(track)
                                            collectedSubs.toList()
                                        }
                                        kotlinx.coroutines.runBlocking {
                                            onSubtitlesUpdated(snapshot)
                                        }
                                    }
                                },
                                callback = { link ->
                                    val subSnapshot = synchronized(collectedSubs) { collectedSubs.toList() }
                                    val item = link.toStreamServerItem(audioTag, subSnapshot)
                                    if (item != null) {
                                        kotlinx.coroutines.runBlocking {
                                            onServerFound(item)
                                        }
                                    }
                                }
                            )
                        }.onFailure { err ->
                            if (err is CancellationException) throw err
                            Log.w(TAG, "loadLinks error for $targetData", err)
                        }
                    }
                }
            }.awaitAll()
        }
    }

    private fun ExtractorLink.toStreamServerItem(
        audioTag: String?,
        currentSubs: List<SubtitleTrackItem>
    ): StreamServerItem? {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return null
        val qLabel = Qualities.getStringByInt(quality).ifBlank {
            extractQualityFromText("$name $source") ?: ""
        }
        val typeLabel = when (type) {
            ExtractorLinkType.M3U8 -> "HLS"
            ExtractorLinkType.DASH -> "DASH"
            ExtractorLinkType.TORRENT, ExtractorLinkType.MAGNET -> "TORRENT"
            ExtractorLinkType.VIDEO -> if (cleanUrl.contains(".mkv", ignoreCase = true)) "MKV" else "MP4"
            else -> when {
                cleanUrl.contains(".m3u8", ignoreCase = true) -> "HLS"
                cleanUrl.contains(".mpd", ignoreCase = true) -> "DASH"
                cleanUrl.contains(".mkv", ignoreCase = true) -> "MKV"
                else -> "VIDEO"
            }
        }
        val resolvedMime = when (type) {
            ExtractorLinkType.M3U8 -> "application/x-mpegURL"
            ExtractorLinkType.DASH -> "application/dash+xml"
            else -> inferVideoMimeType(cleanUrl)
        }
        val cleanName = name.trim().ifBlank { source.trim().ifBlank { "Server" } }
        val cleanSource = source.trim().ifBlank { cleanName }
        val hostInfo = runCatching { Uri.parse(cleanUrl).host }.getOrNull()?.removePrefix("www.")
        val extra = if (!cleanSource.equals(cleanName, ignoreCase = true)) {
            listOfNotNull(cleanSource, hostInfo).joinToString(" • ")
        } else {
            hostInfo
        }
        val combinedText = "$cleanName $cleanSource"
        val resolvedAudio = audioTag ?: detectAudioTag(combinedText)
        val parsedSize = parseSizeBytesFromText(combinedText)
        val parsedLangs = detectLanguagesFromText(combinedText)
        val parsedSeeders = parseSeedersFromText(combinedText)
        val displayFullTitle = if (!cleanSource.equals(cleanName, ignoreCase = true)) {
            "$cleanName\n$cleanSource"
        } else {
            cleanName
        }
        return StreamServerItem(
            id = "${cleanUrl}_${cleanName}_${resolvedAudio.orEmpty()}",
            name = cleanName,
            source = cleanSource,
            url = cleanUrl,
            qualityLabel = qLabel,
            audioTag = resolvedAudio,
            typeBadge = typeLabel,
            extraInfo = extra,
            subtitleCount = currentSubs.size,
            headers = getAllHeaders(),
            mimeType = resolvedMime,
            subtitles = currentSubs,
            sizeBytes = parsedSize,
            languages = parsedLangs,
            fullTitle = displayFullTitle,
            seeders = parsedSeeders
        )
    }

    private fun StremioStream.toStreamServerItem(): StreamServerItem? {
        val link = resolvedLink.trim()
        if (link.isBlank()) return null
        val rawTitle = (title ?: description ?: filename).orEmpty().trim()
        val rawName = name?.trim().orEmpty()
        val combinedText = "$rawName $rawTitle"
        val qLabel = extractQualityFromText(combinedText).orEmpty()
        val typeBadge = when {
            !infoHash.isNullOrBlank() -> "TORRENT"
            link.contains(".m3u8", ignoreCase = true) -> "HLS"
            link.contains(".mpd", ignoreCase = true) -> "DASH"
            link.contains(".mkv", ignoreCase = true) -> "MKV"
            !externalUrl.isNullOrBlank() -> "WEB"
            else -> "DIRECT"
        }
        val displayTitle = rawName.replace('\n', ' ').trim().ifBlank { addonName }
        val parsedSizeBytes = videoSize?.takeIf { it > 0L } ?: parseSizeBytesFromText(combinedText)
        val sizeStr = parsedSizeBytes?.let { formatBytesCompact(it) }
        val descLine = rawTitle.replace("\n", " • ").trim().takeIf { it.isNotBlank() && it != displayTitle }
        val extra = listOfNotNull(sizeStr, descLine).joinToString(" • ").ifBlank { null }
        val streamSubs = subtitles.mapIndexed { idx, s ->
            SubtitleTrackItem(
                id = s.id.ifBlank { "stremio_srv_sub_$idx" },
                label = formatSubtitleLabel(s.lang),
                language = s.lang,
                url = s.url,
                mimeType = inferSubtitleMimeType(s.url),
                headers = headers
            )
        }
        val parsedLangs = detectLanguagesFromText(combinedText)
        val parsedSeeders = parseSeedersFromText(combinedText)
        val untruncatedTitle = rawTitle.takeIf { it.isNotBlank() } ?: rawName.takeIf { it.isNotBlank() } ?: displayTitle
        return StreamServerItem(
            id = "${addonName}_${link}_${fileIdx ?: 0}",
            name = displayTitle,
            source = abbreviateProviderName(addonName),
            url = link,
            qualityLabel = qLabel,
            audioTag = detectAudioTag(combinedText),
            typeBadge = typeBadge,
            extraInfo = extra,
            subtitleCount = maxOf(subtitlesCount, streamSubs.size),
            headers = headers,
            mimeType = inferVideoMimeType(link),
            subtitles = streamSubs,
            sizeBytes = parsedSizeBytes,
            languages = parsedLangs,
            fullTitle = untruncatedTitle,
            seeders = parsedSeeders,
            infoHash = infoHash,
            fileIdx = fileIdx,
            sources = sources
        )
    }

    private fun inferVideoMimeType(url: String): String? {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            path.endsWith(".m3u8") || url.contains(".m3u8", ignoreCase = true) -> "application/x-mpegURL"
            path.endsWith(".mpd") || url.contains(".mpd", ignoreCase = true) -> "application/dash+xml"
            path.endsWith(".mkv") -> "video/x-matroska"
            path.endsWith(".webm") -> "video/webm"
            path.endsWith(".mp4") || path.endsWith(".m4v") -> "video/mp4"
            else -> null
        }
    }

    private fun inferSubtitleMimeType(url: String): String? {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            path.endsWith(".vtt") || url.contains(".vtt", ignoreCase = true) -> "text/vtt"
            path.endsWith(".srt") || url.contains(".srt", ignoreCase = true) -> "application/x-subrip"
            path.endsWith(".ass") || path.endsWith(".ssa") -> "text/x-ssa"
            path.endsWith(".ttml") || path.endsWith(".dfxp") -> "application/ttml+xml"
            else -> "application/x-subrip"
        }
    }

    private fun formatSubtitleLabel(rawLang: String): String {
        val trimmed = rawLang.trim()
        if (trimmed.isBlank()) return "Subtitle"
        if (trimmed.length in 2..3) {
            val display = java.util.Locale(trimmed).getDisplayLanguage(java.util.Locale.ENGLISH)
            if (display.isNotBlank() && !display.equals(trimmed, ignoreCase = true)) {
                return display
            }
        }
        return trimmed.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }

    private fun formatBytesCompact(bytes: Long): String {
        if (bytes < 1024L * 1024L) return "${(bytes / 1024.0).toInt()} KB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
        } else {
            String.format(java.util.Locale.US, "%.0f MB", mb)
        }
    }

    private fun parseSizeBytesFromText(text: String): Long? {
        val match = Regex("""(\d+(?:[.,]\d+)?)\s*(TB|TiB|GB|GiB|MB|MiB|KB|KiB)\b""", RegexOption.IGNORE_CASE)
            .find(text) ?: return null
        val num = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        val unit = match.groupValues[2].uppercase(java.util.Locale.US)
        val multiplier = when (unit) {
            "TB", "TIB" -> 1024.0 * 1024.0 * 1024.0 * 1024.0
            "GB", "GIB" -> 1024.0 * 1024.0 * 1024.0
            "MB", "MIB" -> 1024.0 * 1024.0
            "KB", "KIB" -> 1024.0
            else -> 1.0
        }
        return (num * multiplier).toLong().takeIf { it > 0L }
    }

    private fun parseSeedersFromText(text: String): Int? {
        val match = Regex("""(?:👤|seed(?:er)?s?)[\s:]*(\d+)""", RegexOption.IGNORE_CASE)
            .find(text) ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    private fun detectLanguagesFromText(text: String): List<String> {
        val lower = text.lowercase()
        val found = linkedSetOf<String>()
        if (Regex("""\bdual[\s._-]?audio\b""").containsMatchIn(lower)) found.add("Dual Audio")
        if (Regex("""\bmulti[\s._-]?audio\b""").containsMatchIn(lower)) found.add("Multi Audio")
        if (text.contains("🇺🇸") || text.contains("🇬🇧") || Regex("""\b(english|eng)\b""").containsMatchIn(lower)) found.add("English")
        if (text.contains("🇮🇳") || Regex("""\b(hindi|hin)\b""").containsMatchIn(lower)) found.add("Hindi")
        if (text.contains("🇯🇵") || Regex("""\b(japanese|jap|jpn)\b""").containsMatchIn(lower)) found.add("Japanese")
        if (text.contains("🇰🇷") || Regex("""\b(korean|kor)\b""").containsMatchIn(lower)) found.add("Korean")
        if (text.contains("🇪🇸") || text.contains("🇲🇽") || Regex("""\b(spanish|esp|spa|latino|castellano)\b""").containsMatchIn(lower)) found.add("Spanish")
        if (text.contains("🇫🇷") || Regex("""\b(french|fre|fra|vff|truefrench)\b""").containsMatchIn(lower)) found.add("French")
        if (text.contains("🇩🇪") || Regex("""\b(german|ger|deu)\b""").containsMatchIn(lower)) found.add("German")
        if (text.contains("🇮🇹") || Regex("""\b(italian|ita)\b""").containsMatchIn(lower)) found.add("Italian")
        if (text.contains("🇵🇹") || text.contains("🇧🇷") || Regex("""\b(portuguese|por|pt-br)\b""").containsMatchIn(lower)) found.add("Portuguese")
        if (text.contains("🇷🇺") || Regex("""\b(russian|rus)\b""").containsMatchIn(lower)) found.add("Russian")
        if (text.contains("🇨🇳") || Regex("""\b(chinese|chi|zho|mandarin|cantonese)\b""").containsMatchIn(lower)) found.add("Chinese")
        if (text.contains("🇸🇦") || Regex("""\b(arabic|ara)\b""").containsMatchIn(lower)) found.add("Arabic")
        if (text.contains("🇹🇷") || Regex("""\b(turkish|tur)\b""").containsMatchIn(lower)) found.add("Turkish")
        if (Regex("""\btamil\b""").containsMatchIn(lower)) found.add("Tamil")
        if (Regex("""\btelugu\b""").containsMatchIn(lower)) found.add("Telugu")
        if (Regex("""\bmalayalam\b""").containsMatchIn(lower)) found.add("Malayalam")
        if (Regex("""\bpunjabi\b""").containsMatchIn(lower)) found.add("Punjabi")
        return found.toList()
    }

    private fun detectAudioTag(text: String): String? {
        val lower = text.lowercase()
        return when {
            Regex("""\bdual[\s._-]?audio\b""").containsMatchIn(lower) -> "Dual Audio"
            Regex("""\bmulti[\s._-]?audio\b""").containsMatchIn(lower) -> "Multi Audio"
            Regex("\\bdub(bed)?\\b").containsMatchIn(lower) -> "Dub"
            Regex("\\bsub(bed)?\\b").containsMatchIn(lower) -> "Sub"
            else -> null
        }
    }

    private fun extractQualityFromText(text: String): String? {
        val lower = text.lowercase()
        return when {
            lower.contains("2160p") || Regex("\\b4k\\b").containsMatchIn(lower) || lower.contains("uhd") -> "4K"
            lower.contains("1440p") -> "1440p"
            lower.contains("1080p") || lower.contains("fhd") -> "1080p"
            lower.contains("720p") -> "720p"
            lower.contains("480p") -> "480p"
            lower.contains("360p") -> "360p"
            else -> null
        }
    }

    private fun parseStremioUrl(url: String): Pair<String, String>? {
        val schemeIdx = url.indexOf("stremio://", ignoreCase = true)
        if (schemeIdx < 0) return null
        val remainder = url.substring(schemeIdx + "stremio://".length)
        val firstSlash = remainder.indexOf('/')
        if (firstSlash < 0) return null
        val afterAddon = remainder.substring(firstSlash + 1)
        val secondSlash = afterAddon.indexOf('/')
        if (secondSlash < 0) return null
        val type = afterAddon.substring(0, secondSlash).trim()
        val id = afterAddon.substring(secondSlash + 1).trim()
        if (type.isBlank() || id.isBlank()) return null
        return type to id
    }

    // ==================== MAPPERS & ERRORS ====================

    fun formatFriendlyError(t: Throwable, sourceName: String): String {
        return when (t) {
            is SocketTimeoutException -> "Connection timed out while contacting $sourceName. Tap Retry."
            is UnknownHostException -> "Cannot reach $sourceName. Check your internet or try changing DoH DNS in Settings."
            is SSLHandshakeException -> "SSL error connecting to $sourceName. Try switching DNS in Settings."
            else -> {
                val raw = t.message?.trim().orEmpty()
                if (raw.isBlank() || raw.contains("Coroutine", ignoreCase = true) || raw.contains("cancelled", ignoreCase = true)) {
                    "Connection interrupted while loading from $sourceName. Tap Retry."
                } else {
                    raw
                }
            }
        }
    }

    private fun ProviderEntry.toProviderInfo(): ProviderInfo = ProviderInfo(
        key = key,
        apiName = api.name,
        lang = api.lang,
        sourceLabel = sourceLabel,
        displayName = displayName,
        shortDisplayName = shortDisplayName,
        isDuplicateName = isDuplicateName,
        isStremio = isStremio,
        iconUrl = iconUrl,
        sourcePlugin = api.sourcePlugin
    )

    private fun RepositoryData.toRepoInfo(): RepoInfo = RepoInfo(
        name = name,
        url = url,
        iconUrl = iconUrl,
        description = description
    )

    private fun SitePlugin.toSitePluginInfo(repoUrl: String): SitePluginInfo = SitePluginInfo(
        internalName = internalName,
        name = name,
        url = url,
        repoUrl = repoUrl,
        version = version,
        status = status,
        language = language,
        description = description,
        tvTypes = tvTypes.orEmpty(),
        iconUrl = iconUrl
    )

    private fun InstalledExtensionInfo.toInstalledPluginInfo(): InstalledPluginInfo = InstalledPluginInfo(
        internalName = pluginData.internalName,
        filePath = pluginData.filePath,
        url = pluginData.url.orEmpty(),
        isOnline = pluginData.isOnline,
        version = pluginData.version,
        sourceLabel = sourceLabel,
        providedEntries = providedEntries.map { it.toProviderInfo() },
        iconUrl = iconUrl,
        cachedIconPath = cachedIconPath,
        hasSettings = hasSettings
    )

    private fun StremioAddonRecord.toStremioAddonInfo(): StremioAddonInfo = StremioAddonInfo(
        manifestUrl = manifestUrl,
        baseUrl = baseUrl,
        id = manifest.id,
        name = manifest.name,
        version = manifest.version,
        description = manifest.description,
        logo = manifest.logo,
        enabled = enabled,
        configurable = manifest.configurable,
        configurationRequired = manifest.configurationRequired,
        configureUrl = configureUrl,
        resourceNames = manifest.resourceNames(),
        catalogCount = manifest.catalogs.size,
        catalogSummaries = manifest.catalogs.map { "${it.name} (${it.type})" },
        isBuiltIn = StremioRepository.isBuiltInAddon(this)
    )
}
