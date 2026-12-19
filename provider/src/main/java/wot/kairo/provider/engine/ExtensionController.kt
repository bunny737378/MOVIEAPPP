package wot.kairo.provider.engine

import android.content.Context
import android.net.Uri
import android.util.Log
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.CloudStreamApp
import com.lagradost.cloudstream3.CommonActivity
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.UnsafeSSL
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.insecureApp
import android.os.Handler
import android.os.Looper
import androidx.fragment.app.FragmentActivity
import com.lagradost.cloudstream3.network.CloudflareSession
import com.lagradost.cloudstream3.network.cancelAllOkHttpTraffic
import com.lagradost.cloudstream3.network.clearSharedHttpCache
import com.lagradost.cloudstream3.network.getHttpCacheSizeBytes
import com.lagradost.cloudstream3.network.initClient
import com.lagradost.cloudstream3.network.removeCachedUrl
import wot.kairo.provider.data.CacheBreakdown
import wot.kairo.provider.data.CacheCategory
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.PLUGIN_VERSION_NOT_SET
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.plugins.PluginData
import com.lagradost.cloudstream3.plugins.PluginManager
import com.lagradost.cloudstream3.plugins.Repository
import com.lagradost.cloudstream3.plugins.RepositoryManager
import com.lagradost.cloudstream3.plugins.SitePlugin
import com.lagradost.cloudstream3.syncproviders.AccountManager
import com.lagradost.cloudstream3.ui.settings.extensions.RepositoryData
import com.lagradost.cloudstream3.utils.AppUtils
import wot.kairo.provider.stremio.StremioAddonRecord
import wot.kairo.provider.stremio.StremioMainApiAdapter
import wot.kairo.provider.stremio.StremioRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

data class ProviderEntry(
    val key: String,
    val api: MainAPI,
    val sourceLabel: String,
    val displayName: String,
    val shortDisplayName: String = abbreviateProviderName(displayName),
    val isDuplicateName: Boolean,
    val isStremio: Boolean = false,
    val iconUrl: String? = null
)

fun abbreviateProviderName(rawName: String): String {
    val trimmed = rawName.trim()
    if (trimmed.isBlank()) return trimmed
    val suffixMatch = Regex("^(.*?)(\\s*\\([^)]+\\))$").matchEntire(trimmed)
    val base = suffixMatch?.groupValues?.getOrNull(1)?.trim() ?: trimmed
    val suffix = suffixMatch?.groupValues?.getOrNull(2).orEmpty()

    val words = base.split(Regex("[\\s_\\-/|+]+"))
        .map { it.trim() }
        .filter { token -> token.any { ch -> ch.isLetterOrDigit() } }

    if (words.size <= 2) return trimmed

    val acronym = buildString {
        for (word in words) {
            val firstChar = word.firstOrNull { it.isLetterOrDigit() } ?: continue
            append(firstChar.uppercaseChar())
        }
    }
    if (acronym.length < 2) return trimmed
    return if (suffix.isNotBlank()) "$acronym$suffix" else acronym
}

sealed class AddSourceResult {
    data class RepositoryAdded(
        val repository: RepositoryData,
        val plugins: List<SitePlugin>,
        val addedChildRepos: Int = 0,
        val isMetaRepoSynced: Boolean = false
    ) : AddSourceResult()

    data class DirectPluginInstalled(
        val pluginName: String,
        val addedApis: List<String>,
        val addedRepos: Int,
        val wasUpdate: Boolean = false
    ) : AddSourceResult()
}

data class InstalledExtensionInfo(
    val pluginData: PluginData,
    val sourceLabel: String,
    val providedEntries: List<ProviderEntry>,
    val iconUrl: String? = null,
    val cachedIconPath: String? = null,
    val hasSettings: Boolean = false
)

object ExtensionController {
    private const val TAG = "ExtensionController"
    private const val PREF_ACTIVE_API_KEY = "active_provider_api_key_v2"
    private const val PREF_ACTIVE_API_LEGACY = "active_provider_api_name"
    private const val PREF_NO_SETTINGS_PATHS = "plugins_without_real_settings_v1"
    private const val DIRECT_REPO_KEY = "direct_cs3_extensions"

    private val initMutex = Mutex()
    @Volatile
    private var isInitialized = false

    @Volatile
    var pluginSettingsAllowedUntilMs: Long = 0L

    private val _isBooting = MutableStateFlow(true)
    val isBooting: StateFlow<Boolean> = _isBooting.asStateFlow()

    private val _repositories = MutableStateFlow<List<RepositoryData>>(emptyList())
    val repositories: StateFlow<List<RepositoryData>> = _repositories.asStateFlow()

    private val _repoPlugins = MutableStateFlow<Map<String, List<SitePlugin>>>(emptyMap())
    val repoPlugins: StateFlow<Map<String, List<SitePlugin>>> = _repoPlugins.asStateFlow()

    private val _loadingRepos = MutableStateFlow<Set<String>>(emptySet())
    val loadingRepos: StateFlow<Set<String>> = _loadingRepos.asStateFlow()

    private val _installedPlugins = MutableStateFlow<List<InstalledExtensionInfo>>(emptyList())
    val installedPlugins: StateFlow<List<InstalledExtensionInfo>> = _installedPlugins.asStateFlow()

    private val _loadedProviders = MutableStateFlow<List<ProviderEntry>>(emptyList())
    val loadedProviders: StateFlow<List<ProviderEntry>> = _loadedProviders.asStateFlow()

    private val _loadedApis = MutableStateFlow<List<MainAPI>>(emptyList())
    val loadedApis: StateFlow<List<MainAPI>> = _loadedApis.asStateFlow()

    private val _activeProvider = MutableStateFlow<ProviderEntry?>(null)
    val activeProvider: StateFlow<ProviderEntry?> = _activeProvider.asStateFlow()

    private val _activeApi = MutableStateFlow<MainAPI?>(null)
    val activeApi: StateFlow<MainAPI?> = _activeApi.asStateFlow()

    private val _installingKeys = MutableStateFlow<Set<String>>(emptySet())
    val installingKeys: StateFlow<Set<String>> = _installingKeys.asStateFlow()

    private val _isPreloadingRepos = MutableStateFlow(false)
    val isPreloadingRepos: StateFlow<Boolean> = _isPreloadingRepos.asStateFlow()

    val stremioAddons: StateFlow<List<StremioAddonRecord>>
        get() = StremioRepository.addons

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stremioAdapters = mutableMapOf<String, StremioMainApiAdapter>()
    private val preloadMutex = Mutex()
    @Volatile
    private var preloadJob: Job? = null
    private val noSettingsPaths: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

    fun providerKeyOf(api: MainAPI): String = "${api.sourcePlugin ?: "builtin"}::${api.name}"

    suspend fun initialize(context: Context) = initMutex.withLock {
        if (isInitialized) {
            _isBooting.value = false
            return@withLock
        }
        _isBooting.value = true
        val appCtx = context.applicationContext
        CloudStreamApp.onAppVisibilityChanged = { isForeground ->
            if (isForeground) {
                onAppForegrounded(appCtx)
            } else {
                onAppBackgrounded(appCtx)
            }
        }
        runCatching {
            val savedNoSettings = CloudStreamApp.getKey<Array<String>>(PREF_NO_SETTINGS_PATHS)
            if (savedNoSettings != null) noSettingsPaths.addAll(savedNoSettings)
        }
        runCatching { AccountManager.initMainAPI() }
        runCatching { StremioRepository.init(appCtx) }
        RepositoryManager.onRepositoriesChanged = {
            refreshRuntimeState()
        }
        withContext(Dispatchers.IO) {
            try {
                PluginManager.___DO_NOT_CALL_FROM_A_PLUGIN_loadAllOnlinePlugins(appCtx)
                PluginManager.___DO_NOT_CALL_FROM_A_PLUGIN_loadAllLocalPlugins(appCtx, false)
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                Log.e(TAG, "Error loading saved extensions", t)
            }
            refreshRuntimeState()
            isInitialized = true
        }
        _isBooting.value = false
    }

    fun onAppBackgrounded(context: Context) {
        preloadJob?.cancel()
        preloadJob = null
        _isPreloadingRepos.value = false
        _loadingRepos.value = emptySet()
        bgScope.coroutineContext.cancelChildren()
        cancelAllOkHttpTraffic()
        CloudflareSession.onAppBackgrounded(context.applicationContext)
    }

    fun onAppForegrounded(context: Context) {
        CloudflareSession.onAppForegrounded(context.applicationContext)
    }

    @OptIn(UnsafeSSL::class)
    fun reinitNetworkClients(context: Context) {
        val appCtx = context.applicationContext
        runCatching { app.initClient(appCtx) }
        runCatching { insecureApp.initClient(appCtx, ignoreSSL = true) }
    }

    private fun resolveSourceLabelForFile(
        filePath: String?,
        url: String?,
        repos: List<RepositoryData>
    ): String {
        if (filePath.isNullOrBlank()) return "Built-in"
        val parentFolderName = runCatching { File(filePath).parentFile?.name }.getOrNull().orEmpty()

        val matchingRepo = repos.firstOrNull { repo ->
            PluginManager.getPluginSanitizedFileName(repo.url) == parentFolderName
        }
        if (matchingRepo != null) {
            return matchingRepo.name.trim().ifBlank { hostLabel(matchingRepo.url) }
        }

        if (parentFolderName == PluginManager.getPluginSanitizedFileName(DIRECT_REPO_KEY)) {
            val host = hostLabel(url)
            return if (host.isNotBlank()) "Direct · $host" else "Direct"
        }

        return if (parentFolderName.equals("plugins", ignoreCase = true)) "Local" else "Extension"
    }

    private fun hostLabel(url: String?): String {
        if (url.isNullOrBlank()) return ""
        val host = runCatching { Uri.parse(url).host }.getOrNull().orEmpty()
        return when {
            host.contains("githubusercontent", ignoreCase = true) || host.contains("github.com", ignoreCase = true) -> {
                val segments = runCatching { Uri.parse(url).pathSegments }.getOrNull().orEmpty()
                if (segments.size >= 2) segments[0] else "GitHub"
            }
            host.isNotBlank() -> host.removePrefix("www.").substringBefore('.')
            else -> ""
        }
    }

    fun refreshRuntimeState() {
        val ctx = CloudStreamApp.context
        val repos = RepositoryManager.getRepositories().toList()
        _repositories.value = repos

        val online = PluginManager.getPluginsOnline().toList()
        val local = PluginManager.getPluginsLocal().toList()
        val allPluginRecords = (online + local).distinctBy { it.filePath }
        val pluginByPath = allPluginRecords.associateBy { it.filePath }

        val allRepoSitePlugins = _repoPlugins.value.values.flatten()
        val iconByUrl = mutableMapOf<String, String>()
        val iconByInternalName = mutableMapOf<String, String>()
        allRepoSitePlugins.forEach { sp ->
            val icon = sp.iconUrl?.trim()?.takeIf { it.isNotBlank() } ?: return@forEach
            val norm = normalizePluginUrl(sp.url)
            if (norm.isNotBlank()) iconByUrl.putIfAbsent(norm, icon)
            if (sp.internalName.isNotBlank()) iconByInternalName.putIfAbsent(sp.internalName.lowercase(), icon)
        }

        val enabledStremio = StremioRepository.getEnabledAddons().filter { it.manifest.isDiscoveryCapable() }
        val activeStremioKeys = enabledStremio.map { "${it.manifestUrl}#${it.manifest.version}" }.toSet()
        synchronized(stremioAdapters) {
            stremioAdapters.keys.retainAll(activeStremioKeys)
        }
        val stremioApiPairs = enabledStremio.map { addon ->
            val cacheKey = "${addon.manifestUrl}#${addon.manifest.version}"
            val adapter = synchronized(stremioAdapters) {
                stremioAdapters.getOrPut(cacheKey) { StremioMainApiAdapter(addon) }
            }
            adapter to addon
        }

        val csApis = APIHolder.allProviders.withLock {
            APIHolder.allProviders.toList()
        }.distinctBy { providerKeyOf(it) }

        val combinedApis: List<Triple<MainAPI, Boolean, StremioAddonRecord?>> =
            csApis.map { Triple(it, false, null) } +
                stremioApiPairs.map { (adapter, addon) -> Triple(adapter, true, addon) }

        val nameCounts = combinedApis.groupingBy { it.first.name.lowercase() }.eachCount()

        val rawEntries = combinedApis.map { (api, isStremio, stremioAddon) ->
            val key = providerKeyOf(api)
            val pData = api.sourcePlugin?.let { pluginByPath[it] }
            val sourceLabel = if (isStremio) {
                "Stremio"
            } else {
                resolveSourceLabelForFile(api.sourcePlugin, pData?.url, repos)
            }
            val iconUrl = if (isStremio) {
                stremioAddon?.manifest?.logo
            } else {
                pData?.iconUrl?.takeIf { it.isNotBlank() }
                    ?: pData?.url?.let { iconByUrl[normalizePluginUrl(it)] }
                    ?: pData?.internalName?.lowercase()?.let { iconByInternalName[it] }
            }
            val isDup = (nameCounts[api.name.lowercase()] ?: 0) > 1
            Triple(key, api, Triple(sourceLabel, isDup, isStremio to iconUrl))
        }

        val labelDuplicateTracker = mutableMapOf<String, Int>()
        val entries = rawEntries.map { (key, api, meta) ->
            val (baseSource, isDup, stremioMeta) = meta
            val (isStremio, iconUrl) = stremioMeta
            val displayName = if (!isDup) {
                api.name
            } else {
                val comboKey = "${api.name.lowercase()}::${baseSource.lowercase()}"
                val seen = (labelDuplicateTracker[comboKey] ?: 0) + 1
                labelDuplicateTracker[comboKey] = seen
                val suffix = if (seen > 1) "$baseSource #$seen" else baseSource
                "${api.name} ($suffix)"
            }
            ProviderEntry(
                key = key,
                api = api,
                sourceLabel = baseSource,
                displayName = displayName,
                shortDisplayName = abbreviateProviderName(displayName),
                isDuplicateName = isDup,
                isStremio = isStremio,
                iconUrl = iconUrl
            )
        }.sortedBy { it.displayName.lowercase() }

        _loadedProviders.value = entries
        _loadedApis.value = entries.map { it.api }

        val installedList = allPluginRecords.map { pData ->
            val provided = entries.filter { !it.isStremio && it.api.sourcePlugin == pData.filePath }
            val sourceLabel = resolveSourceLabelForFile(pData.filePath, pData.url, repos)
            val resolvedIcon = pData.iconUrl?.takeIf { it.isNotBlank() }
                ?: pData.url?.let { iconByUrl[normalizePluginUrl(it)] }
                ?: iconByInternalName[pData.internalName.lowercase()]
                ?: provided.firstNotNullOfOrNull { iconByInternalName[it.api.name.lowercase()] }
            val cachedFile = if (ctx != null && !resolvedIcon.isNullOrBlank()) {
                PluginIconCache.getCachedIconFile(ctx, resolvedIcon)
            } else null

            if (ctx != null && !resolvedIcon.isNullOrBlank() && cachedFile == null) {
                bgScope.launch {
                    val saved = PluginIconCache.cacheIcon(ctx, resolvedIcon)
                    if (saved != null) {
                        _installedPlugins.update { list ->
                            list.map { item ->
                                if (item.pluginData.filePath == pData.filePath && item.cachedIconPath == null) {
                                    item.copy(iconUrl = resolvedIcon, cachedIconPath = saved.absolutePath)
                                } else item
                            }
                        }
                    }
                }
            }

            val loadedPlugin = PluginManager.plugins[pData.filePath] as? Plugin
            val pluginHasSettings = loadedPlugin?.openSettings != null && pData.filePath !in noSettingsPaths
            InstalledExtensionInfo(
                pluginData = pData,
                sourceLabel = sourceLabel,
                providedEntries = provided,
                iconUrl = resolvedIcon,
                cachedIconPath = cachedFile?.absolutePath,
                hasSettings = pluginHasSettings
            )
        }
        _installedPlugins.value = installedList

        val currentActiveKey = _activeProvider.value?.key
        val savedKey = CloudStreamApp.getKey<String>(PREF_ACTIVE_API_KEY)
        val savedLegacyName = CloudStreamApp.getKey<String>(PREF_ACTIVE_API_LEGACY)

        val resolved = when {
            currentActiveKey != null && entries.any { it.key == currentActiveKey } ->
                entries.first { it.key == currentActiveKey }
            !savedKey.isNullOrBlank() && entries.any { it.key == savedKey } ->
                entries.first { it.key == savedKey }
            !savedLegacyName.isNullOrBlank() && entries.any { it.api.name == savedLegacyName } ->
                entries.first { it.api.name == savedLegacyName }
            else -> entries.firstOrNull { it.api.hasMainPage } ?: entries.firstOrNull()
        }
        _activeProvider.value = resolved
        _activeApi.value = resolved?.api
    }

    fun selectProvider(entry: ProviderEntry) {
        _activeProvider.value = entry
        _activeApi.value = entry.api
        CloudStreamApp.setKey(PREF_ACTIVE_API_KEY, entry.key)
        CloudStreamApp.setKey(PREF_ACTIVE_API_LEGACY, entry.api.name)
    }

    fun selectProvider(api: MainAPI) {
        val key = providerKeyOf(api)
        val entry = _loadedProviders.value.firstOrNull { it.key == key }
            ?: _loadedProviders.value.firstOrNull { it.api === api }
            ?: _loadedProviders.value.firstOrNull { it.api.name == api.name }
        if (entry != null) {
            selectProvider(entry)
        } else {
            _activeApi.value = api
            CloudStreamApp.setKey(PREF_ACTIVE_API_KEY, key)
            CloudStreamApp.setKey(PREF_ACTIVE_API_LEGACY, api.name)
        }
    }

    fun getProviderByKey(key: String?): ProviderEntry? {
        if (key.isNullOrBlank()) return null
        return _loadedProviders.value.firstOrNull { it.key == key }
    }

    fun resolveProvider(apiKey: String?, apiName: String?): ProviderEntry? {
        if (!apiKey.isNullOrBlank()) {
            _loadedProviders.value.firstOrNull { it.key == apiKey }?.let { return it }
        }
        if (!apiName.isNullOrBlank()) {
            _loadedProviders.value.firstOrNull { it.api.name.equals(apiName, ignoreCase = true) }?.let { return it }
        }
        return _activeProvider.value
    }

    fun resolveApi(apiKey: String?, apiName: String?): MainAPI? {
        return resolveProvider(apiKey, apiName)?.api
            ?: apiName?.let { APIHolder.getApiFromNameNull(it) }
            ?: _activeApi.value
    }

    fun getApiByName(name: String): MainAPI? {
        return _loadedProviders.value.firstOrNull { it.api.name.equals(name, ignoreCase = true) }?.api
            ?: APIHolder.getApiFromNameNull(name)
    }

    private fun normalizePluginUrl(url: String?): String {
        if (url.isNullOrBlank()) return ""
        return normalizeGithubBlobUrl(url.trim()).trimEnd('/')
    }

    fun isPluginInstalled(repoUrl: String, internalName: String, pluginUrl: String): Boolean {
        val ctx = CloudStreamApp.context ?: return false
        val targetPath = PluginManager.getPluginPath(ctx, internalName, repoUrl).absolutePath
        val normTargetUrl = normalizePluginUrl(pluginUrl)
        return _installedPlugins.value.any { info ->
            info.pluginData.filePath == targetPath ||
                (normTargetUrl.isNotBlank() && normalizePluginUrl(info.pluginData.url) == normTargetUrl)
        }
    }

    fun installedVersion(repoUrl: String, internalName: String, pluginUrl: String): Int? {
        val ctx = CloudStreamApp.context ?: return null
        val targetPath = PluginManager.getPluginPath(ctx, internalName, repoUrl).absolutePath
        val normTargetUrl = normalizePluginUrl(pluginUrl)
        return _installedPlugins.value.firstOrNull { info ->
            info.pluginData.filePath == targetPath ||
                (normTargetUrl.isNotBlank() && normalizePluginUrl(info.pluginData.url) == normTargetUrl)
        }?.pluginData?.version
    }

    suspend fun addSourceFromInput(context: Context, rawInput: String): Result<AddSourceResult> =
        withContext(Dispatchers.IO) {
            val trimmed = rawInput.trim()
            if (trimmed.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Enter a repo shortname, repo URL, or .cs3 link"))
            }

            val normalizedInput = normalizeGithubBlobUrl(trimmed)

            val resolvedUrl = RepositoryManager.parseRepoUrl(normalizedInput)
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Could not resolve \"$trimmed\". Check the shortname or URL.")
                )

            val finalUrl = normalizeGithubBlobUrl(resolvedUrl)

            if (looksLikeCs3Url(finalUrl)) {
                return@withContext installDirectCs3Url(context, finalUrl)
            }

            fetchAndRegisterSource(context, finalUrl)
        }

    private fun normalizeGithubBlobUrl(url: String): String {
        val ghBlob = Regex("^https?://github\\.com/([^/]+)/([^/]+)/blob/(.+)$")
        val match = ghBlob.matchEntire(url) ?: return url
        val (user, repo, path) = match.destructured
        return "https://raw.githubusercontent.com/$user/$repo/$path"
    }

    private fun looksLikeCs3Url(url: String): Boolean {
        val cleanPath = runCatching { Uri.parse(url).path }.getOrNull() ?: url.substringBefore('?')
        return cleanPath.endsWith(".cs3", ignoreCase = true) || cleanPath.endsWith(".zip", ignoreCase = true)
    }

    private suspend fun installDirectCs3Url(context: Context, cs3Url: String): Result<AddSourceResult> =
        withContext(Dispatchers.IO) {
            try {
                val reposBefore = RepositoryManager.getRepositories().map { it.url }.toSet()
                val providerKeysBefore = _loadedProviders.value.map { it.key }.toSet()
                val normalizedUrl = normalizePluginUrl(cs3Url)

                val existingByUrl = (PluginManager.getPluginsOnline().toList() + PluginManager.getPluginsLocal().toList())
                    .firstOrNull { normalizePluginUrl(it.url) == normalizedUrl }

                val rawName = runCatching { Uri.parse(cs3Url).lastPathSegment }.getOrNull()
                    ?.substringBefore('?')
                    ?.removeSuffix(".cs3")
                    ?.removeSuffix(".zip")
                    ?.takeIf { it.isNotBlank() }
                    ?: "Extension_${cs3Url.hashCode().toUInt()}"

                val wasUpdate: Boolean
                val targetFile: File
                if (existingByUrl != null) {
                    wasUpdate = true
                    targetFile = File(existingByUrl.filePath)
                } else {
                    wasUpdate = false
                    val uniqueInternal = "${rawName}_${normalizedUrl.hashCode().toUInt()}"
                    targetFile = PluginManager.getPluginPath(context.applicationContext, uniqueInternal, DIRECT_REPO_KEY)
                }

                PluginManager.unloadPlugin(targetFile.absolutePath)

                val downloaded = RepositoryManager.downloadPluginToFile(
                    context = context.applicationContext,
                    pluginUrl = cs3Url,
                    file = targetFile,
                    expectedFileHash = null
                ) ?: return@withContext Result.failure(IllegalStateException("Failed to download .cs3 from $cs3Url"))

                val manifest = readCs3Manifest(downloaded)
                    ?: run {
                        downloaded.delete()
                        return@withContext Result.failure(
                            IllegalStateException("File is not a valid CloudStream .cs3 extension (missing manifest.json)")
                        )
                    }

                val pluginName = manifest.name?.takeIf { it.isNotBlank() } ?: rawName
                val pluginVersion = manifest.version ?: PLUGIN_VERSION_NOT_SET

                val loaded = PluginManager.loadPlugin(
                    context = context.applicationContext,
                    file = downloaded,
                    data = PluginData(
                        internalName = existingByUrl?.internalName ?: pluginName,
                        url = cs3Url,
                        isOnline = true,
                        filePath = downloaded.absolutePath,
                        version = pluginVersion
                    )
                )

                if (!loaded) {
                    val reason = PluginManager.lastError?.takeIf { it.isNotBlank() }
                    val msg = if (reason != null) {
                        "Failed to load \"$pluginName\": $reason"
                    } else {
                        "Downloaded \"$pluginName\" but failed to load .cs3"
                    }
                    return@withContext Result.failure(IllegalStateException(msg))
                }

                waitForAsyncRepoSync(reposBefore.size)
                val isMega = pluginName.contains("MegaProvider", ignoreCase = true) ||
                    pluginName.contains("MegaRepo", ignoreCase = true) ||
                    cs3Url.contains("MegaProvider", ignoreCase = true)
                if (isMega && RepositoryManager.getRepositories().size <= reposBefore.size) {
                    syncMegaReposDbFallback()
                }
                refreshRuntimeState()

                val reposAfter = RepositoryManager.getRepositories().map { it.url }.toSet()
                val newlyAddedRepos = (reposAfter - reposBefore).size
                val newlyAddedEntries = _loadedProviders.value.filter { it.key !in providerKeysBefore }

                if (_activeProvider.value == null && newlyAddedEntries.isNotEmpty()) {
                    selectProvider(newlyAddedEntries.first())
                } else if (newlyAddedEntries.isNotEmpty() && _loadedProviders.value.size == newlyAddedEntries.size) {
                    selectProvider(newlyAddedEntries.first())
                }

                Result.success(
                    AddSourceResult.DirectPluginInstalled(
                        pluginName = pluginName,
                        addedApis = newlyAddedEntries.map { it.displayName },
                        addedRepos = newlyAddedRepos,
                        wasUpdate = wasUpdate
                    )
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Direct .cs3 install failed for $cs3Url", t)
                Result.failure(t)
            }
        }

    private suspend fun waitForAsyncRepoSync(initialRepoCount: Int) {
        delay(500)
        var lastCount = RepositoryManager.getRepositories().size
        if (lastCount == initialRepoCount) {
            delay(1200)
            lastCount = RepositoryManager.getRepositories().size
        }
        if (lastCount > initialRepoCount) {
            repeat(8) {
                delay(650)
                val nowCount = RepositoryManager.getRepositories().size
                if (nowCount == lastCount) return
                lastCount = nowCount
            }
        }
    }

    private fun readCs3Manifest(file: File): BasePlugin.Manifest? {
        return runCatching {
            ZipFile(file).use { zip ->
                val entry = zip.getEntry("manifest.json") ?: return@use null
                zip.getInputStream(entry).bufferedReader().use { reader ->
                    AppUtils.parseJson<BasePlugin.Manifest>(reader.readText())
                }
            }
        }.getOrNull()
    }

    private fun isMetaRepoLoaderPlugin(plugin: SitePlugin): Boolean {
        val desc = plugin.description.orEmpty()
        val name = "${plugin.name} ${plugin.internalName}"
        return desc.contains("adds all repositories", ignoreCase = true) ||
            desc.contains("add all repositories", ignoreCase = true) ||
            name.contains("MegaProvider", ignoreCase = true) ||
            name.contains("MegaRepo", ignoreCase = true)
    }

    private suspend fun fetchAndRegisterSource(context: Context, repoUrl: String): Result<AddSourceResult> =
        withContext(Dispatchers.IO) {
            _loadingRepos.update { it + repoUrl }
            try {
                val fetchUrl = RepositoryManager.convertRawGitUrl(repoUrl)
                val response = app.get(
                    url = fetchUrl,
                    cacheTime = 5,
                    cacheUnit = TimeUnit.MINUTES
                )

                val finalResolvedUrl = response.okhttpResponse.request.url.toString()
                val contentType = response.headers["Content-Type"].orEmpty()

                val bytes = response.okhttpResponse.body.bytes()
                val isZipMagic = bytes.size >= 4 &&
                    bytes[0] == 0x50.toByte() &&
                    bytes[1] == 0x4B.toByte() &&
                    bytes[2] == 0x03.toByte() &&
                    bytes[3] == 0x04.toByte()

                if (isZipMagic || looksLikeCs3Url(finalResolvedUrl) || contentType.contains("zip", ignoreCase = true)) {
                    _loadingRepos.update { it - repoUrl }
                    return@withContext installDirectCs3Url(context, finalResolvedUrl)
                }

                val rawText = bytes.toString(Charsets.UTF_8).trim()

                if (rawText.startsWith("[")) {
                    val isReposDb = runCatching {
                        val arr = JSONArray(rawText)
                        if (arr.length() > 0) {
                            val first = arr.optJSONObject(0)
                            first != null && first.has("url") && !first.has("internalName") && !first.has("apiVersion")
                        } else false
                    }.getOrDefault(false)

                    if (isReposDb) {
                        val addedRepos = importReposDbArray(rawText)
                        refreshRuntimeState()
                        val placeholder = RepositoryData(
                            iconUrl = null,
                            name = "Mega Repository Index",
                            url = repoUrl,
                            description = "Imported $addedRepos repositories"
                        )
                        return@withContext Result.success(
                            AddSourceResult.RepositoryAdded(
                                repository = placeholder,
                                plugins = emptyList(),
                                addedChildRepos = addedRepos,
                                isMetaRepoSynced = true
                            )
                        )
                    }

                    val directPlugins = runCatching {
                        AppUtils.parseJson<Array<SitePlugin>>(rawText).toList()
                    }.getOrNull() ?: return@withContext Result.failure(
                        IllegalStateException("Invalid plugins list JSON at $repoUrl")
                    )

                    val hostName = runCatching { Uri.parse(repoUrl).host }.getOrNull()
                        ?.removePrefix("raw.")
                        ?: "Plugins List"
                    val repoData = RepositoryData(
                        iconUrl = directPlugins.firstOrNull { !it.iconUrl.isNullOrBlank() }?.iconUrl,
                        name = hostName,
                        url = repoUrl,
                        description = "Direct plugins list (${directPlugins.size} extensions)"
                    )
                    RepositoryManager.addRepository(repoData)
                    val unique = directPlugins.distinctBy { "${it.internalName}_${it.url}" }
                    _repoPlugins.update { it + (repoUrl to unique) }
                    refreshRuntimeState()
                    return@withContext Result.success(AddSourceResult.RepositoryAdded(repoData, unique, 0))
                }

                val parsedRepo = runCatching {
                    AppUtils.parseJson<Repository>(rawText)
                }.getOrNull() ?: return@withContext Result.failure(
                    IllegalStateException("Unsupported link format. Provide a CloudStream repo shortname, repo.json, plugins.json, or .cs3 URL.")
                )

                val repoData = RepositoryData(
                    iconUrl = parsedRepo.iconUrl,
                    name = parsedRepo.name.ifBlank { repoUrl.substringAfterLast('/') },
                    url = repoUrl,
                    description = parsedRepo.description
                )
                RepositoryManager.addRepository(repoData)

                val reposBefore = RepositoryManager.getRepositories().map { it.url }.toSet()
                var addedChildren = 0

                runCatching {
                    val jsonObj = JSONObject(rawText)
                    val included = jsonObj.optJSONArray("includedRepositories")
                    if (included != null) {
                        val urls = (0 until included.length())
                            .mapNotNull { included.optString(it, "").trim().takeIf { u -> u.isNotBlank() } }
                        addedChildren += importChildRepoUrls(urls)
                    }
                }

                val (plugins, nestedChildRepos) = fetchPluginsAndNestedRepos(repoData, parsedRepo)
                addedChildren += nestedChildRepos
                _repoPlugins.update { it + (repoUrl to plugins) }

                var metaSynced = addedChildren > 0
                val metaLoader = if (plugins.size <= 2) plugins.firstOrNull { isMetaRepoLoaderPlugin(it) } else null
                if (metaLoader != null) {
                    val installRes = installPlugin(context, repoUrl, metaLoader)
                    if (installRes.isSuccess) {
                        metaSynced = true
                    }
                    if (RepositoryManager.getRepositories().size <= reposBefore.size) {
                        val fallbackAdded = syncMegaReposDbFallback()
                        if (fallbackAdded > 0) {
                            addedChildren += fallbackAdded
                            metaSynced = true
                        }
                    }
                }

                refreshRuntimeState()
                val reposAfter = RepositoryManager.getRepositories().map { it.url }.toSet()
                val totalChildAdded = maxOf(addedChildren, (reposAfter - reposBefore).size)

                Result.success(
                    AddSourceResult.RepositoryAdded(
                        repository = repoData,
                        plugins = plugins,
                        addedChildRepos = totalChildAdded,
                        isMetaRepoSynced = metaSynced
                    )
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Failed adding source $repoUrl", t)
                Result.failure(t)
            } finally {
                _loadingRepos.update { it - repoUrl }
            }
        }

    private suspend fun syncMegaReposDbFallback(): Int {
        val dbUrls = listOf(
            "https://raw.githubusercontent.com/recloudstream/cs-repos/master/repos-db.json",
            "https://raw.githubusercontent.com/self-hosted-cloudstream/repos/master/repos-db.json"
        )
        for (dbUrl in dbUrls) {
            val raw = runCatching {
                app.get(dbUrl, cacheTime = 10, cacheUnit = TimeUnit.MINUTES).text.trim()
            }.getOrNull()
            if (!raw.isNullOrBlank() && raw.startsWith("[")) {
                val count = importReposDbArray(raw)
                if (count > 0) return count
            }
        }
        return 0
    }

    private suspend fun importReposDbArray(rawJsonArray: String): Int {
        val urls = runCatching {
            val arr = JSONArray(rawJsonArray)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val u = obj.optString("url", "").trim()
                    if (u.isNotBlank()) add(u)
                }
            }
        }.getOrDefault(emptyList())
        return importChildRepoUrls(urls)
    }

    private suspend fun importChildRepoUrls(rawUrls: List<String>): Int {
        if (rawUrls.isEmpty()) return 0
        var added = 0
        for (chunk in rawUrls.distinct().chunked(6)) {
            val count = coroutineScope {
                chunk.map { childUrl ->
                    async(Dispatchers.IO) {
                        try {
                            val resolvedChild = RepositoryManager.parseRepoUrl(normalizeGithubBlobUrl(childUrl))
                                ?: normalizeGithubBlobUrl(childUrl)
                            val childRepo = RepositoryManager.parseRepository(resolvedChild) ?: return@async 0
                            RepositoryManager.addRepository(
                                RepositoryData(
                                    iconUrl = childRepo.iconUrl,
                                    name = childRepo.name.ifBlank { hostLabel(resolvedChild) },
                                    url = resolvedChild,
                                    description = childRepo.description
                                )
                            )
                            1
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Throwable) {
                            0
                        }
                    }
                }.awaitAll().sum()
            }
            added += count
        }
        return added
    }

    suspend fun loadRepositoryPlugins(repoData: RepositoryData, force: Boolean = false): Result<List<SitePlugin>> =
        withContext(Dispatchers.IO) {
            if (!force && _repoPlugins.value.containsKey(repoData.url)) {
                return@withContext Result.success(_repoPlugins.value[repoData.url].orEmpty())
            }
            _loadingRepos.update { it + repoData.url }
            try {
                val rawText = app.get(
                    url = RepositoryManager.convertRawGitUrl(repoData.url),
                    cacheTime = if (force) 0 else 5,
                    cacheUnit = TimeUnit.MINUTES
                ).text.trim()

                if (rawText.startsWith("[")) {
                    val plugins = AppUtils.parseJson<Array<SitePlugin>>(rawText)
                        .distinctBy { "${it.internalName}_${it.url}" }
                    _repoPlugins.update { it + (repoData.url to plugins) }
                    refreshRuntimeState()
                    return@withContext Result.success(plugins)
                }

                val parsedRepo = runCatching { AppUtils.parseJson<Repository>(rawText) }.getOrNull()
                    ?: return@withContext Result.failure(IllegalStateException("Unable to load repository ${repoData.name}"))

                val updatedMeta = repoData.copy(
                    iconUrl = parsedRepo.iconUrl ?: repoData.iconUrl,
                    name = parsedRepo.name.ifBlank { repoData.name },
                    description = parsedRepo.description ?: repoData.description
                )
                RepositoryManager.addRepository(updatedMeta)

                val (plugins, _) = fetchPluginsAndNestedRepos(updatedMeta, parsedRepo)
                _repoPlugins.update { it + (repoData.url to plugins) }
                refreshRuntimeState()
                Result.success(plugins)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Failed refreshing repository ${repoData.url}", t)
                Result.failure(t)
            } finally {
                _loadingRepos.update { it - repoData.url }
            }
        }

    private suspend fun fetchPluginsAndNestedRepos(
        repoData: RepositoryData,
        repo: Repository
    ): Pair<List<SitePlugin>, Int> {
        val list = mutableListOf<SitePlugin>()
        var nestedReposAdded = 0
        for (pluginListUrl in repo.pluginLists.take(25)) {
            try {
                val respText = app.get(
                    url = RepositoryManager.convertRawGitUrl(pluginListUrl),
                    cacheTime = 5,
                    cacheUnit = TimeUnit.MINUTES
                ).text.trim()

                if (respText.startsWith("[")) {
                    val parsed = AppUtils.parseJson<Array<SitePlugin>>(respText)
                    list.addAll(parsed)
                } else if (respText.startsWith("{")) {
                    val nestedRepo = runCatching { AppUtils.parseJson<Repository>(respText) }.getOrNull()
                    if (nestedRepo != null && nestedRepo.pluginLists.isNotEmpty()) {
                        RepositoryManager.addRepository(
                            RepositoryData(
                                iconUrl = nestedRepo.iconUrl,
                                name = nestedRepo.name.ifBlank { hostLabel(pluginListUrl) },
                                url = pluginListUrl,
                                description = nestedRepo.description
                            )
                        )
                        nestedReposAdded++
                        for (subUrl in nestedRepo.pluginLists.take(8)) {
                            runCatching {
                                val subPlugins = app.get(
                                    url = RepositoryManager.convertRawGitUrl(subUrl),
                                    cacheTime = 5,
                                    cacheUnit = TimeUnit.MINUTES
                                ).parsed<Array<SitePlugin>>()
                                list.addAll(subPlugins)
                            }
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w(TAG, "Failed parsing pluginList $pluginListUrl for ${repoData.name}", t)
            }
        }
        return list.distinctBy { "${it.internalName}_${it.url}" } to nestedReposAdded
    }

    suspend fun installPlugin(
        context: Context,
        repoUrl: String,
        plugin: SitePlugin
    ): Result<String> = withContext(Dispatchers.IO) {
        val installKey = "${repoUrl}::${plugin.internalName}"
        _installingKeys.update { it + installKey }
        try {
            val reposBefore = RepositoryManager.getRepositories().map { it.url }.toSet()
            val providerKeysBefore = _loadedProviders.value.map { it.key }.toSet()

            val normUrl = normalizePluginUrl(plugin.url)
            val existingSameUrlDirect = PluginManager.getPluginsOnline()
                .firstOrNull {
                    normalizePluginUrl(it.url) == normUrl &&
                        File(it.filePath).parentFile?.name == PluginManager.getPluginSanitizedFileName(DIRECT_REPO_KEY)
                }
            if (existingSameUrlDirect != null) {
                PluginManager.deletePlugin(File(existingSameUrlDirect.filePath))
            }

            val targetFile = PluginManager.getPluginPath(context.applicationContext, plugin.internalName, repoUrl)
            PluginManager.unloadPlugin(targetFile.absolutePath)

            val downloaded = RepositoryManager.downloadPluginToFile(
                context = context.applicationContext,
                pluginUrl = plugin.url,
                file = targetFile,
                expectedFileHash = plugin.fileHash
            ) ?: return@withContext Result.failure(IllegalStateException("Download failed for ${plugin.name}"))

            val iconUrl = plugin.iconUrl?.trim()?.takeIf { it.isNotBlank() }
            if (iconUrl != null) {
                bgScope.launch { PluginIconCache.cacheIcon(context.applicationContext, iconUrl) }
            }

            val loaded = PluginManager.loadPlugin(
                context = context.applicationContext,
                file = downloaded,
                data = PluginData(
                    internalName = plugin.internalName,
                    url = plugin.url,
                    isOnline = true,
                    filePath = downloaded.absolutePath,
                    version = if (plugin.version > 0) plugin.version else PLUGIN_VERSION_NOT_SET,
                    iconUrl = iconUrl
                )
            )

            if (!loaded) {
                val reason = PluginManager.lastError?.takeIf { it.isNotBlank() }
                val msg = if (reason != null) {
                    "Failed to load ${plugin.name}: $reason"
                } else {
                    "Failed to load ${plugin.name} (.cs3)"
                }
                return@withContext Result.failure(IllegalStateException(msg))
            }

            if (isMetaRepoLoaderPlugin(plugin)) {
                waitForAsyncRepoSync(reposBefore.size)
                if (RepositoryManager.getRepositories().size <= reposBefore.size) {
                    syncMegaReposDbFallback()
                }
            } else {
                delay(250)
            }
            refreshRuntimeState()

            val reposAfter = RepositoryManager.getRepositories().map { it.url }.toSet()
            val newlyAddedRepos = (reposAfter - reposBefore).size
            val newlyAddedEntries = _loadedProviders.value.filter { it.key !in providerKeysBefore }

            if (_activeProvider.value == null && newlyAddedEntries.isNotEmpty()) {
                selectProvider(newlyAddedEntries.first())
            } else if (newlyAddedEntries.isNotEmpty() && _loadedProviders.value.size == newlyAddedEntries.size) {
                selectProvider(newlyAddedEntries.first())
            }

            val message = when {
                newlyAddedRepos > 0 -> "${plugin.name} synced $newlyAddedRepos repositories"
                newlyAddedEntries.isNotEmpty() -> "Installed ${newlyAddedEntries.joinToString { it.displayName }}"
                else -> "Installed ${plugin.name}"
            }
            Result.success(message)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Install failed for ${plugin.name}", t)
            Result.failure(t)
        } finally {
            _installingKeys.update { it - installKey }
        }
    }

    suspend fun uninstallPlugin(filePath: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            PluginManager.deletePlugin(File(filePath))
            refreshRuntimeState()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Uninstall failed for $filePath", t)
            Result.failure(t)
        }
    }

    suspend fun uninstallPlugin(context: Context, repoUrl: String, internalName: String): Result<Unit> {
        val file = PluginManager.getPluginPath(context.applicationContext, internalName, repoUrl)
        return uninstallPlugin(file.absolutePath)
    }

    suspend fun removeRepository(context: Context, repoUrl: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val repoData = _repositories.value.firstOrNull { it.url == repoUrl }
                ?: RepositoryManager.getRepositories().firstOrNull { it.url == repoUrl }
                ?: return@withContext Result.failure(IllegalArgumentException("Repository not found"))
            RepositoryManager.removeRepository(context.applicationContext, repoData)
            _repoPlugins.update { it - repoData.url }
            refreshRuntimeState()
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "Remove repo failed for $repoUrl", t)
            Result.failure(t)
        }
    }

    suspend fun preloadAllRepositories(force: Boolean = false) = withContext(Dispatchers.IO) {
        if (!CloudflareSession.isAppForeground) return@withContext
        if (!preloadMutex.tryLock()) return@withContext
        preloadJob = coroutineContext[Job]
        _isPreloadingRepos.value = true
        try {
            val repos = _repositories.value.ifEmpty { RepositoryManager.getRepositories().toList() }
            val toLoad = if (force) repos else repos.filter { !_repoPlugins.value.containsKey(it.url) }
            for (chunk in toLoad.chunked(4)) {
                if (!CloudflareSession.isAppForeground) break
                coroutineScope {
                    chunk.map { repo ->
                        async(Dispatchers.IO) {
                            runCatching { loadRepositoryPlugins(repo, force = force) }
                        }
                    }.awaitAll()
                }
            }
            if (toLoad.isNotEmpty() && CloudflareSession.isAppForeground) {
                refreshRuntimeState()
            }
        } finally {
            preloadJob = null
            _isPreloadingRepos.value = false
            preloadMutex.unlock()
        }
    }

    fun cancelRepoPreload() {
        preloadJob?.cancel()
        preloadJob = null
        _isPreloadingRepos.value = false
    }

    suspend fun addStremioAddon(context: Context, rawUrl: String): Result<StremioAddonRecord> {
        val res = StremioRepository.addAddon(context.applicationContext, rawUrl)
        if (res.isSuccess) {
            refreshRuntimeState()
            val added = res.getOrNull()
            if (added != null && added.manifest.isDiscoveryCapable() && _activeProvider.value == null) {
                val entry = _loadedProviders.value.firstOrNull {
                    it.isStremio && it.api.sourcePlugin == "stremio::${added.manifestUrl}"
                }
                if (entry != null) selectProvider(entry)
            }
        }
        return res
    }

    suspend fun refreshStremioAddon(context: Context, manifestUrl: String): Result<StremioAddonRecord> {
        val res = StremioRepository.refreshAddon(context.applicationContext, manifestUrl)
        if (res.isSuccess) refreshRuntimeState()
        return res
    }

    fun toggleStremioAddon(context: Context, manifestUrl: String): Boolean {
        val enabled = StremioRepository.toggleEnabled(context.applicationContext, manifestUrl)
        refreshRuntimeState()
        return enabled
    }

    fun openPluginSettings(context: Context, filePath: String): Result<Unit> {
        val plugin = PluginManager.plugins[filePath] as? Plugin
            ?: return Result.failure(IllegalStateException("Extension is not loaded"))
        val opener = plugin.openSettings
            ?: return Result.failure(IllegalStateException("This extension has no settings"))
        val hostActivity = CommonActivity.activity?.takeIf { !it.isFinishing && !it.isDestroyed }
        val hostCtx = hostActivity ?: context
        val fragCountBefore = (hostActivity as? FragmentActivity)?.supportFragmentManager?.fragments?.size ?: 0
        val hadFocusBefore = hostActivity?.window?.decorView?.hasWindowFocus() ?: false

        pluginSettingsAllowedUntilMs = System.currentTimeMillis() + 6_000L
        val result = runCatching {
            opener.invoke(hostCtx)
        }
        if (result.isFailure) {
            Log.e(TAG, "Plugin openSettings failed for $filePath", result.exceptionOrNull())
            markPluginHasNoSettings(filePath)
            return result
        }

        if (hostActivity != null) {
            Handler(Looper.getMainLooper()).postDelayed({
                runCatching {
                    if (hostActivity.isFinishing || hostActivity.isDestroyed) return@runCatching
                    val fragCountAfter = (hostActivity as? FragmentActivity)?.supportFragmentManager?.fragments?.size ?: 0
                    val hasFocusAfter = hostActivity.window?.decorView?.hasWindowFocus() ?: false
                    val openedUi = fragCountAfter > fragCountBefore || (hadFocusBefore && !hasFocusAfter)
                    if (!openedUi) {
                        markPluginHasNoSettings(filePath)
                        CommonActivity.showToast("This extension has no configurable settings")
                    }
                }
            }, 350L)
        }
        return Result.success(Unit)
    }

    private fun markPluginHasNoSettings(filePath: String) {
        if (noSettingsPaths.add(filePath)) {
            runCatching { CloudStreamApp.setKey(PREF_NO_SETTINGS_PATHS, noSettingsPaths.toTypedArray()) }
        }
        _installedPlugins.update { list ->
            list.map { item ->
                if (item.pluginData.filePath == filePath) item.copy(hasSettings = false) else item
            }
        }
    }

    fun removeStremioAddon(context: Context, manifestUrl: String) {
        StremioRepository.removeAddon(context.applicationContext, manifestUrl)
        refreshRuntimeState()
    }

    fun getCacheBreakdown(context: Context): CacheBreakdown {
        val appCtx = context.applicationContext
        val httpBytes = getHttpCacheSizeBytes(appCtx)
        val imageBytes = CloudStreamApp.getImageCacheSizeBytes(appCtx)
        val iconsBytes = PluginIconCache.getCacheSizeBytes(appCtx)
        val repoCatalogBytes = _repoPlugins.value.values.sumOf { list ->
            list.sumOf { p ->
                (p.name.length + p.internalName.length + p.url.length + (p.description?.length ?: 0) + 120).toLong()
            }
        }
        val webBytes = CloudflareSession.getWebCacheSizeBytes(appCtx)
        return CacheBreakdown(
            httpCacheBytes = httpBytes,
            imageCacheBytes = imageBytes,
            providerIconsBytes = iconsBytes,
            repoCatalogBytes = repoCatalogBytes,
            webCookiesBytes = webBytes
        )
    }

    fun clearCacheCategory(context: Context, category: CacheCategory): Long {
        val appCtx = context.applicationContext
        return when (category) {
            CacheCategory.HttpNetwork -> clearSharedHttpCache(appCtx)
            CacheCategory.Images -> CloudStreamApp.clearImageCache(appCtx)
            CacheCategory.ProviderIcons -> {
                val cleared = PluginIconCache.clearCache(appCtx)
                refreshRuntimeState()
                cleared
            }
            CacheCategory.RepositoryLists -> {
                val before = getCacheBreakdown(appCtx).repoCatalogBytes
                cancelRepoPreload()
                _repoPlugins.value = emptyMap()
                before
            }
            CacheCategory.WebCookies -> CloudflareSession.clearWebCookiesAndCache(appCtx)
            CacheCategory.All -> {
                cancelAllOkHttpTraffic()
                val total = clearCacheCategory(appCtx, CacheCategory.HttpNetwork) +
                    clearCacheCategory(appCtx, CacheCategory.Images) +
                    clearCacheCategory(appCtx, CacheCategory.ProviderIcons) +
                    clearCacheCategory(appCtx, CacheCategory.RepositoryLists) +
                    clearCacheCategory(appCtx, CacheCategory.WebCookies)
                total
            }
        }
    }

    fun clearHttpCache(context: Context): Long =
        clearCacheCategory(context, CacheCategory.HttpNetwork)

    fun clearMetaItemCache(urls: Collection<String>) {
        urls.forEach { u ->
            if (u.isNotBlank()) removeCachedUrl(u)
        }
    }

    fun clearPlayerTempCaches(context: Context) {
        val appCtx = context.applicationContext
        runCatching {
            appCtx.cacheDir.listFiles()?.forEach { f ->
                val name = f.name.lowercase()
                if (name.contains("exo") || name.contains("mpv") || name.contains("media3") ||
                    name.contains("player_tmp") || name.contains("torrent_tmp")
                ) {
                    f.deleteRecursively()
                }
            }
        }
    }

    /**
     * Evicts stale temporary HTTP/image/player caches automatically without touching persistent
     * extension icons (`filesDir/plugin_icons`) or downloaded posters (`filesDir/downloaded_posters`).
     */
    fun autoClearTempCaches(context: Context, maxAgeMs: Long = 1000L * 60L * 60L * 6L): Long {
        val appCtx = context.applicationContext
        val now = System.currentTimeMillis()
        val cutoff = now - maxAgeMs.coerceAtLeast(0L)
        var freedBytes = 0L

        clearPlayerTempCaches(appCtx)

        val tempCacheDirs = listOf(
            File(appCtx.cacheDir, "http_cache"),
            File(appCtx.cacheDir, "image_cache"),
            File(appCtx.cacheDir, "coil3_disk_cache")
        )
        tempCacheDirs.forEach { dir ->
            if (!dir.exists()) return@forEach
            runCatching {
                dir.listFiles()?.forEach { child ->
                    if (child.name == "journal") return@forEach
                    if (maxAgeMs <= 0L || child.lastModified() < cutoff) {
                        val size = if (child.isDirectory) {
                            child.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                        } else {
                            child.length()
                        }
                        if (child.deleteRecursively()) {
                            freedBytes += size
                        }
                    }
                }
            }
        }

        // Sweep stray `.tmp` artifacts inside cacheDir root while leaving persistent stores intact
        runCatching {
            appCtx.cacheDir.listFiles()?.forEach { f ->
                if (f.name == "plugin_icons" || f.name == "downloaded_posters") return@forEach
                if (f.isFile && f.name.endsWith(".tmp", ignoreCase = true) && (maxAgeMs <= 0L || f.lastModified() < cutoff)) {
                    val sz = f.length()
                    if (f.delete()) freedBytes += sz
                }
            }
        }

        return freedBytes
    }
}
