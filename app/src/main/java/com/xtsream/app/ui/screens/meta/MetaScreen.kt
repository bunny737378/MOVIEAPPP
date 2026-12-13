package com.xtsream.app.ui.screens.meta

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xtsream.app.data.BlurSettingsStore
import com.xtsream.app.data.WatchlistStore
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.components.AppToastManager
import com.xtsream.app.ui.components.ErrorStateView
import com.xtsream.app.ui.components.GlassBackdropBox
import com.xtsream.app.ui.components.GlassBlurState
import com.xtsream.app.ui.components.M3LoadingView
import com.xtsream.app.ui.components.PosterCard
import com.xtsream.app.ui.components.glassBlurSource
import com.xtsream.app.ui.components.rememberGlassBlurState
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.app.viewmodel.MetaViewModel
import com.xtsream.app.viewmodel.StreamSheetState
import com.xtsream.provider.data.MediaCardItem
import com.xtsream.provider.data.MetaEpisodeItem
import com.xtsream.provider.data.MetaUiData

internal enum class EpisodeLayoutMode { Detailed, Grid }

internal enum class ActiveMetaPanel {
    None,
    Description,
    Range
}

@Composable
fun MetaScreen(
    item: MediaCardItem,
    onBack: () -> Unit,
    onMediaClick: (MediaCardItem, Rect?) -> Unit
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
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = AppColors.Primary)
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
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = AppColors.Primary)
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
                    onBack = onBack,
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
                    onMinimizeStreams = { vm.minimizeStreams() },
                    onExpandStreams = { vm.expandStreams() },
                    onRetryStreams = { vm.retryStreams() },
                    onMediaClick = onMediaClick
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
    onToggleWatchlist: () -> Unit,
    onEpisodeClick: (MetaEpisodeItem) -> Unit,
    onMovieServersClick: () -> Unit,
    onMinimizeStreams: () -> Unit,
    onExpandStreams: () -> Unit,
    onRetryStreams: () -> Unit,
    onMediaClick: (MediaCardItem, Rect?) -> Unit
) {
    val density = LocalDensity.current
    val blurRadius by BlurSettingsStore.blurRadius.collectAsState()
    val metaGlassState = rememberGlassBlurState()
    val listState = rememberLazyListState()

    var activePanel by remember(meta.url) { mutableStateOf(ActiveMetaPanel.None) }
    var selectedSeasonIndex by remember(meta.url) { mutableIntStateOf(0) }
    var selectedRangeIndex by remember(meta.url, selectedSeasonIndex) { mutableIntStateOf(0) }
    var episodeLayout by remember { mutableStateOf(EpisodeLayoutMode.Detailed) }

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

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val bannerHeight: Dp = statusBarTop + (maxWidth * 9f / 16f)
        val panelHeight: Dp = (maxHeight - bannerHeight).coerceAtLeast(240.dp)
        val stickyThresholdPx = with(density) { (bannerHeight - statusBarTop - 48.dp).coerceAtLeast(24.dp).toPx() }

        val showStickyHeader by remember(stickyThresholdPx) {
            derivedStateOf {
                listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > stickyThresholdPx
            }
        }

        // Main scrollable Meta feed wrapped in glassBlurSource so MetaStickyTopBar blurs behind it
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .glassBlurSource(metaGlassState)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = if (showMinimizedBox) 96.dp else 36.dp)
        ) {
            // 1. Top Backdrop Banner (status bar + 16:9 YouTube-sized ratio, NO overlaid title)
            item(key = "hero_backdrop") {
                MetaTopBanner(
                    meta = meta,
                    fallbackPoster = fallbackItem.posterUrl,
                    bannerHeight = bannerHeight,
                    isSaved = isSaved,
                    onBack = onBack,
                    onToggleWatchlist = onToggleWatchlist
                )
            }

            // 2. Title + Provider Pill + Normal Meta Info + Half-Circle Action Buttons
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
                    onSeeDownloads = { /* Intentional no-op per design */ },
                    onMovieServersClick = {
                        activePanel = ActiveMetaPanel.None
                        onMovieServersClick()
                    }
                )
            }

            // 3. Seasons Pill Row + Episodes Header + Episodes List/Grid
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
                                onEpisodeClick = { ep ->
                                    activePanel = ActiveMetaPanel.None
                                    onEpisodeClick(ep)
                                }
                            )
                        }
                    }
                }
            }

            // 4. Recommendations ("More Like This")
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

        // Sticky Frosted-Glass Top Bar when banner scrolls past top (| Title + Back & Bookmark)
        AnimatedVisibility(
            visible = showStickyHeader && activePanel == ActiveMetaPanel.None && !streamState.isExpanded,
            enter = slideInVertically(initialOffsetY = { -it }, animationSpec = tween(190)) + fadeIn(tween(160)),
            exit = slideOutVertically(targetOffsetY = { -it }, animationSpec = tween(160)) + fadeOut(tween(140)),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            MetaStickyTopBar(
                title = meta.title,
                isSaved = isSaved,
                glassState = metaGlassState,
                blurRadiusDp = blurRadius,
                onBack = onBack,
                onToggleWatchlist = onToggleWatchlist
            )
        }

        // Compact Minimized Floating Server Box at Bottom-Right matching episode thumbnail width
        AnimatedVisibility(
            visible = showMinimizedBox,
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

        // Docked Panels sized to rise cleanly up to bottom of the status bar + 16:9 banner
        HardDockedPanel(
            visible = activePanel == ActiveMetaPanel.Description,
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
            visible = activePanel == ActiveMetaPanel.Range,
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
            visible = streamState.isExpanded,
            title = streamState.barLabel.ifBlank { "Servers" },
            panelHeight = panelHeight,
            showScrim = false,
            onDismiss = onMinimizeStreams
        ) {
            StreamServersPanelBody(
                streamState = streamState,
                onRetry = onRetryStreams
            )
        }
    }
}

@Composable
private fun MetaStickyTopBar(
    title: String,
    isSaved: Boolean,
    glassState: GlassBlurState,
    blurRadiusDp: Float,
    onBack: () -> Unit,
    onToggleWatchlist: () -> Unit
) {
    GlassBackdropBox(
        glassState = glassState,
        blurRadiusDp = blurRadiusDp,
        tintColor = AppColors.NavBarBg.copy(alpha = 0.62f),
        topSpecularColor = Color.White.copy(alpha = 0.14f),
        modifier = Modifier
            .fillMaxWidth()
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
                    onClick = onBack,
                    modifier = Modifier.testTag("meta_sticky_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = AppColors.Primary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Netflix-style vertical accent bar beside title
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(50))
                        .background(AppColors.Primary)
                )

                Spacer(modifier = Modifier.width(8.dp))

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
                    onClick = onToggleWatchlist,
                    modifier = Modifier.testTag("meta_sticky_save_button")
                ) {
                    Icon(
                        imageVector = if (isSaved) AppIcons.Bookmark else AppIcons.BookmarkBorder,
                        contentDescription = "Save to Library",
                        tint = AppColors.Primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            HorizontalDivider(
                thickness = 0.6.dp,
                color = Color.White.copy(alpha = 0.14f)
            )
        }
    }
}
