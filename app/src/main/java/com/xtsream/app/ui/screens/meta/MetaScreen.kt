package com.xtsream.app.ui.screens.meta

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtsream.app.data.BlurSettingsStore
import com.xtsream.app.data.SubtitlePrefsStore
import com.xtsream.app.data.WatchlistStore
import com.xtsream.app.download.DownloadItem
import com.xtsream.app.download.DownloadStatus
import com.xtsream.app.download.DownloadStore
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.components.AppToastManager
import com.xtsream.app.ui.components.ErrorStateView
import com.xtsream.app.ui.components.GlassBackdropBox
import com.xtsream.app.ui.components.GlassBlurState
import com.xtsream.app.ui.components.M3InlineSpinner
import com.xtsream.app.ui.components.M3LoadingView
import com.xtsream.app.ui.components.PosterCard
import com.xtsream.app.ui.components.glassBlurSource
import com.xtsream.app.ui.components.rememberGlassBlurState
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.app.viewmodel.MetaViewModel
import com.xtsream.app.viewmodel.StreamSheetState
import com.xtsream.player.engine.XtreamPlayerEngine
import com.xtsream.player.model.PlaybackSource
import com.xtsream.player.model.PlayerEpisodeEntry
import com.xtsream.player.model.PlayerServerEntry
import com.xtsream.player.model.PlayerSubtitleSource
import com.xtsream.player.ui.PlayerPortraitMenuSheet
import com.xtsream.player.ui.XtreamVideoPlayer
import com.xtsream.provider.controller.ProviderController
import com.xtsream.provider.data.MediaCardItem
import com.xtsream.provider.data.MetaEpisodeItem
import com.xtsream.provider.data.MetaSeasonGroup
import com.xtsream.provider.data.MetaUiData
import com.xtsream.provider.data.StreamServerItem
import kotlinx.coroutines.launch

internal enum class EpisodeLayoutMode { Detailed, Grid }

internal enum class ActiveMetaPanel {
    None,
    Description,
    Range,
    DownloadPicker
}

@Composable
fun MetaScreen(
    item: MediaCardItem,
    isTopOverlay: Boolean = true,
    onBack: () -> Unit,
    onMediaClick: (MediaCardItem, Rect?) -> Unit,
    onOpenDownloads: () -> Unit = {}
) {
    val vm: MetaViewModel = viewModel(key = "meta_${item.apiKey}_${item.url}")
    LaunchedEffect(item.apiKey, item.url) { vm.load(item) }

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
            state.isLoading -> {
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

            state.errorMessage != null || state.data == null -> {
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
                        onRetry = { vm.load(item, force = true) }
                    )
                }
            }

            else -> {
                val meta = state.data!!
                MetaLoadedContent(
                    meta = meta,
                    fallbackItem = item,
                    isSaved = isSaved,
                    isTopOverlay = isTopOverlay,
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
                    onMovieServersClick = { offlineDl -> vm.openStreamsForMovie(meta, offlineDownload = offlineDl) },
                    onSelectServer = { srv -> vm.selectServer(srv) },
                    onSelectServerId = { srvId -> vm.selectServerById(srvId) },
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
    isSaved: Boolean,
    isTopOverlay: Boolean,
    streamState: StreamSheetState,
    onBack: () -> Unit,
    onDismissPlayerOnly: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onEpisodeClick: (MetaEpisodeItem, DownloadItem?) -> Unit,
    onMovieServersClick: (DownloadItem?) -> Unit,
    onSelectServer: (StreamServerItem) -> Unit,
    onSelectServerId: (String) -> Unit,
    onMinimizeStreams: () -> Unit,
    onExpandStreams: () -> Unit,
    onRetryStreams: () -> Unit,
    onMediaClick: (MediaCardItem, Rect?) -> Unit,
    onOpenDownloads: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val blurRadius by BlurSettingsStore.blurRadius.collectAsState()
    val subtitleStyle by SubtitlePrefsStore.subtitleStyle.collectAsState()
    val downloads by DownloadStore.downloads.collectAsState()
    val metaGlassState = rememberGlassBlurState()
    val playerGlassState = rememberGlassBlurState()

    val playerEngine = remember {
        XtreamPlayerEngine(context, ProviderController.playbackOkHttpClient())
    }

    DisposableEffect(playerEngine) {
        onDispose {
            playerEngine.clearPlayerCaches()
            playerEngine.release()
            ProviderController.clearPlayerTempCaches(context)
        }
    }

    DisposableEffect(lifecycleOwner, playerEngine) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                playerEngine.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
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

    LaunchedEffect(isPlayerActive, isPlayerFullscreen) {
        if (!isPlayerActive) {
            isPlayerFullscreen = false
            showPortraitMenuSheet = false
            playerEngine.clear()
        } else if (isPlayerFullscreen) {
            showPortraitMenuSheet = false
        }
    }

    LaunchedEffect(isUnavailable) {
        if (isUnavailable) {
            showPortraitMenuSheet = false
            playerEngine.stopImmediatelyForSwitch()
        }
    }

    // Close preview dialog first on Back if open
    BackHandler(enabled = isTopOverlay && previewEpisode != null) {
        previewEpisode = null
    }

    // Close frosted Range dialog on Back if open
    BackHandler(enabled = isTopOverlay && activePanel == ActiveMetaPanel.Range && previewEpisode == null) {
        activePanel = ActiveMetaPanel.None
    }

    // 1st Back while Portrait Menu is open -> close menu sheet
    BackHandler(enabled = isTopOverlay && showPortraitMenuSheet && isPlayerActive && !isPlayerFullscreen && previewEpisode == null) {
        showPortraitMenuSheet = false
    }

    // Device Back while 16:9 Portrait player / unavailable overlay is open -> close player & restore banner
    BackHandler(
        enabled = isTopOverlay &&
            isPlayerActive &&
            !isPlayerFullscreen &&
            !showPortraitMenuSheet &&
            previewEpisode == null &&
            activePanel == ActiveMetaPanel.None &&
            !streamState.isExpanded
    ) {
        showPortraitMenuSheet = false
        playerEngine.clearPlayerCaches()
        ProviderController.clearPlayerTempCaches(context)
        onDismissPlayerOnly()
    }

    val playerUiState by playerEngine.uiState.collectAsState()

    // Sync selected stream server to pre-buffer without auto-play
    val selectedServer = streamState.selectedServer
    LaunchedEffect(streamState.activeKey, selectedServer?.id) {
        if (streamState.activeKey == null) {
            playerEngine.clear()
        } else if (selectedServer != null) {
            if (selectedServer.id.startsWith("offline::") && streamState.offlineSource != null) {
                playerEngine.loadAndPrebuffer(streamState.offlineSource)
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
                        mediaType = meta.typeLabel
                    )
                )
            }
        }
    }

    // Live propagate subtitles discovered slightly after the first server started pre-buffering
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

    val seasons = remember(meta.seasons) { meta.seasons }
    val safeSeasonIndex = selectedSeasonIndex.coerceIn(0, (seasons.size - 1).coerceAtLeast(0))
    val currentSeason = seasons.getOrNull(safeSeasonIndex)
    val baseSeasonEpisodes = remember(currentSeason) { currentSeason?.episodes.orEmpty() }
    val hasEpisodes = seasons.any { it.episodes.isNotEmpty() }

    val chunkSize = 50
    val rawEpisodeChunks = remember(baseSeasonEpisodes) {
        if (baseSeasonEpisodes.size > chunkSize) baseSeasonEpisodes.chunked(chunkSize)
        else listOf(baseSeasonEpisodes)
    }
    val safeRangeIndex = selectedRangeIndex.coerceIn(0, (rawEpisodeChunks.size - 1).coerceAtLeast(0))
    val visibleEpisodes = rawEpisodeChunks.getOrNull(safeRangeIndex).orEmpty()

    val allEpisodesFlat = remember(seasons) { seasons.flatMap { it.episodes } }
    val activeStreamEpisode = remember(allEpisodesFlat, streamState.activeEpisodeData) {
        val data = streamState.activeEpisodeData ?: return@remember null
        allEpisodesFlat.firstOrNull { it.data == data }
    }

    val activeStreamLabel = remember(streamState.activeKey, streamState.barLabel, streamState.servers.size, streamState.isLoading) {
        if (streamState.activeKey == null) null
        else {
            val base = streamState.barLabel.ifBlank { "Stream" }
            if (streamState.isLoading && streamState.servers.isEmpty()) base
            else "$base (${streamState.servers.size})"
        }
    }

    // All seasons flattened so Landscape Episodes drawer shows Season selector pills + full badges
    val allPlayerEpisodes = remember(seasons, streamState.activeEpisodeData, meta.backgroundUrl, meta.posterUrl) {
        val fallbackThumb = meta.backgroundUrl ?: meta.posterUrl
        seasons.flatMap { season ->
            season.episodes.mapIndexed { idx, ep ->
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
                    // Player top-left `<` back arrow in Portrait exits MetaScreen cleanly
                    showPortraitMenuSheet = false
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
                        playerEngine.stopImmediatelyForSwitch()
                        val epDl = currentDownloadsMap["ep::${meta.url}::${targetEp.data}"]
                        onEpisodeClick(targetEp, epDl)
                    }
                },
                onSelectServer = onSelectServerId
            )
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val bannerHeight: Dp = statusBarTop + (maxWidth * 9f / 16f)
        val panelHeight: Dp = (maxHeight - bannerHeight).coerceAtLeast(240.dp)
        val stickyFadeSpanPx = with(density) { (bannerHeight - statusBarTop - 52.dp).coerceAtLeast(56.dp).toPx() }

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
                    info == null || (info.offset + info.size) <= morphAnchorPx
                } else {
                    false
                }
            }
        }
        val showScrollMorphBar = isMorphBarEligible &&
            !isPlayerFullscreen &&
            activePanel == ActiveMetaPanel.None &&
            !streamState.isExpanded &&
            !showPortraitMenuSheet

        val episodeThumbFallback = meta.backgroundUrl ?: meta.posterUrl

        // Background + LazyColumn wrapped inside glassBlurSource so RenderEffect always has solid backing pixels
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
                        onMovieServersClick = {
                            activePanel = ActiveMetaPanel.None
                            val movieDl = downloadByMediaKey["movie::${meta.url}"]
                            onMovieServersClick(movieDl)
                        },
                        onDownloadMovie = {
                            if (streamState.isExpanded) onMinimizeStreams()
                            downloadEpisodeTarget = null
                            activePanel = ActiveMetaPanel.DownloadPicker
                        }
                    )
                }

                if (hasEpisodes) {
                    item(key = "episodes_header") {
                        MetaEpisodesHeader(
                            episodeCount = baseSeasonEpisodes.size,
                            rawChunksCount = rawEpisodeChunks.size,
                            selectedRangeIndex = safeRangeIndex,
                            chunkSize = chunkSize,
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
                                    downloadItem = epDownload,
                                    onDownloadClick = {
                                        if (streamState.isExpanded) onMinimizeStreams()
                                        downloadEpisodeTarget = ep
                                        activePanel = ActiveMetaPanel.DownloadPicker
                                    },
                                    onLongHoldPreview = { target -> previewEpisode = target },
                                    onClick = {
                                        activePanel = ActiveMetaPanel.None
                                        playerEngine.stopImmediatelyForSwitch()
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
                                    activeEpisodeData = streamState.activeEpisodeData,
                                    onDownloadClick = { ep ->
                                        if (streamState.isExpanded) onMinimizeStreams()
                                        downloadEpisodeTarget = ep
                                        activePanel = ActiveMetaPanel.DownloadPicker
                                    },
                                    onLongHoldPreview = { target -> previewEpisode = target },
                                    onEpisodeClick = { ep ->
                                        activePanel = ActiveMetaPanel.None
                                        playerEngine.stopImmediatelyForSwitch()
                                        val epDl = downloadByMediaKey["ep::${meta.url}::${ep.data}"]
                                        onEpisodeClick(ep, epDl)
                                    }
                                )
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
                            Text(
                                text = "More Like This",
                                color = AppColors.TextPrimary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            LazyRow(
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

        // Permanently composed Sticky Glass Top Bar when banner is in use
        val showStickyBar = !isPlayerActive && activePanel == ActiveMetaPanel.None
        MetaStickyTopBar(
            title = meta.title,
            isSaved = isSaved,
            revealProgress = if (showStickyBar) stickyRevealProgress else 0f,
            glassState = metaGlassState,
            blurRadiusDp = blurRadius,
            onBack = onBack,
            onToggleWatchlist = onToggleWatchlist,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        // Pinned Top 16:9 Embedded Video Player OR Frosted Unavailable Banner Overlay
        if (isPlayerActive && !isPlayerFullscreen) {
            if (isUnavailable) {
                Box(modifier = Modifier.align(Alignment.TopCenter)) {
                    MetaUnavailableBannerOverlay(
                        meta = meta,
                        episode = activeStreamEpisode,
                        fallbackPoster = fallbackItem.posterUrl,
                        bannerHeight = bannerHeight,
                        blurRadiusDp = blurRadius,
                        onBack = {
                            showPortraitMenuSheet = false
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

        // Frosted Scroll-Morph Sticky Bar below Top Bar / Video Player once Episodes header scrolls out
        AnimatedVisibility(
            visible = showScrollMorphBar,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = morphTopInsetDp)
        ) {
            MetaScrollMorphStickyBar(
                seasons = seasons,
                selectedSeasonIndex = safeSeasonIndex,
                hasMultipleChunks = rawEpisodeChunks.size > 1,
                rangeLabel = formatRangeLabel(
                    start = safeRangeIndex * chunkSize + 1,
                    end = minOf((safeRangeIndex + 1) * chunkSize, baseSeasonEpisodes.size)
                ),
                isSaved = isSaved,
                hasEpisodes = hasEpisodes,
                isMovieLike = meta.isMovieLike || !meta.movieDataUrl.isNullOrBlank(),
                mediaType = meta.typeLabel,
                activeStreamLabel = activeStreamLabel,
                isStreamExpanded = streamState.isExpanded,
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
                onMovieServersClick = {
                    activePanel = ActiveMetaPanel.None
                    val movieDl = downloadByMediaKey["movie::${meta.url}"]
                    onMovieServersClick(movieDl)
                },
                onToggleWatchlist = onToggleWatchlist,
                onOpenDescription = { activePanel = ActiveMetaPanel.Description },
                onSeeDownloads = {
                    playerEngine.pause()
                    onOpenDownloads()
                }
            )
        }

        // Bottom-right Circular Frosted Scroll-to-Top Button
        AnimatedVisibility(
            visible = showScrollMorphBar,
            enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 2 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 16.dp)
        ) {
            GlassBackdropBox(
                glassState = metaGlassState,
                blurRadiusDp = blurRadius,
                shape = CircleShape,
                tintColor = AppColors.NavBarBg.copy(alpha = 0.72f),
                borderColor = null,
                modifier = Modifier
                    .size(46.dp)
                    .clickable {
                        coroutineScope.launch {
                            listState.animateScrollToItem(0)
                        }
                    }
                    .testTag("meta_scroll_to_top_button")
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.ChevronUp,
                        contentDescription = "Scroll to top",
                        tint = AppColors.Primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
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
                totalEpisodes = baseSeasonEpisodes.size,
                chunkCount = rawEpisodeChunks.size,
                chunkSize = chunkSize,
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
                glassState = metaGlassState,
                blurRadiusDp = blurRadius,
                mediaType = meta.typeLabel,
                onPlay = {
                    activePanel = ActiveMetaPanel.None
                    playerEngine.stopImmediatelyForSwitch()
                    onEpisodeClick(previewEp, previewDl)
                },
                onDismiss = { previewEpisode = null }
            )
        }

        // Portrait Menu Bottom Sheet rendered BELOW the 16:9 player box
        AnimatedVisibility(
            visible = showPortraitMenuSheet && isPlayerActive && !isPlayerFullscreen,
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

        // Fullscreen Landscape Player Overlay
        if (isPlayerActive && isPlayerFullscreen) {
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

@Composable
private fun MetaScrollMorphStickyBar(
    seasons: List<MetaSeasonGroup>,
    selectedSeasonIndex: Int,
    hasMultipleChunks: Boolean,
    rangeLabel: String,
    isSaved: Boolean,
    hasEpisodes: Boolean,
    isMovieLike: Boolean,
    mediaType: String? = null,
    activeStreamLabel: String?,
    isStreamExpanded: Boolean,
    glassState: GlassBlurState,
    blurRadiusDp: Float,
    onSelectSeason: (Int) -> Unit,
    onOpenRangePicker: () -> Unit,
    onExpandStreams: () -> Unit,
    onMovieServersClick: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onOpenDescription: () -> Unit,
    onSeeDownloads: () -> Unit
) {
    val hasMultiSeason = seasons.size > 1
    val hasPinnedRight = if (hasMultiSeason) {
        hasMultipleChunks || activeStreamLabel != null
    } else {
        hasMultipleChunks
    }

    GlassBackdropBox(
        glassState = glassState,
        blurRadiusDp = blurRadiusDp,
        tintColor = AppColors.NavBarBg.copy(alpha = 0.68f),
        borderColor = null,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("meta_scroll_morph_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val scrollMod = Modifier
                .weight(1f)
                .then(
                    if (hasPinnedRight) {
                        Modifier
                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                            .drawWithContent {
                                drawContent()
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        colorStops = arrayOf(
                                            0.0f to Color.Black,
                                            0.90f to Color.Black,
                                            1.0f to Color.Transparent
                                        ),
                                        startX = 0f,
                                        endX = size.width
                                    ),
                                    blendMode = BlendMode.DstIn
                                )
                            }
                    } else Modifier
                )
                .horizontalScroll(rememberScrollState())
                .padding(start = 16.dp, end = if (hasPinnedRight) 18.dp else 16.dp)

            Row(
                modifier = scrollMod,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasMultiSeason) {
                    seasons.forEachIndexed { idx, season ->
                        val selected = idx == selectedSeasonIndex
                        Box(
                            modifier = Modifier
                                .heightIn(min = 32.dp)
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) AppColors.Primary else AppColors.SurfaceCard)
                                .clickable { onSelectSeason(idx) }
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                                .testTag("meta_morph_season_$idx"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = season.displayName,
                                color = if (selected) AppColors.OnPrimary else AppColors.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                } else {
                    if (!hasEpisodes && isMovieLike) {
                        MetaCurvedActionButton(
                            icon = AppIcons.mediaTypeIcon(mediaType),
                            label = "Servers",
                            filled = true,
                            tag = "meta_morph_servers_button",
                            onClick = onMovieServersClick
                        )
                    }
                    if (activeStreamLabel != null) {
                        MetaCurvedActionButton(
                            icon = AppIcons.Play,
                            label = activeStreamLabel,
                            filled = isStreamExpanded,
                            tag = "meta_morph_active_stream_button",
                            onClick = onExpandStreams
                        )
                    }
                    MetaCurvedActionButton(
                        icon = if (isSaved) AppIcons.Bookmark else AppIcons.BookmarkBorder,
                        label = if (isSaved) "Saved" else "Save",
                        filled = isSaved,
                        tag = "meta_morph_save_button",
                        onClick = onToggleWatchlist
                    )
                    MetaCurvedActionButton(
                        icon = AppIcons.Description,
                        label = "Description",
                        filled = false,
                        tag = "meta_morph_description_button",
                        onClick = onOpenDescription
                    )
                    MetaCurvedActionButton(
                        icon = AppIcons.SeeDownloads,
                        label = "See Downloads",
                        filled = false,
                        tag = "meta_morph_see_downloads_button",
                        onClick = onSeeDownloads
                    )
                }
            }

            if (hasPinnedRight) {
                Row(
                    modifier = Modifier.padding(start = 6.dp, end = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hasMultipleChunks) {
                        MetaRangeChipButton(
                            label = rangeLabel,
                            onClick = onOpenRangePicker
                        )
                    }
                    if (hasMultiSeason && activeStreamLabel != null) {
                        MetaCurvedActionButton(
                            icon = AppIcons.Play,
                            label = activeStreamLabel,
                            filled = isStreamExpanded,
                            tag = "meta_morph_pinned_stream_button",
                            onClick = onExpandStreams
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaStickyTopBar(
    title: String,
    isSaved: Boolean,
    revealProgress: Float,
    glassState: GlassBlurState,
    blurRadiusDp: Float,
    onBack: () -> Unit,
    onToggleWatchlist: () -> Unit,
    modifier: Modifier = Modifier
) {
    val barAlpha = ((revealProgress - 0.04f) / 0.56f).coerceIn(0f, 1f)
    val isInteractive = barAlpha > 0.25f

    GlassBackdropBox(
        glassState = glassState,
        blurRadiusDp = blurRadiusDp,
        tintColor = AppColors.NavBarBg.copy(alpha = 0.62f),
        borderColor = null,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = barAlpha
                translationY = if (barAlpha <= 0.01f) -180f else 0f
            }
            .testTag("meta_sticky_glass_top_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(52.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { if (isInteractive) onBack() },
                enabled = isInteractive,
                modifier = Modifier.testTag("meta_sticky_back_button")
            ) {
                Icon(
                    imageVector = AppIcons.ChevronBack,
                    contentDescription = "Back",
                    tint = AppColors.TextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            Text(
                text = title,
                color = AppColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            IconButton(
                onClick = { if (isInteractive) onToggleWatchlist() },
                enabled = isInteractive,
                modifier = Modifier.testTag("meta_sticky_save_button")
            ) {
                Icon(
                    imageVector = if (isSaved) AppIcons.Bookmark else AppIcons.BookmarkBorder,
                    contentDescription = "Save to Library",
                    tint = AppColors.TextPrimary,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
    }
}
