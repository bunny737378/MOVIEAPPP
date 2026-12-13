package com.xtsream.app.ui.screens.meta

import android.graphics.Bitmap
import android.os.Build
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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import com.xtsream.app.data.WatchlistStore
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.components.AppToastManager
import com.xtsream.app.ui.components.ErrorStateView
import com.xtsream.app.ui.components.M3InlineSpinner
import com.xtsream.app.ui.components.M3LoadingView
import com.xtsream.app.ui.components.PosterCard
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.app.viewmodel.MetaViewModel
import com.xtsream.app.viewmodel.StreamSheetState
import com.xtsream.provider.data.MediaCardItem
import com.xtsream.provider.data.MetaEpisodeItem
import com.xtsream.provider.data.MetaUiData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    val context = LocalContext.current
    val density = LocalDensity.current
    val listState = rememberLazyListState()

    var activePanel by remember(meta.url) { mutableStateOf(ActiveMetaPanel.None) }
    var selectedSeasonIndex by remember(meta.url) { mutableIntStateOf(0) }
    var selectedRangeIndex by remember(meta.url, selectedSeasonIndex) { mutableIntStateOf(0) }
    var episodeLayout by remember { mutableStateOf(EpisodeLayoutMode.Detailed) }

    val heroImg = meta.backgroundUrl ?: meta.posterUrl ?: fallbackItem.posterUrl
    var paletteBgColor by remember(meta.url) { mutableStateOf(AppColors.Surface) }
    var paletteAccentColor by remember(meta.url) { mutableStateOf(AppColors.Primary) }

    LaunchedEffect(heroImg) {
        if (heroImg.isNullOrBlank()) return@LaunchedEffect
        val extracted = withContext(Dispatchers.IO) {
            runCatching {
                val reqBuilder = ImageRequest.Builder(context)
                    .data(heroImg)
                    .size(192, 108)
                    .allowHardware(false)
                if (meta.posterHeaders.isNotEmpty()) {
                    val nh = NetworkHeaders.Builder().apply {
                        meta.posterHeaders.forEach { (k, v) ->
                            if (k.isNotBlank() && v.isNotBlank()) set(k, v)
                        }
                    }.build()
                    reqBuilder.httpHeaders(nh)
                }
                val res = SingletonImageLoader.get(context).execute(reqBuilder.build())
                val rawBmp = res.image?.toBitmap() ?: return@runCatching null
                val softBmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && rawBmp.config == Bitmap.Config.HARDWARE) {
                    rawBmp.copy(Bitmap.Config.ARGB_8888, false) ?: rawBmp
                } else rawBmp
                withContext(Dispatchers.Default) {
                    val palette = Palette.from(softBmp).maximumColorCount(12).generate()
                    val picked = palette.darkVibrantSwatch
                        ?: palette.darkMutedSwatch
                        ?: palette.dominantSwatch
                        ?: palette.mutedSwatch
                    val base = picked?.let { Color(it.rgb) } ?: AppColors.Surface
                    val darkBg = lerp(AppColors.Background, base, 0.56f)
                    val accent = (palette.vibrantSwatch ?: palette.lightVibrantSwatch)?.let { Color(it.rgb) }
                        ?: AppColors.Primary
                    darkBg to accent
                }
            }.getOrNull()
        }
        if (extracted != null) {
            paletteBgColor = extracted.first
            paletteAccentColor = extracted.second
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
        val stickyFadeSpanPx = with(density) { (bannerHeight - statusBarTop - 52.dp).coerceAtLeast(56.dp).toPx() }

        val stickyRevealProgress by remember(stickyFadeSpanPx) {
            derivedStateOf {
                if (listState.firstVisibleItemIndex > 0) 1f
                else (listState.firstVisibleItemScrollOffset / stickyFadeSpanPx).coerceIn(0f, 1f)
            }
        }

        // Scrollable Meta feed (NO glassBlurSource in Meta)
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = if (showMinimizedBox) 96.dp else 36.dp)
        ) {
            item(key = "hero_backdrop") {
                MetaTopBanner(
                    meta = meta,
                    fallbackPoster = fallbackItem.posterUrl,
                    bannerHeight = bannerHeight,
                    onBack = onBack
                )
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
                    onSeeDownloads = { /* Intentional no-op per design */ },
                    onMovieServersClick = {
                        activePanel = ActiveMetaPanel.None
                        onMovieServersClick()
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

        // Dynamic Palette Sticky Top Bar: fades in immediately as user starts scrolling down the banner
        if (stickyRevealProgress > 0.04f && activePanel == ActiveMetaPanel.None && !streamState.isExpanded) {
            MetaStickyTopBar(
                title = meta.title,
                isSaved = isSaved,
                revealProgress = stickyRevealProgress,
                barBgColor = paletteBgColor,
                accentColor = paletteAccentColor,
                onBack = onBack,
                onToggleWatchlist = onToggleWatchlist,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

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
                onRetry = onRetryStreams
            )
        }
    }
}

@Composable
private fun MetaStickyTopBar(
    title: String,
    isSaved: Boolean,
    revealProgress: Float,
    barBgColor: Color,
    accentColor: Color,
    onBack: () -> Unit,
    onToggleWatchlist: () -> Unit,
    modifier: Modifier = Modifier
) {
    val barBrush = remember(barBgColor) {
        Brush.verticalGradient(
            colors = listOf(
                barBgColor.copy(alpha = 0.98f),
                lerp(barBgColor, AppColors.Background, 0.35f).copy(alpha = 0.96f)
            )
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = ((revealProgress - 0.04f) / 0.60f).coerceIn(0f, 1f)
            }
            .background(barBrush)
            .testTag("meta_sticky_palette_top_bar")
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
                onClick = onBack,
                modifier = Modifier.testTag("meta_sticky_back_button")
            ) {
                Icon(
                    imageVector = AppIcons.ChevronBack,
                    contentDescription = "Back",
                    tint = Color.White,
                    modifier = Modifier.size(21.dp)
                )
            }

            // Netflix-style vertical accent bar beside title
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(50))
                    .background(accentColor)
            )

            Spacer(modifier = Modifier.width(8.dp))

            Text(
                text = title,
                color = Color.White,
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
                    tint = Color.White,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
        HorizontalDivider(
            thickness = 0.6.dp,
            color = Color.White.copy(alpha = 0.14f)
        )
    }
}
