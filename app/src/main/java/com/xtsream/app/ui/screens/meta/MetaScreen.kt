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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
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
import com.xtsream.provider.data.MetaUiData
import com.xtsream.provider.data.StreamServerItem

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
    onBack: () -> Unit,
    onMediaClick: (MediaCardItem, Rect?) -> Unit,
    onOpenDownloads: () -> Unit = {}
) {
    val vm: MetaViewModel = viewModel(key = "meta_${item.apiKey}_${item.url}")
    LaunchedEffect(item.apiKey, item.url) { vm.load(item) }

    val state by vm.uiState.collectAsState()
    val streamState by vm.streamState.collectAsState()
    val watchlist by WatchlistStore.watchlist.collectAsState()
    val isSaved = remember(watchlist, item.url) { watchlist.any { it.url == item.url } }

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
                    streamState = streamState,
                    onBack = {
                        vm.dismissPlayer()
                        onBack()
                    },
                    onDismissPlayerOnly = { vm.dismissPlayer() },
                    onToggleWatchlist = {
                        val saveItem = MediaCardItem(
                            title = meta.title,
                            url = meta.url,
                            apiName = meta.apiName,
                            apiKey = meta.apiKey.ifBlank { item.apiKey },
                            posterUrl = meta.posterUrl ?: item.posterUrl,
                            posterHeaders = meta.posterHeaders.ifEmpty { item.posterHeaders },
                            type = meta.typeLabel,
                            shortType = item.shortType,
                            quality = item.quality,
                            score = meta.score ?: item.score,
                            year = meta.year ?: item.year
                        )
                        val added = WatchlistStore.toggleWatchlist(saveItem)
                        AppToastManager.showSuccess(
                            if (added) "Saved to Library" else "Removed from Library"
                        )
                    },
                    onEpisodeClick = { ep -> vm.openStreamsForEpisode(meta, ep) },
                    onMovieServersClick = { vm.openStreamsForMovie(meta) },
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
    streamState: StreamSheetState,
    onBack: () -> Unit,
    onDismissPlayerOnly: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onEpisodeClick: (MetaEpisodeItem) -> Unit,
    onMovieServersClick: () -> Unit,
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
    val blurRadius by BlurSettingsStore.blurRadius.collectAsState()
    val subtitleStyle by SubtitlePrefsStore.subtitleStyle.collectAsState()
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
    var selectedSeasonIndex by remember(meta.url) { mutableIntStateOf(0) }
    var selectedRangeIndex by remember(meta.url, selectedSeasonIndex) { mutableIntStateOf(0) }
    var episodeLayout by remember { mutableStateOf(EpisodeLayoutMode.Detailed) }
    var isPlayerFullscreen by remember(meta.url) { mutableStateOf(false) }
    var showPortraitMenuSheet by remember(meta.url) { mutableStateOf(false) }

    val isPlayerActive = streamState.activeKey != null
    LaunchedEffect(isPlayerActive, isPlayerFullscreen) {
        if (!isPlayerActive) {
            isPlayerFullscreen = false
            showPortraitMenuSheet = false
            playerEngine.clear()
        } else if (isPlayerFullscreen) {
            showPortraitMenuSheet = false
        }
    }

    // 1st Back while Portrait Menu is open -> close menu sheet
    BackHandler(enabled = showPortraitMenuSheet && isPlayerActive && !isPlayerFullscreen) {
        showPortraitMenuSheet = false
    }

    // Device Back while 16:9 Portrait player is open -> close player & restore banner; 2nd Back exits MetaScreen
    BackHandler(enabled = isPlayerActive && !isPlayerFullscreen && !showPortraitMenuSheet) {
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
                selectedServer.name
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
                    externalSubtitles = mergedSubs
                )
            )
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

    val showMinimizedBox = streamState.isMinimized && !streamState.isExpanded

    // All seasons flattened so Landscape Episodes drawer shows Season selector pills when multiple seasons exist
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
                    isPlaying = streamState.activeEpisodeData != null && ep.data == streamState.activeEpisodeData
                )
            }
        }
    }

    val allEpisodesFlat = remember(seasons) { seasons.flatMap { it.episodes } }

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

    val sharedVideoPlayer = remember(playerEngine, playerGlassState) {
        movableContentOf {
            XtreamVideoPlayer(
                engine = playerEngine,
                isFullscreen = currentFullscreenState,
                episodes = currentEpisodesState,
                servers = currentServersState,
                subtitleStyle = currentSubtitleStyle,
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
                        onEpisodeClick(targetEp)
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
                contentPadding = PaddingValues(bottom = if (showMinimizedBox) 96.dp else 36.dp)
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
                        onToggleWatchlist = onToggleWatchlist,
                        onOpenDescription = {
                            if (streamState.isExpanded) onMinimizeStreams()
                            activePanel = ActiveMetaPanel.Description
                        },
                        onSeeDownloads = onOpenDownloads,
                        onMovieServersClick = {
                            activePanel = ActiveMetaPanel.None
                            onMovieServersClick()
                        },
                        onDownloadMovie = {
                            if (streamState.isExpanded) onMinimizeStreams()
                            downloadEpisodeTarget = null
                            activePanel = ActiveMetaPanel.DownloadPicker
                        }
                    )
                }

                if (hasEpisodes) {
                    item(key = "seasons_and_episodes_header") {
                        MetaSeasonsAndEpisodesHeader(
                            seasons = seasons,
                            selectedSeasonIndex = safeSeasonIndex,
                            episodeCount = baseSeasonEpisodes.size,
                            rawChunksCount = rawEpisodeChunks.size,
                            selectedRangeIndex = safeRangeIndex,
                            chunkSize = chunkSize,
                            episodeLayout = episodeLayout,
                            onSelectSeason = { idx ->
                                selectedSeasonIndex = idx
                                selectedRangeIndex = 0
                            },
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

                    when (episodeLayout) {
                        EpisodeLayoutMode.Detailed -> {
                            itemsIndexed(
                                items = visibleEpisodes,
                                key = { idx, it -> "ep_det_${idx}_${it.season}_${it.number}_${it.data}" }
                            ) { _, ep ->
                                DetailedEpisodeRow(
                                    episode = ep,
                                    fallbackPoster = meta.backgroundUrl ?: meta.posterUrl,
                                    headers = meta.posterHeaders,
                                    isActive = streamState.activeEpisodeData != null && ep.data == streamState.activeEpisodeData,
                                    onDownloadClick = {
                                        if (streamState.isExpanded) onMinimizeStreams()
                                        downloadEpisodeTarget = ep
                                        activePanel = ActiveMetaPanel.DownloadPicker
                                    },
                                    onClick = {
                                        activePanel = ActiveMetaPanel.None
                                        onEpisodeClick(ep)
                                    }
                                )
                            }
                        }

                        EpisodeLayoutMode.Grid -> {
                            val gridRows = visibleEpisodes.chunked(5)
                            items(gridRows.size, key = { "ep_grid_$it" }) { rowIdx ->
                                EpisodeNumberGridRow(
                                    rowEpisodes = gridRows[rowIdx],
                                    activeEpisodeData = streamState.activeEpisodeData,
                                    onEpisodeClick = { ep ->
                                        activePanel = ActiveMetaPanel.None
                                        onEpisodeClick(ep)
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

        // Permanently composed Sticky Glass Top Bar (never unmounts, so blur never resets to 0!)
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

        // Pinned Top 16:9 Embedded Video Player (stays locked to top above the Servers sheet)
        if (isPlayerActive && !isPlayerFullscreen) {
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

        AnimatedVisibility(
            visible = showMinimizedBox && !isPlayerFullscreen,
            enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(200)) + fadeIn(tween(160)),
            exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(180)) + fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 16.dp, bottom = 16.dp)
        ) {
            MinimizedStreamFloatingBox(
                streamState = streamState,
                onExpand = {
                    activePanel = ActiveMetaPanel.None
                    onExpandStreams()
                }
            )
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

        HardDockedPanel(
            visible = activePanel == ActiveMetaPanel.Range && !isPlayerFullscreen,
            title = "Episode Range",
            panelHeight = panelHeight,
            showScrim = true,
            onDismiss = { activePanel = ActiveMetaPanel.None }
        ) {
            RangeGridPanelBody(
                totalEpisodes = baseSeasonEpisodes.size,
                chunkCount = rawEpisodeChunks.size,
                chunkSize = chunkSize,
                selectedRangeIndex = safeRangeIndex,
                onSelectRange = { chunkIdx ->
                    selectedRangeIndex = chunkIdx
                    activePanel = ActiveMetaPanel.None
                }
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

        // Portrait Menu Bottom Sheet rendered BELOW the 16:9 player box (outside the small video frame)
        if (showPortraitMenuSheet && isPlayerActive && !isPlayerFullscreen) {
            val portraitSheetNavBg = AppColors.NavBarBg
            PlayerPortraitMenuSheet(
                state = playerUiState,
                onSelectVideoTrack = { playerEngine.selectVideoTrack(it) },
                onSelectAudioTrack = { playerEngine.selectAudioTrack(it) },
                onSelectSubtitleTrack = { playerEngine.selectSubtitleTrack(it) },
                onSelectSpeed = { playerEngine.setPlaybackSpeed(it) },
                onCycleResizeMode = { playerEngine.cycleResizeMode() },
                onDismiss = { showPortraitMenuSheet = false },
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
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = bannerHeight)
                    .navigationBarsPadding()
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
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = barAlpha
                translationY = if (barAlpha <= 0.01f) -180f else 0f
            }
            .testTag("meta_sticky_glass_top_bar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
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
            HorizontalDivider(
                thickness = 0.6.dp,
                color = AppColors.Divider
            )
        }
    }
}
