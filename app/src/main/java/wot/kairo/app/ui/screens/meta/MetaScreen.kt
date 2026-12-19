package wot.kairo.app.ui.screens.meta

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import wot.kairo.app.data.AppPrefsStore
import wot.kairo.app.data.BlurSettingsStore
import wot.kairo.app.data.PipPlaybackCoordinator
import wot.kairo.app.data.RecentPlaybackItem
import wot.kairo.app.data.SubtitlePrefsStore
import wot.kairo.app.data.WatchProgressStore
import wot.kairo.app.data.WatchlistStore
import wot.kairo.app.download.DownloadItem
import wot.kairo.app.download.DownloadStatus
import wot.kairo.app.download.DownloadStore
import wot.kairo.app.ui.components.AppIcons
import wot.kairo.app.ui.components.AppToastManager
import wot.kairo.app.ui.components.ErrorStateView
import wot.kairo.app.ui.components.GlassBackdropBox
import wot.kairo.app.ui.components.M3InlineSpinner
import wot.kairo.app.ui.components.M3LoadingView
import wot.kairo.app.ui.components.PosterCard
import wot.kairo.app.ui.components.glassBlurSource
import wot.kairo.app.ui.components.horizontalScrollEdgeFade
import wot.kairo.app.ui.components.rememberGlassBlurState
import wot.kairo.app.ui.screens.OfflineMetaGroup
import wot.kairo.app.ui.theme.AppColors
import wot.kairo.app.viewmodel.MetaViewModel
import wot.kairo.app.viewmodel.StreamSheetState
import wot.kairo.player.engine.XtreamPlayerEngine
import wot.kairo.player.model.PlaybackSource
import wot.kairo.player.model.PlayerEpisodeEntry
import wot.kairo.player.model.PlayerServerEntry
import wot.kairo.player.model.PlayerSkipSegment
import wot.kairo.player.model.PlayerSubtitleSource
import wot.kairo.player.ui.PlayerPortraitMenuSheet
import wot.kairo.player.ui.XtreamVideoPlayer
import wot.kairo.provider.controller.ProviderController
import wot.kairo.provider.data.MediaCardItem
import wot.kairo.provider.data.MetaEpisodeItem
import wot.kairo.provider.data.MetaSeasonGroup
import wot.kairo.provider.data.MetaUiData
import wot.kairo.provider.data.StreamServerItem
import kotlinx.coroutines.launch

internal enum class EpisodeLayoutMode { Detailed, Grid }

internal enum class ActiveMetaPanel {
    None,
    Description,
    Range,
    DownloadPicker
}

val LocalIsInPictureInPicture = staticCompositionLocalOf { false }

private fun buildOfflineFallbackMeta(
    item: MediaCardItem,
    group: OfflineMetaGroup
): MetaUiData {
    val sorted = group.episodes.sortedWith(
        compareBy<DownloadItem> { it.episodeNumber ?: Int.MAX_VALUE }
            .thenBy { it.createdAtMs }
    )
    val isMovieLike = sorted.size <= 1 && sorted.firstOrNull()?.episodeNumber == null
    val episodes = if (isMovieLike) {
        emptyList()
    } else {
        sorted.mapIndexed { idx, dl ->
            val epNum = dl.episodeNumber ?: (idx + 1)
            MetaEpisodeItem(
                number = epNum,
                season = Regex("""(?:S|Season\s*)(\d+)""", RegexOption.IGNORE_CASE)
                    .find(dl.episodeLabel.orEmpty())
                    ?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1,
                title = dl.title.ifBlank { "Episode $epNum" },
                data = dl.mediaKey.substringAfter("::${group.metaUrl}::", dl.id),
                posterUrl = dl.posterUrl ?: group.posterUrl,
                description = null,
                score = dl.episodeScore,
                runTime = dl.runtimeMinutes,
                airDateMs = null,
                hasSub = dl.hasSub,
                hasDub = dl.hasDub
            )
        }
    }
    val seasons = if (episodes.isEmpty()) emptyList() else {
        episodes.groupBy { it.season ?: 1 }
            .entries
            .sortedBy { it.key }
            .map { (seasonNum, eps) ->
                MetaSeasonGroup(
                    seasonNumber = seasonNum,
                    displayName = "Season $seasonNum",
                    episodes = eps
                )
            }
    }
    return MetaUiData(
        title = group.title.ifBlank { item.title },
        url = group.metaUrl.ifBlank { item.url },
        apiName = group.apiName.ifBlank { item.apiName },
        apiKey = group.apiKey.ifBlank { item.apiKey },
        sourceDisplayName = ProviderController.abbreviateName(group.apiName.ifBlank { item.apiName }),
        typeLabel = group.mediaType ?: if (isMovieLike) "Movie" else "Series",
        isMovieLike = isMovieLike,
        movieDataUrl = if (isMovieLike) group.metaUrl.ifBlank { item.url } else null,
        posterUrl = group.posterUrl ?: item.posterUrl,
        backgroundUrl = group.posterUrl ?: item.posterUrl,
        logoUrl = null,
        posterHeaders = group.headers.ifEmpty { item.posterHeaders },
        year = item.year,
        score = item.score ?: sorted.firstOrNull()?.episodeScore,
        durationMinutes = sorted.firstOrNull()?.runtimeMinutes,
        contentRating = null,
        showStatus = null,
        plot = "",
        tags = emptyList(),
        actors = emptyList(),
        recommendations = emptyList(),
        comingSoon = false,
        seasons = seasons,
        hasAnySub = sorted.any { it.hasSub },
        hasAnyDub = sorted.any { it.hasDub },
        dubStatusMap = emptyMap(),
        defaultDubKey = "all"
    )
}

@Composable
fun MetaScreen(
    item: MediaCardItem,
    isTopOverlay: Boolean = true,
    offlineGroup: OfflineMetaGroup? = null,
    initialDownloadItem: DownloadItem? = null,
    isInPictureInPicture: Boolean = LocalIsInPictureInPicture.current,
    onEnterPip: (() -> Unit)? = null,
    onBack: () -> Unit,
    onMediaClick: (MediaCardItem, Rect?) -> Unit,
    onOpenDownloads: () -> Unit = {}
) {
    val vm: MetaViewModel = viewModel(key = "meta_${item.apiKey}_${item.url}")
    val offlineFallback = remember(item, offlineGroup) {
        offlineGroup?.let { buildOfflineFallbackMeta(item, it) }
    }
    LaunchedEffect(item.apiKey, item.url, offlineGroup?.groupKey) {
        vm.load(item, offlineFallback = offlineFallback)
    }

    val state by vm.uiState.collectAsState()
    val streamState by vm.streamState.collectAsState()
    val watchlist by WatchlistStore.watchlist.collectAsState()
    val isSaved = remember(watchlist, item.url, state.data?.url) {
        WatchlistStore.isInWatchlist(item.url, state.data?.url)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {}
    ) {
        when {
            state.isLoading && state.data == null -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    M3LoadingView()
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .statusBarsPadding()
                            .padding(8.dp)
                            .testTag("meta_loading_back_button")
                    ) {
                        Icon(AppIcons.ChevronBack, "Back", tint = AppColors.Primary, modifier = Modifier.size(22.dp))
                    }
                }
            }

            (state.errorMessage != null || state.data == null) && state.data == null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("meta_error_back_button")
                        ) {
                            Icon(AppIcons.ChevronBack, "Back", tint = AppColors.Primary, modifier = Modifier.size(22.dp))
                        }
                        Text(
                            text = item.title,
                            color = AppColors.TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    ErrorStateView(
                        message = state.errorMessage ?: "Failed to load details.",
                        onRetry = { vm.load(item, force = true, offlineFallback = offlineFallback) }
                    )
                }
            }

            else -> {
                val meta = state.data!!
                MetaLoadedContent(
                    meta = meta,
                    fallbackItem = item,
                    initialDownloadItem = initialDownloadItem,
                    isEpisodesLoading = state.isLoading,
                    isOfflineFallback = state.isOfflineFallback,
                    isSaved = isSaved,
                    isTopOverlay = isTopOverlay,
                    isInPictureInPicture = isInPictureInPicture,
                    onEnterPip = onEnterPip,
                    streamState = streamState,
                    onBack = {
                        vm.dismissPlayer()
                        onBack()
                    },
                    onDismissPlayerOnly = { vm.dismissPlayer() },
                    onToggleWatchlist = {
                        val totalEps = meta.seasons.sumOf { it.episodes.size }
                        val singleMovieLike = meta.isMovieLike || totalEps <= 1
                        val saveItem = MediaCardItem(
                            title = meta.title,
                            url = meta.url,
                            apiName = meta.apiName,
                            apiKey = meta.apiKey.ifBlank { item.apiKey },
                            posterUrl = meta.posterUrl ?: item.posterUrl,
                            posterHeaders = meta.posterHeaders.ifEmpty { item.posterHeaders },
                            type = if (singleMovieLike && totalEps <= 1) "Movie" else meta.typeLabel,
                            shortType = if (singleMovieLike && totalEps <= 1) "Movie" else item.shortType,
                            quality = item.quality,
                            score = meta.score ?: item.score,
                            year = meta.year ?: item.year,
                            episodeCount = totalEps.takeIf { it > 1 }
                        )
                        val added = WatchlistStore.toggleWatchlist(saveItem, alternateUrl = item.url)
                        AppToastManager.showSuccess(
                            if (added) "Saved to Library" else "Removed from Library"
                        )
                    },
                    onEpisodeClick = { ep, offlineDl -> vm.openStreamsForEpisode(meta, ep, offlineDownload = offlineDl) },
                    onMovieStreamsClick = { offlineDl, expandSheet ->
                        vm.openStreamsForMovie(meta, offlineDownload = offlineDl, expandSheet = expandSheet)
                    },
                    onSelectServer = { srv -> vm.selectServer(srv) },
                    onSelectServerId = { srvId -> vm.selectServerById(srvId) },
                    onHandlePlaybackError = { srvId -> vm.handlePlaybackErrorForServer(srvId) },
                    onClearFailover = { vm.clearFailoverMessage() },
                    onMinimizeStreams = { vm.minimizeStreams() },
                    onExpandStreams = { vm.expandStreams() },
                    onRetryStreams = { vm.retryStreams() },
                    onMediaClick = onMediaClick,
                    onOpenDownloads = onOpenDownloads
                )
            }
        }
    }
}

@Composable
private fun MetaLoadedContent(
    meta: MetaUiData,
    fallbackItem: MediaCardItem,
    initialDownloadItem: DownloadItem?,
    isEpisodesLoading: Boolean,
    isOfflineFallback: Boolean,
    isSaved: Boolean,
    isTopOverlay: Boolean,
    isInPictureInPicture: Boolean,
    onEnterPip: (() -> Unit)?,
    streamState: StreamSheetState,
    onBack: () -> Unit,
    onDismissPlayerOnly: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onEpisodeClick: (MetaEpisodeItem, DownloadItem?) -> Unit,
    onMovieStreamsClick: (DownloadItem?, Boolean) -> Unit,
    onSelectServer: (StreamServerItem) -> Unit,
    onSelectServerId: (String) -> Unit,
    onHandlePlaybackError: (String) -> Boolean,
    onClearFailover: () -> Unit,
    onMinimizeStreams: () -> Unit,
    onExpandStreams: () -> Unit,
    onRetryStreams: () -> Unit,
    onMediaClick: (MediaCardItem, Rect?) -> Unit,
    onOpenDownloads: () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val isLightPalette = AppColors.IsLight
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val blurRadius by BlurSettingsStore.blurRadius.collectAsState()
    val subtitleStyle by SubtitlePrefsStore.subtitleStyle.collectAsState()
    val defaultQualityHeight by AppPrefsStore.defaultQualityHeight.collectAsState()
    val preferredAudioLang by AppPrefsStore.preferredAudioLanguage.collectAsState()
    val preferredSecondaryAudioLang by AppPrefsStore.preferredSecondaryAudioLanguage.collectAsState()
    val preferredSubtitleLang by AppPrefsStore.preferredSubtitleLanguage.collectAsState()
    val downloads by DownloadStore.downloads.collectAsState()
    val progressMap by WatchProgressStore.progressByMediaKey.collectAsState()
    val seriesLastWatchedMap by WatchProgressStore.seriesLastWatched.collectAsState()
    val metaGlassState = rememberGlassBlurState()
    val playerGlassState = rememberGlassBlurState()

    val playerEngine = remember {
        XtreamPlayerEngine(context, ProviderController.playbackOkHttpClient())
    }

    LaunchedEffect(
        playerEngine,
        defaultQualityHeight,
        preferredAudioLang,
        preferredSecondaryAudioLang,
        preferredSubtitleLang
    ) {
        playerEngine.updatePreferences(
            preferredQualityHeight = defaultQualityHeight.takeIf { it > 0 },
            preferredAudioLang = preferredAudioLang,
            secondaryAudioLang = preferredSecondaryAudioLang.takeIf { !it.equals("None", ignoreCase = true) },
            preferredSubLang = preferredSubtitleLang.takeIf { !it.equals("Off", ignoreCase = true) }
        )
    }

    var activePanel by remember(meta.url) { mutableStateOf(ActiveMetaPanel.None) }
    var downloadEpisodeTarget by remember(meta.url) { mutableStateOf<MetaEpisodeItem?>(null) }
    var previewEpisode by remember(meta.url) { mutableStateOf<MetaEpisodeItem?>(null) }
    var selectedSeasonIndex by remember(meta.url) { mutableIntStateOf(0) }
    var selectedRangeIndex by remember(meta.url, selectedSeasonIndex) { mutableIntStateOf(0) }
    var episodeLayout by remember { mutableStateOf(EpisodeLayoutMode.Detailed) }
    var isPlayerFullscreen by remember(meta.url) { mutableStateOf(false) }
    var showPortraitMenuSheet by remember(meta.url) { mutableStateOf(false) }
    var audioServerFilter by remember(meta.url) { mutableStateOf<String?>(null) }
    var autoPlayActiveSession by remember(meta.url) { mutableStateOf(false) }
    var isRecommendationsDrawerOpen by remember(meta.url) { mutableStateOf(false) }
    var initialOfflineTriggered by remember(meta.url, initialDownloadItem?.id) { mutableStateOf(false) }
    var lastReportedErrorKey by remember(meta.url) { mutableStateOf<String?>(null) }

    val downloadByMediaKey = remember(downloads) {
        downloads
            .groupBy { it.mediaKey }
            .mapValues { (_, list) ->
                list.firstOrNull { it.status == DownloadStatus.COMPLETED }
                    ?: list.firstOrNull {
                        it.status == DownloadStatus.DOWNLOADING ||
                            it.status == DownloadStatus.QUEUED ||
                            it.status == DownloadStatus.PAUSED
                    }
                    ?: list.first()
            }
    }

    val isPlayerActive = streamState.activeKey != null
    val isUnavailable = isPlayerActive && !streamState.isLoading && streamState.servers.isEmpty()

    // Force light status bar icons (white) while the dark player / unavailable overlay is active at top
    DisposableEffect(isPlayerActive, isPlayerFullscreen, isLightPalette, view) {
        val activity = context.findMetaActivity()
        if (activity != null) {
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.isAppearanceLightStatusBars = if (isPlayerActive) false else isLightPalette
        }
        onDispose {
            val act = context.findMetaActivity()
            if (act != null) {
                WindowCompat.getInsetsController(act.window, view)
                    .isAppearanceLightStatusBars = isLightPalette
            }
        }
    }

    DisposableEffect(playerEngine) {
        onDispose {
            PipPlaybackCoordinator.clearPlayback(System.identityHashCode(playerEngine))
            WatchProgressStore.flushToDisk()
            playerEngine.onProgressUpdate = null
            playerEngine.clearPlayerCaches()
            playerEngine.release()
            ProviderController.clearPlayerTempCaches(context)
        }
    }

    val playerUiState by playerEngine.uiState.collectAsState()
    val isPipEligiblePlayback = isPlayerActive &&
        playerUiState.isPlaying &&
        !playerUiState.hasEnded &&
        playerUiState.errorMessage == null
    LaunchedEffect(
        playerEngine,
        isPipEligiblePlayback,
        playerUiState.videoWidth,
        playerUiState.videoHeight
    ) {
        PipPlaybackCoordinator.updatePlayback(
            engineId = System.identityHashCode(playerEngine),
            isPlaying = isPipEligiblePlayback,
            videoWidth = playerUiState.videoWidth,
            videoHeight = playerUiState.videoHeight
        )
    }

    DisposableEffect(lifecycleOwner, playerEngine, isInPictureInPicture) {
        val observer = LifecycleEventObserver { _, event ->
            if ((event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) && !isInPictureInPicture) {
                playerEngine.pause()
                WatchProgressStore.flushToDisk()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val seasons = remember(meta.seasons) { meta.seasons }
    val allEpisodesFlat = remember(seasons) { seasons.flatMap { it.episodes } }
    val activeStreamEpisode = remember(allEpisodesFlat, streamState.activeEpisodeData) {
        val data = streamState.activeEpisodeData ?: return@remember null
        allEpisodesFlat.firstOrNull { it.data == data }
    }

    val currentActiveEpisode by rememberUpdatedState(activeStreamEpisode)
    val currentMetaUrl by rememberUpdatedState(meta.url)
    val currentMovieTitle by rememberUpdatedState(meta.title)
    LaunchedEffect(playerEngine) {
        playerEngine.onProgressUpdate = { _, posMs, durMs ->
            val ep = currentActiveEpisode
            if (ep != null) {
                WatchProgressStore.recordProgress(
                    seriesUrl = currentMetaUrl,
                    mediaKey = WatchProgressStore.episodeMediaKey(currentMetaUrl, ep.data),
                    episodeData = ep.data,
                    episodeNumber = ep.number,
                    seasonNumber = ep.season,
                    episodeTitle = ep.title,
                    positionMs = posMs,
                    durationMs = durMs
                )
            } else {
                WatchProgressStore.recordProgress(
                    seriesUrl = currentMetaUrl,
                    mediaKey = WatchProgressStore.movieMediaKey(currentMetaUrl),
                    episodeTitle = currentMovieTitle,
                    positionMs = posMs,
                    durationMs = durMs
                )
            }
        }
    }

    // Auto-start requested offline DownloadItem when opened from OfflineMetaScreen
    LaunchedEffect(meta.url, initialDownloadItem?.id) {
        val dl = initialDownloadItem ?: return@LaunchedEffect
        if (initialOfflineTriggered) return@LaunchedEffect
        initialOfflineTriggered = true
        autoPlayActiveSession = true
        if (seasons.any { it.episodes.isNotEmpty() }) {
            val matchedEp = allEpisodesFlat.firstOrNull { ep ->
                WatchProgressStore.episodeMediaKey(meta.url, ep.data) == dl.mediaKey ||
                    (dl.episodeNumber != null && ep.number == dl.episodeNumber)
            } ?: allEpisodesFlat.firstOrNull()
            if (matchedEp != null) {
                val sIdx = seasons.indexOfFirst { s -> s.episodes.contains(matchedEp) }
                if (sIdx >= 0) selectedSeasonIndex = sIdx
                onEpisodeClick(matchedEp, dl)
            }
        } else {
            onMovieStreamsClick(dl, false)
        }
    }

    LaunchedEffect(isPlayerActive, isPlayerFullscreen) {
        if (!isPlayerActive) {
            isPlayerFullscreen = false
            showPortraitMenuSheet = false
            autoPlayActiveSession = false
            lastReportedErrorKey = null
            playerEngine.clear()
        } else if (isPlayerFullscreen) {
            showPortraitMenuSheet = false
            isRecommendationsDrawerOpen = false
        }
    }

    LaunchedEffect(isUnavailable) {
        if (isUnavailable) {
            showPortraitMenuSheet = false
            playerEngine.stopImmediatelyForSwitch()
        }
    }

    // Backhandlers in priority order
    BackHandler(enabled = isTopOverlay && previewEpisode != null) {
        previewEpisode = null
    }
    BackHandler(enabled = isTopOverlay && isRecommendationsDrawerOpen && !isPlayerFullscreen) {
        isRecommendationsDrawerOpen = false
    }
    BackHandler(enabled = isTopOverlay && activePanel == ActiveMetaPanel.Range && previewEpisode == null) {
        activePanel = ActiveMetaPanel.None
    }
    BackHandler(enabled = isTopOverlay && showPortraitMenuSheet && isPlayerActive && !isPlayerFullscreen && previewEpisode == null) {
        showPortraitMenuSheet = false
    }
    BackHandler(
        enabled = isTopOverlay &&
            isPlayerActive &&
            !isPlayerFullscreen &&
            !showPortraitMenuSheet &&
            !isRecommendationsDrawerOpen &&
            previewEpisode == null &&
            activePanel == ActiveMetaPanel.None &&
            !streamState.isExpanded
    ) {
        showPortraitMenuSheet = false
        autoPlayActiveSession = false
        playerEngine.clearPlayerCaches()
        ProviderController.clearPlayerTempCaches(context)
        onDismissPlayerOnly()
    }

    LaunchedEffect(playerUiState.hasUserStarted) {
        if (playerUiState.hasUserStarted) {
            autoPlayActiveSession = true
        }
    }

    // Sync progressive failover prompt -> player HUD overlay
    LaunchedEffect(streamState.failoverMessage) {
        playerEngine.setStatusMessage(streamState.failoverMessage)
    }

    LaunchedEffect(playerUiState.isPrepared) {
        if (playerUiState.isPrepared) {
            onClearFailover()
        }
    }

    // Auto-failover to next server when current server fails
    val selectedServer = streamState.selectedServer
    LaunchedEffect(playerUiState.errorMessage, selectedServer?.id) {
        val err = playerUiState.errorMessage
        val srv = selectedServer
        if (!err.isNullOrBlank() &&
            srv != null &&
            !srv.id.startsWith("offline::") &&
            streamState.activeKey != null
        ) {
            val errKey = "${streamState.activeKey}::${srv.id}"
            if (lastReportedErrorKey != errKey) {
                lastReportedErrorKey = errKey
                if (playerUiState.hasUserStarted) {
                    autoPlayActiveSession = true
                }
                onHandlePlaybackError(srv.id)
            }
        }
    }

    // Sync selected stream server to player engine (with resume timestamp & autoPlay preserved across failover)
    LaunchedEffect(streamState.activeKey, selectedServer?.id) {
        if (streamState.activeKey == null) {
            playerEngine.clear()
        } else if (selectedServer != null) {
            val resumeMs = if (streamState.activeEpisodeData != null) {
                val eKey = WatchProgressStore.episodeMediaKey(meta.url, streamState.activeEpisodeData)
                progressMap[eKey]?.let { if (it.fraction < 0.94f) it.positionMs else 0L } ?: 0L
            } else {
                val mKey = WatchProgressStore.movieMediaKey(meta.url)
                progressMap[mKey]?.let { if (it.fraction < 0.94f) it.positionMs else 0L } ?: 0L
            }

            if (selectedServer.id.startsWith("offline::") && streamState.offlineSource != null) {
                val off = streamState.offlineSource.copy(
                    initialResumeMs = if (streamState.offlineSource.initialResumeMs > 0L) {
                        streamState.offlineSource.initialResumeMs
                    } else resumeMs,
                    autoPlay = true
                )
                playerEngine.loadAndPrebuffer(off)
            } else {
                val mergedSubs = (selectedServer.subtitles + streamState.subtitles)
                    .filter { it.url.isNotBlank() }
                    .distinctBy { it.url.trim() }
                    .map { sub ->
                        PlayerSubtitleSource(
                            id = sub.id,
                            label = sub.label,
                            language = sub.language,
                            url = sub.url,
                            mimeType = sub.mimeType,
                            headers = sub.headers
                        )
                    }

                val epLabel = if (streamState.barLabel != "Movie") {
                    "${streamState.barLabel} • ${streamState.subtitle}"
                } else {
                    ""
                }

                playerEngine.loadAndPrebuffer(
                    PlaybackSource(
                        id = "${streamState.activeKey}::${selectedServer.id}",
                        title = meta.title,
                        episodeLabel = epLabel,
                        streamUrl = selectedServer.url,
                        headers = selectedServer.headers,
                        mimeType = selectedServer.mimeType,
                        qualityLabel = selectedServer.qualityLabel,
                        audioTag = selectedServer.audioTag,
                        typeBadge = selectedServer.typeBadge,
                        externalSubtitles = mergedSubs,
                        mediaType = meta.typeLabel,
                        initialResumeMs = resumeMs,
                        autoPlay = autoPlayActiveSession,
                        infoHash = selectedServer.infoHash,
                        fileIdx = selectedServer.fileIdx,
                        sources = selectedServer.sources
                    )
                )
            }
        }
    }

    LaunchedEffect(streamState.activeKey, activeStreamEpisode?.number, meta.url) {
        if (streamState.activeKey == null) {
            playerEngine.updateSkipSegments(emptyList())
        } else {
            val epNum = activeStreamEpisode?.number
            val isAnimeLike = meta.typeLabel.contains("Anime", ignoreCase = true) ||
                meta.tags.any { it.contains("Anime", ignoreCase = true) } ||
                meta.hasAnySub || meta.hasAnyDub
            if (epNum != null && epNum > 0) {
                val skipSegs = runCatching {
                    ProviderController.fetchAniSkipSegments(
                        title = meta.title,
                        episodeNumber = epNum,
                        year = meta.year,
                        metaUrl = meta.url,
                        isAnimeLike = isAnimeLike
                    )
                }.getOrDefault(emptyList())
                playerEngine.updateSkipSegments(
                    skipSegs.map { seg ->
                        PlayerSkipSegment(
                            type = seg.type,
                            label = seg.label,
                            startMs = seg.startMs,
                            endMs = seg.endMs
                        )
                    }
                )
            } else {
                playerEngine.updateSkipSegments(emptyList())
            }
        }
    }

    LaunchedEffect(playerUiState.hasUserStarted, playerUiState.isPrepared, streamState.activeKey) {
        if (streamState.activeKey != null && (playerUiState.hasUserStarted || playerUiState.isPrepared)) {
            val ep = activeStreamEpisode
            val totalEps = meta.seasons.sumOf { it.episodes.size }
            val recentCard = MediaCardItem(
                title = meta.title,
                url = meta.url,
                apiName = meta.apiName,
                apiKey = meta.apiKey.ifBlank { fallbackItem.apiKey },
                posterUrl = meta.posterUrl ?: fallbackItem.posterUrl,
                posterHeaders = meta.posterHeaders.ifEmpty { fallbackItem.posterHeaders },
                type = if (ep == null && (meta.isMovieLike || totalEps <= 1)) "Movie" else meta.typeLabel,
                shortType = if (ep == null && (meta.isMovieLike || totalEps <= 1)) "Movie" else fallbackItem.shortType,
                quality = fallbackItem.quality,
                score = meta.score ?: fallbackItem.score,
                year = meta.year ?: fallbackItem.year,
                hasSub = ep?.hasSub ?: meta.hasAnySub,
                hasDub = ep?.hasDub ?: meta.hasAnyDub,
                episodeCount = totalEps.takeIf { it > 1 }
            )
            val mKey = if (ep != null) {
                WatchProgressStore.episodeMediaKey(meta.url, ep.data)
            } else {
                WatchProgressStore.movieMediaKey(meta.url)
            }
            WatchlistStore.recordPlaybackRecent(
                RecentPlaybackItem(
                    mediaKey = mKey,
                    cardItem = recentCard,
                    episodeData = ep?.data,
                    episodeNumber = ep?.number,
                    seasonNumber = ep?.season,
                    episodeTitle = ep?.title,
                    thumbnailUrl = ep?.posterUrl ?: meta.backgroundUrl ?: meta.posterUrl ?: fallbackItem.posterUrl,
                    runtimeMinutes = ep?.runTime ?: meta.durationMinutes,
                    score = ep?.score ?: meta.score,
                    hasSub = ep?.hasSub ?: meta.hasAnySub,
                    hasDub = ep?.hasDub ?: meta.hasAnyDub
                )
            )
        }
    }

    LaunchedEffect(streamState.subtitles, selectedServer?.id) {
        if (streamState.activeKey != null && selectedServer != null && streamState.subtitles.isNotEmpty()) {
            val mapped = (selectedServer.subtitles + streamState.subtitles)
                .filter { it.url.isNotBlank() }
                .distinctBy { it.url.trim() }
                .map { sub ->
                    PlayerSubtitleSource(
                        id = sub.id,
                        label = sub.label,
                        language = sub.language,
                        url = sub.url,
                        mimeType = sub.mimeType,
                        headers = sub.headers
                    )
                }
            playerEngine.updateExternalSubtitles(mapped)
        }
    }

    val safeSeasonIndex = selectedSeasonIndex.coerceIn(0, (seasons.size - 1).coerceAtLeast(0))
    val currentSeason = seasons.getOrNull(safeSeasonIndex)
    val baseSeasonEpisodes = remember(currentSeason) { currentSeason?.episodes.orEmpty() }
    val hasEpisodes = seasons.any { it.episodes.isNotEmpty() }

    val episodeChunks = remember(baseSeasonEpisodes) { buildEpisodeChunks(baseSeasonEpisodes, chunkSize = 50) }
    val safeRangeIndex = selectedRangeIndex.coerceIn(0, (episodeChunks.size - 1).coerceAtLeast(0))
    val currentChunk = episodeChunks.getOrNull(safeRangeIndex)
    val visibleEpisodes = currentChunk?.episodes.orEmpty()

    val normSeriesUrl = remember(meta.url) { WatchlistStore.normalizeUrl(meta.url) }
    val continueProgress = if (hasEpisodes) seriesLastWatchedMap[normSeriesUrl] else null
    val movieProgressFraction = if (!hasEpisodes) {
        progressMap[WatchProgressStore.movieMediaKey(meta.url)]?.fraction ?: 0f
    } else 0f

    val progressByEpData = remember(progressMap, meta.url, visibleEpisodes) {
        visibleEpisodes.associate { ep ->
            val key = WatchProgressStore.episodeMediaKey(meta.url, ep.data)
            ep.data to (progressMap[key]?.fraction ?: 0f)
        }
    }

    val activeStreamLabel = remember(streamState.activeKey, streamState.barLabel, streamState.servers.size, streamState.isLoading) {
        if (streamState.activeKey == null) null
        else {
            val base = streamState.barLabel.ifBlank { "Stream" }
            if (streamState.isLoading && streamState.servers.isEmpty()) base
            else "$base (${streamState.servers.size})"
        }
    }

    val allPlayerEpisodes = remember(seasons, streamState.activeEpisodeData, meta.backgroundUrl, meta.posterUrl, progressMap, downloadByMediaKey) {
        val fallbackThumb = meta.backgroundUrl ?: meta.posterUrl
        seasons.flatMap { season ->
            season.episodes.mapIndexed { idx, ep ->
                val epKey = WatchProgressStore.episodeMediaKey(meta.url, ep.data)
                val dl = downloadByMediaKey["ep::${meta.url}::${ep.data}"]
                PlayerEpisodeEntry(
                    key = "${season.seasonNumber}_${idx}_${ep.season}_${ep.number}_${ep.data}",
                    number = ep.number,
                    season = ep.season ?: season.seasonNumber,
                    title = ep.title,
                    subtitle = ep.runTime?.takeIf { it > 0 }?.let { "${it}m" },
                    thumbnailUrl = ep.posterUrl ?: fallbackThumb,
                    thumbnailHeaders = meta.posterHeaders,
                    score = ep.score,
                    hasSub = ep.hasSub,
                    hasDub = ep.hasDub,
                    isDownloaded = dl?.status == DownloadStatus.COMPLETED,
                    progressFraction = progressMap[epKey]?.fraction ?: 0f,
                    isPlaying = streamState.activeEpisodeData != null && ep.data == streamState.activeEpisodeData
                )
            }
        }
    }

    val playerServers = remember(streamState.servers, selectedServer?.id) {
        streamState.servers.map { srv ->
            PlayerServerEntry(
                id = srv.id,
                name = srv.name,
                qualityLabel = srv.qualityLabel,
                typeBadge = srv.typeBadge,
                audioTag = srv.audioTag,
                subtitleCount = srv.subtitleCount,
                extraInfo = srv.extraInfo,
                isSelected = selectedServer?.id == srv.id
            )
        }
    }

    val detailRows = remember(meta) {
        buildList {
            meta.durationMinutes?.takeIf { it > 0 }?.let { add("Runtime" to "$it min") }
            meta.showStatus?.takeIf { it.isNotBlank() }?.let { add("Status" to it) }
            meta.contentRating?.takeIf { it.isNotBlank() }?.let { add("Rated" to it) }
            if (meta.hasAnySub || meta.hasAnyDub) {
                val audioText = listOfNotNull(
                    if (meta.hasAnySub) "Sub" else null,
                    if (meta.hasAnyDub) "Dub" else null
                ).joinToString(" / ")
                if (audioText.isNotBlank()) add("Audio" to audioText)
            }
            if (meta.tags.isNotEmpty()) {
                add("Genres" to meta.tags.take(10).joinToString(", "))
            }
        }
    }

    val currentFullscreenState by rememberUpdatedState(isPlayerFullscreen)
    val currentEpisodesState by rememberUpdatedState(allPlayerEpisodes)
    val currentServersState by rememberUpdatedState(playerServers)
    val currentAllEpsState by rememberUpdatedState(allEpisodesFlat)
    val currentSeasonsState by rememberUpdatedState(seasons)
    val currentBlurRadius by rememberUpdatedState(blurRadius)
    val currentSubtitleStyle by rememberUpdatedState(subtitleStyle)
    val currentNavBg by rememberUpdatedState(AppColors.NavBarBg)
    val currentAudioFilter by rememberUpdatedState(audioServerFilter)
    val currentPortraitMenuOpen by rememberUpdatedState(showPortraitMenuSheet)
    val currentDownloadsMap by rememberUpdatedState(downloadByMediaKey)
    val currentActiveEpData by rememberUpdatedState(streamState.activeEpisodeData)
    val currentPipState by rememberUpdatedState(isInPictureInPicture)
    val currentOnEnterPip by rememberUpdatedState(onEnterPip)

    val sharedVideoPlayer = remember(playerEngine, playerGlassState) {
        movableContentOf {
            XtreamVideoPlayer(
                engine = playerEngine,
                isFullscreen = currentFullscreenState,
                episodes = currentEpisodesState,
                servers = currentServersState,
                subtitleStyle = currentSubtitleStyle,
                audioServerFilter = currentAudioFilter,
                onAudioServerFilterChange = { audioServerFilter = it },
                isPortraitMenuOpen = currentPortraitMenuOpen,
                isInPictureInPicture = currentPipState,
                glassContainer = { mod, shape, content ->
                    GlassBackdropBox(
                        glassState = playerGlassState,
                        blurRadiusDp = currentBlurRadius,
                        shape = shape,
                        tintColor = currentNavBg.copy(alpha = 0.68f),
                        borderColor = null,
                        modifier = mod,
                        content = content
                    )
                },
                surfaceModifier = Modifier.glassBlurSource(playerGlassState),
                onFullscreenChange = { isPlayerFullscreen = it },
                onPortraitBack = {
                    showPortraitMenuSheet = false
                    autoPlayActiveSession = false
                    playerEngine.clearPlayerCaches()
                    ProviderController.clearPlayerTempCaches(context)
                    onBack()
                },
                onOpenPortraitMenu = { showPortraitMenuSheet = true },
                onSelectEpisode = { entry ->
                    val targetEp = currentAllEpsState.firstOrNull {
                        it.number == entry.number && (it.season == entry.season || entry.season == null)
                    } ?: currentAllEpsState.firstOrNull { it.title == entry.title }
                    if (targetEp != null) {
                        val sIdx = currentSeasonsState.indexOfFirst { s -> s.episodes.contains(targetEp) }
                        if (sIdx >= 0) selectedSeasonIndex = sIdx
                        if (targetEp.data != currentActiveEpData) {
                            playerEngine.stopImmediatelyForSwitch()
                        }
                        val epDl = currentDownloadsMap["ep::${meta.url}::${targetEp.data}"]
                        onEpisodeClick(targetEp, epDl)
                    }
                },
                onSelectServer = onSelectServerId,
                onEnterPip = currentOnEnterPip
            )
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val bannerHeight: Dp = statusBarTop + (maxWidth * 9f / 16f)
        val panelHeight: Dp = (maxHeight - bannerHeight).coerceAtLeast(240.dp)
        val stickyFadeSpanPx = with(density) { (bannerHeight - statusBarTop - 52.dp).coerceAtLeast(56.dp).toPx() }

        val drawerWidthDp = (maxWidth * 0.78f).coerceAtMost(320.dp)
        val drawerWidthPx = with(density) { drawerWidthDp.toPx() }
        val drawerProgress by animateFloatAsState(
            targetValue = if (isRecommendationsDrawerOpen && !isPlayerFullscreen) 1f else 0f,
            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            label = "recommendationsDrawerProgress"
        )

        val stickyRevealProgress by remember(stickyFadeSpanPx) {
            derivedStateOf {
                if (listState.firstVisibleItemIndex > 0) 1f
                else (listState.firstVisibleItemScrollOffset / stickyFadeSpanPx).coerceIn(0f, 1f)
            }
        }

        val morphTopInsetDp = if (isPlayerActive) bannerHeight else statusBarTop + 52.dp
        val morphAnchorPx = with(density) { morphTopInsetDp.toPx() }
        val isMorphBarEligible by remember(hasEpisodes, morphAnchorPx) {
            derivedStateOf {
                val targetIndex = if (hasEpisodes) 2 else 1
                val idx = listState.firstVisibleItemIndex
                if (idx > targetIndex) {
                    true
                } else if (idx == targetIndex) {
                    val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
                    if (hasEpisodes) {
                        info == null || info.offset <= morphAnchorPx
                    } else {
                        info == null || (info.offset + info.size) <= morphAnchorPx
                    }
                } else {
                    false
                }
            }
        }
        val showScrollMorphBar = isMorphBarEligible &&
            !isPlayerFullscreen &&
            !isInPictureInPicture &&
            activePanel == ActiveMetaPanel.None &&
            !streamState.isExpanded &&
            !showPortraitMenuSheet

        val episodeThumbFallback = meta.backgroundUrl ?: meta.posterUrl

        // DeepSeek-style Left Recommendations Rail sitting behind/beside the main shifted content pane
        if (meta.recommendations.isNotEmpty() && drawerProgress > 0.005f) {
            MetaRecommendationsSplitDrawer(
                recommendations = meta.recommendations,
                onClose = { isRecommendationsDrawerOpen = false },
                onSelectMedia = { rec, bounds ->
                    isRecommendationsDrawerOpen = false
                    onMediaClick(rec, bounds)
                },
                modifier = Modifier
                    .width(drawerWidthDp)
                    .align(Alignment.CenterStart)
                    .graphicsLayer {
                        translationX = -drawerWidthPx * 0.20f * (1f - drawerProgress)
                        alpha = drawerProgress
                    }
            )
        }

        // Main Meta Content Pane (shifts right & rounds edges when Recommendations Split Drawer opens)
        val paneCornerDp = (22f * drawerProgress).dp
        val paneShape = RoundedCornerShape(paneCornerDp)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = drawerWidthPx * drawerProgress
                    shape = paneShape
                    clip = drawerProgress > 0.01f
                    shadowElevation = if (drawerProgress > 0.01f) with(density) { 18.dp.toPx() } else 0f
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .glassBlurSource(metaGlassState)
                    .background(AppColors.Background)
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(bottom = 84.dp)
                ) {
                    item(key = "hero_backdrop") {
                        if (isPlayerActive) {
                            Spacer(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(bannerHeight)
                                    .background(Color.Black)
                            )
                        } else {
                            MetaTopBanner(
                                meta = meta,
                                fallbackPoster = fallbackItem.posterUrl,
                                bannerHeight = bannerHeight,
                                onBack = onBack
                            )
                        }
                    }

                    item(key = "title_and_actions") {
                        MetaTitleAndActions(
                            meta = meta,
                            isSaved = isSaved,
                            hasEpisodes = hasEpisodes,
                            activeStreamLabel = activeStreamLabel,
                            isStreamExpanded = streamState.isExpanded,
                            continueProgress = continueProgress,
                            movieProgressFraction = movieProgressFraction,
                            hasRecommendations = meta.recommendations.isNotEmpty(),
                            isRecommendationsOpen = isRecommendationsDrawerOpen,
                            onContinueClick = continueProgress?.let { prog ->
                                {
                                    val targetEp = allEpisodesFlat.firstOrNull { ep ->
                                        (prog.episodeData != null && ep.data == prog.episodeData) ||
                                            (prog.episodeNumber != null && ep.number == prog.episodeNumber)
                                    } ?: allEpisodesFlat.firstOrNull()
                                    if (targetEp != null) {
                                        val sIdx = seasons.indexOfFirst { s -> s.episodes.contains(targetEp) }
                                        if (sIdx >= 0) selectedSeasonIndex = sIdx
                                        autoPlayActiveSession = true
                                        if (targetEp.data != streamState.activeEpisodeData) {
                                            playerEngine.stopImmediatelyForSwitch()
                                        }
                                        val epDl = downloadByMediaKey["ep::${meta.url}::${targetEp.data}"]
                                        onEpisodeClick(targetEp, epDl)
                                    }
                                }
                            },
                            onToggleRecommendations = {
                                if (streamState.isExpanded) onMinimizeStreams()
                                activePanel = ActiveMetaPanel.None
                                isRecommendationsDrawerOpen = !isRecommendationsDrawerOpen
                            },
                            onExpandStreams = {
                                activePanel = ActiveMetaPanel.None
                                onExpandStreams()
                            },
                            onToggleWatchlist = onToggleWatchlist,
                            onOpenDescription = {
                                if (streamState.isExpanded) onMinimizeStreams()
                                activePanel = ActiveMetaPanel.Description
                            },
                            onSeeDownloads = {
                                playerEngine.pause()
                                onOpenDownloads()
                            },
                            onMoviePlayClick = {
                                activePanel = ActiveMetaPanel.None
                                autoPlayActiveSession = true
                                val movieDl = downloadByMediaKey["movie::${meta.url}"]
                                if (streamState.activeKey != null) {
                                    playerEngine.startPlayback()
                                } else {
                                    onMovieStreamsClick(movieDl, false)
                                }
                            },
                            onMovieServersClick = {
                                activePanel = ActiveMetaPanel.None
                                val movieDl = downloadByMediaKey["movie::${meta.url}"]
                                onMovieStreamsClick(movieDl, true)
                            },
                            onDownloadMovie = {
                                if (streamState.isExpanded) onMinimizeStreams()
                                downloadEpisodeTarget = null
                                activePanel = ActiveMetaPanel.DownloadPicker
                            }
                        )
                    }

                    if (hasEpisodes || isEpisodesLoading) {
                        item(key = "episodes_header") {
                            MetaEpisodesHeader(
                                episodeCount = baseSeasonEpisodes.size,
                                rangeLabel = currentChunk?.label,
                                showRangeButton = episodeChunks.size > 1,
                                episodeLayout = episodeLayout,
                                onOpenRangePicker = {
                                    if (streamState.isExpanded) onMinimizeStreams()
                                    activePanel = ActiveMetaPanel.Range
                                },
                                onToggleLayout = {
                                    episodeLayout = if (episodeLayout == EpisodeLayoutMode.Detailed) {
                                        EpisodeLayoutMode.Grid
                                    } else {
                                        EpisodeLayoutMode.Detailed
                                    }
                                }
                            )
                        }

                        if (seasons.size > 1) {
                            item(key = "seasons_row") {
                                MetaSeasonsRow(
                                    seasons = seasons,
                                    selectedSeasonIndex = safeSeasonIndex,
                                    onSelectSeason = { idx ->
                                        selectedSeasonIndex = idx
                                        selectedRangeIndex = 0
                                    }
                                )
                            }
                        }

                        if (hasEpisodes) {
                            when (episodeLayout) {
                                EpisodeLayoutMode.Detailed -> {
                                    itemsIndexed(
                                        items = visibleEpisodes,
                                        key = { idx, it -> "ep_det_${idx}_${it.season}_${it.number}_${it.data}" }
                                    ) { _, ep ->
                                        val epDownload = downloadByMediaKey["ep::${meta.url}::${ep.data}"]
                                        DetailedEpisodeRow(
                                            episode = ep,
                                            fallbackPoster = episodeThumbFallback,
                                            headers = meta.posterHeaders,
                                            mediaType = meta.typeLabel,
                                            isActive = streamState.activeEpisodeData != null && ep.data == streamState.activeEpisodeData,
                                            progressFraction = progressByEpData[ep.data] ?: 0f,
                                            downloadItem = epDownload,
                                            onDownloadClick = {
                                                if (streamState.isExpanded) onMinimizeStreams()
                                                downloadEpisodeTarget = ep
                                                activePanel = ActiveMetaPanel.DownloadPicker
                                            },
                                            onLongHoldPreview = { target -> previewEpisode = target },
                                            onClick = {
                                                activePanel = ActiveMetaPanel.None
                                                if (ep.data != streamState.activeEpisodeData) {
                                                    autoPlayActiveSession = false
                                                    playerEngine.stopImmediatelyForSwitch()
                                                }
                                                onEpisodeClick(ep, epDownload)
                                            }
                                        )
                                    }
                                }

                                EpisodeLayoutMode.Grid -> {
                                    val gridRows = visibleEpisodes.chunked(5)
                                    items(gridRows.size, key = { "ep_grid_$it" }) { rowIdx ->
                                        EpisodeNumberGridRow(
                                            rowEpisodes = gridRows[rowIdx],
                                            fallbackPoster = episodeThumbFallback,
                                            headers = meta.posterHeaders,
                                            metaUrl = meta.url,
                                            downloadByMediaKey = downloadByMediaKey,
                                            progressByEpisodeData = progressByEpData,
                                            activeEpisodeData = streamState.activeEpisodeData,
                                            onDownloadClick = { ep ->
                                                if (streamState.isExpanded) onMinimizeStreams()
                                                downloadEpisodeTarget = ep
                                                activePanel = ActiveMetaPanel.DownloadPicker
                                            },
                                            onLongHoldPreview = { target -> previewEpisode = target },
                                            onEpisodeClick = { ep ->
                                                activePanel = ActiveMetaPanel.None
                                                if (ep.data != streamState.activeEpisodeData) {
                                                    autoPlayActiveSession = false
                                                    playerEngine.stopImmediatelyForSwitch()
                                                }
                                                val epDl = downloadByMediaKey["ep::${meta.url}::${ep.data}"]
                                                onEpisodeClick(ep, epDl)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (isEpisodesLoading && (isOfflineFallback || !hasEpisodes)) {
                            item(key = "episodes_loading_skeleton") {
                                if (episodeLayout == EpisodeLayoutMode.Grid) {
                                    EpisodeSkeletonGrid(rows = 2)
                                } else {
                                    EpisodeSkeletonList(count = 4)
                                }
                            }
                        }
                    }

                    if (meta.recommendations.isNotEmpty()) {
                        item(key = "recommendations_carousel") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 24.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "More Like This",
                                        color = AppColors.TextPrimary,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Open Drawer",
                                        color = AppColors.Accent,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(50))
                                            .clickable { isRecommendationsDrawerOpen = true }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                LazyRow(
                                    modifier = Modifier.horizontalScrollEdgeFade(0.04f),
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    itemsIndexed(meta.recommendations, key = { idx, it -> "rec_${idx}_${it.url}" }) { _, rec ->
                                        PosterCard(
                                            item = rec,
                                            modifier = Modifier.width(118.dp),
                                            onClick = { bounds -> onMediaClick(rec, bounds) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val showStickyBar = !isPlayerActive && activePanel == ActiveMetaPanel.None
            val unifiedMorphContent: (@Composable () -> Unit)? = if (showStickyBar && showScrollMorphBar) {
                {
                    MetaScrollMorphRow(
                        seasons = seasons,
                        selectedSeasonIndex = safeSeasonIndex,
                        hasMultipleChunks = episodeChunks.size > 1,
                        rangeLabel = currentChunk?.label.orEmpty(),
                        isSaved = isSaved,
                        hasEpisodes = hasEpisodes,
                        isMovieLike = meta.isMovieLike || !meta.movieDataUrl.isNullOrBlank(),
                        activeStreamLabel = activeStreamLabel,
                        isStreamExpanded = streamState.isExpanded,
                        hasRecommendations = meta.recommendations.isNotEmpty(),
                        isRecommendationsOpen = isRecommendationsDrawerOpen,
                        onSelectSeason = { idx ->
                            selectedSeasonIndex = idx
                            selectedRangeIndex = 0
                        },
                        onOpenRangePicker = { activePanel = ActiveMetaPanel.Range },
                        onExpandStreams = {
                            activePanel = ActiveMetaPanel.None
                            onExpandStreams()
                        },
                        onMoviePlayClick = {
                            activePanel = ActiveMetaPanel.None
                            autoPlayActiveSession = true
                            val movieDl = downloadByMediaKey["movie::${meta.url}"]
                            if (streamState.activeKey != null) {
                                playerEngine.startPlayback()
                            } else {
                                onMovieStreamsClick(movieDl, false)
                            }
                        },
                        onMovieServersClick = {
                            activePanel = ActiveMetaPanel.None
                            val movieDl = downloadByMediaKey["movie::${meta.url}"]
                            onMovieStreamsClick(movieDl, true)
                        },
                        onToggleWatchlist = onToggleWatchlist,
                        onOpenDescription = { activePanel = ActiveMetaPanel.Description },
                        onSeeDownloads = {
                            playerEngine.pause()
                            onOpenDownloads()
                        },
                        onToggleRecommendations = {
                            isRecommendationsDrawerOpen = !isRecommendationsDrawerOpen
                        }
                    )
                }
            } else null

            MetaStickyTopBar(
                title = meta.title,
                isSaved = isSaved,
                revealProgress = if (showStickyBar) stickyRevealProgress else 0f,
                glassState = metaGlassState,
                blurRadiusDp = blurRadius,
                onBack = onBack,
                onToggleWatchlist = onToggleWatchlist,
                modifier = Modifier.align(Alignment.TopCenter),
                morphBarContent = unifiedMorphContent
            )

            // Embedded 16:9 Portrait Player (no clipToBounds on wrapper so seekbar thumb can sit cleanly at bottom edge)
            if (isPlayerActive && !isPlayerFullscreen) {
                if (isUnavailable) {
                    Box(modifier = Modifier.align(Alignment.TopCenter)) {
                        MetaUnavailableBannerOverlay(
                            meta = meta,
                            episode = activeStreamEpisode,
                            fallbackPoster = fallbackItem.posterUrl,
                            bannerHeight = bannerHeight,
                            blurRadiusDp = blurRadius,
                            errorText = streamState.errorMessage,
                            onBack = {
                                showPortraitMenuSheet = false
                                autoPlayActiveSession = false
                                playerEngine.clearPlayerCaches()
                                ProviderController.clearPlayerTempCaches(context)
                                onDismissPlayerOnly()
                            }
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(bannerHeight)
                            .align(Alignment.TopCenter)
                            .background(Color.Black)
                            .testTag("meta_embedded_16_9_player")
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            sharedVideoPlayer()
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = showScrollMorphBar && isPlayerActive,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(150)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = morphTopInsetDp)
            ) {
                MetaScrollMorphStickyBar(
                    seasons = seasons,
                    selectedSeasonIndex = safeSeasonIndex,
                    hasMultipleChunks = episodeChunks.size > 1,
                    rangeLabel = currentChunk?.label.orEmpty(),
                    isSaved = isSaved,
                    hasEpisodes = hasEpisodes,
                    isMovieLike = meta.isMovieLike || !meta.movieDataUrl.isNullOrBlank(),
                    activeStreamLabel = activeStreamLabel,
                    isStreamExpanded = streamState.isExpanded,
                    hasRecommendations = meta.recommendations.isNotEmpty(),
                    isRecommendationsOpen = isRecommendationsDrawerOpen,
                    glassState = metaGlassState,
                    blurRadiusDp = blurRadius,
                    onSelectSeason = { idx ->
                        selectedSeasonIndex = idx
                        selectedRangeIndex = 0
                    },
                    onOpenRangePicker = { activePanel = ActiveMetaPanel.Range },
                    onExpandStreams = {
                        activePanel = ActiveMetaPanel.None
                        onExpandStreams()
                    },
                    onMoviePlayClick = {
                        activePanel = ActiveMetaPanel.None
                        autoPlayActiveSession = true
                        val movieDl = downloadByMediaKey["movie::${meta.url}"]
                        if (streamState.activeKey != null) {
                            playerEngine.startPlayback()
                        } else {
                            onMovieStreamsClick(movieDl, false)
                        }
                    },
                    onMovieServersClick = {
                        activePanel = ActiveMetaPanel.None
                        val movieDl = downloadByMediaKey["movie::${meta.url}"]
                        onMovieStreamsClick(movieDl, true)
                    },
                    onToggleWatchlist = onToggleWatchlist,
                    onOpenDescription = { activePanel = ActiveMetaPanel.Description },
                    onSeeDownloads = {
                        playerEngine.pause()
                        onOpenDownloads()
                    },
                    onToggleRecommendations = {
                        isRecommendationsDrawerOpen = !isRecommendationsDrawerOpen
                    }
                )
            }

            // Pure-white circular scroll-to-top FAB
            AnimatedVisibility(
                visible = showScrollMorphBar,
                enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 },
                exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = 16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .shadow(8.dp, CircleShape)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable {
                            coroutineScope.launch {
                                listState.animateScrollToItem(0)
                            }
                        }
                        .testTag("meta_scroll_to_top_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.ChevronUp,
                        contentDescription = "Scroll to top",
                        tint = Color(0xFF101114),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            HardDockedPanel(
                visible = activePanel == ActiveMetaPanel.Description && !isPlayerFullscreen,
                title = "Description",
                panelHeight = panelHeight,
                showScrim = false,
                onDismiss = { activePanel = ActiveMetaPanel.None }
            ) {
                DescriptionPanelBody(
                    meta = meta,
                    detailRows = detailRows
                )
            }

            if (activePanel == ActiveMetaPanel.Range && !isPlayerFullscreen) {
                FrostedRangeDialog(
                    chunks = episodeChunks,
                    selectedRangeIndex = safeRangeIndex,
                    glassState = metaGlassState,
                    blurRadiusDp = blurRadius,
                    onSelectRange = { chunkIdx ->
                        selectedRangeIndex = chunkIdx
                        activePanel = ActiveMetaPanel.None
                    },
                    onDismiss = { activePanel = ActiveMetaPanel.None }
                )
            }

            HardDockedPanel(
                visible = streamState.isExpanded && !isPlayerFullscreen,
                title = streamState.barLabel.ifBlank { "Servers" },
                panelHeight = panelHeight,
                showScrim = false,
                onDismiss = onMinimizeStreams,
                headerTrailing = {
                    if (streamState.isLoading || streamState.servers.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (streamState.isLoading) {
                                M3InlineSpinner(size = 14.dp, color = AppColors.Primary)
                            }
                            Text(
                                text = if (streamState.isLoading && streamState.servers.isEmpty()) {
                                    "Loading..."
                                } else {
                                    "${streamState.servers.size} ${if (streamState.servers.size == 1) "server" else "servers"}"
                                },
                                color = AppColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            ) {
                StreamServersPanelBody(
                    streamState = streamState,
                    episodeHeaderLabel = streamState.barLabel.takeIf { it != "Movie" && it.isNotBlank() },
                    onSelectServer = onSelectServer,
                    onRetry = onRetryStreams
                )
            }

            HardDockedPanel(
                visible = activePanel == ActiveMetaPanel.DownloadPicker && !isPlayerFullscreen,
                title = "Download Options",
                panelHeight = panelHeight,
                showScrim = true,
                onDismiss = { activePanel = ActiveMetaPanel.None }
            ) {
                val targetMatchesStream = streamState.activeKey != null &&
                    streamState.activeEpisodeData == downloadEpisodeTarget?.data
                DownloadPickerPanelBody(
                    meta = meta,
                    episode = downloadEpisodeTarget,
                    preloadedServers = if (targetMatchesStream) streamState.servers else emptyList(),
                    preloadedSubtitles = if (targetMatchesStream) streamState.subtitles else emptyList(),
                    onStarted = { activePanel = ActiveMetaPanel.None }
                )
            }

            previewEpisode?.let { previewEp ->
                val previewDl = downloadByMediaKey["ep::${meta.url}::${previewEp.data}"]
                EpisodeHoldPreviewDialog(
                    episode = previewEp,
                    fallbackPoster = episodeThumbFallback,
                    headers = meta.posterHeaders,
                    isDownloaded = previewDl?.status == DownloadStatus.COMPLETED,
                    progressFraction = progressByEpData[previewEp.data] ?: 0f,
                    glassState = metaGlassState,
                    blurRadiusDp = blurRadius,
                    mediaType = meta.typeLabel,
                    onPlay = {
                        activePanel = ActiveMetaPanel.None
                        if (previewEp.data != streamState.activeEpisodeData) {
                            autoPlayActiveSession = false
                            playerEngine.stopImmediatelyForSwitch()
                        }
                        onEpisodeClick(previewEp, previewDl)
                    },
                    onDismiss = { previewEpisode = null }
                )
            }

            AnimatedVisibility(
                visible = showPortraitMenuSheet && isPlayerActive && !isPlayerFullscreen && !isInPictureInPicture,
                enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 4 },
                exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 4 },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = bannerHeight)
                    .navigationBarsPadding()
            ) {
                val portraitSheetNavBg = AppColors.NavBarBg
                PlayerPortraitMenuSheet(
                    state = playerUiState,
                    onSelectVideoTrack = { playerEngine.selectVideoTrack(it) },
                    onSelectAudioTrack = { playerEngine.selectAudioTrack(it) },
                    onSelectSubtitleTrack = { playerEngine.selectSubtitleTrack(it) },
                    onSelectSpeed = { playerEngine.setPlaybackSpeed(it) },
                    onCycleResizeMode = { playerEngine.cycleResizeMode() },
                    onDismiss = { showPortraitMenuSheet = false },
                    onShiftSubtitleDelay = { playerEngine.shiftSubtitleDelay(it) },
                    onSetSubtitleDelay = { playerEngine.setSubtitleDelayMs(it) },
                    onImportSubtitle = { uri ->
                        playerEngine.importExternalSubtitle(uri) { ok, msg ->
                            if (ok) AppToastManager.showSuccess("Loaded $msg")
                            else AppToastManager.show(msg)
                        }
                    },
                    onSelectChapter = { chapter -> playerEngine.selectChapter(chapter) },
                    glassContainer = { mod, shape, content ->
                        GlassBackdropBox(
                            glassState = metaGlassState,
                            blurRadiusDp = blurRadius,
                            shape = shape,
                            tintColor = portraitSheetNavBg.copy(alpha = 0.78f),
                            borderColor = null,
                            modifier = mod,
                            content = content
                        )
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Shifted-pane tap-to-close overlay when DeepSeek recommendations drawer is open
            if (isRecommendationsDrawerOpen && !isPlayerFullscreen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.24f * drawerProgress))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { isRecommendationsDrawerOpen = false }
                )
            }

            // Fullscreen Landscape / PiP Player Overlay
            if (isPlayerActive && (isPlayerFullscreen || isInPictureInPicture)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .testTag("meta_fullscreen_player_container")
                ) {
                    sharedVideoPlayer()
                }
            }
        }
    }
}

private tailrec fun Context.findMetaActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findMetaActivity()
    else -> null
}
