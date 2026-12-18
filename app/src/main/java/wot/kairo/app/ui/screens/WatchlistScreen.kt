package wot.kairo.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import wot.kairo.app.data.AppPrefsStore
import wot.kairo.app.data.WatchlistStore
import wot.kairo.app.download.DownloadItem
import wot.kairo.app.download.DownloadStore
import wot.kairo.app.download.formatBytesCompact
import wot.kairo.app.ui.components.AppIcons
import wot.kairo.app.ui.components.AppToastManager
import wot.kairo.app.ui.components.GridDisplayMode
import wot.kairo.app.ui.components.JoinedPillClusterSelector
import wot.kairo.app.ui.components.MediaListRowCard
import wot.kairo.app.ui.components.PosterCard
import wot.kairo.app.ui.components.horizontalScrollEdgeFade
import wot.kairo.app.ui.theme.AppColors
import wot.kairo.provider.data.MediaCardItem
import kotlinx.coroutines.launch

@Composable
fun WatchlistScreen(
    onMediaClick: (MediaCardItem, Rect?) -> Unit,
    onPlayOfflineDownload: (DownloadItem) -> Unit = {},
    onOpenOfflineMeta: (OfflineMetaGroup) -> Unit = { grp ->
        grp.episodes.firstOrNull()?.let(onPlayOfflineDownload)
    }
) {
    val watchlist by WatchlistStore.watchlist.collectAsState()
    val recentViewed by WatchlistStore.recentlyViewed.collectAsState()
    val downloads by DownloadStore.downloads.collectAsState()
    val scope = rememberCoroutineScope()

    // 0 = Downloads, 1 = Watchlist, 2 = Recent
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })
    val activeTab = pagerState.currentPage

    val defaultGridStyle by AppPrefsStore.defaultGridStyle.collectAsState()
    var displayMode by remember(defaultGridStyle) { mutableStateOf(defaultGridStyle) }
    var selectedSeriesKey by remember { mutableStateOf<String?>(null) }
    var selectedTypeForWatchlist by remember { mutableStateOf<String?>(null) }
    var selectedTypeForRecent by remember { mutableStateOf<String?>(null) }

    val totalDownloadBytes = remember(downloads) {
        downloads.sumOf { it.downloadedBytes.coerceAtLeast(0L) }
    }

    val currentTabHasTitles = remember(activeTab, watchlist, recentViewed) {
        val list = when (activeTab) {
            1 -> watchlist
            2 -> recentViewed
            else -> emptyList()
        }
        list.isEmpty() || list.any { it.title.isNotBlank() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Library",
                    color = AppColors.TextPrimary,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp
                )
                val subCount = when (activeTab) {
                    0 -> "${downloads.size} downloads · ${formatBytesCompact(totalDownloadBytes)}"
                    1 -> "${watchlist.size} saved ${if (watchlist.size == 1) "title" else "titles"}"
                    else -> "${recentViewed.size} recently viewed"
                }
                Text(
                    text = subCount,
                    color = AppColors.TextMuted,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            if (activeTab == 2 && recentViewed.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(AppColors.SurfaceCard)
                        .clickable {
                            WatchlistStore.clearRecentlyViewed()
                            AppToastManager.showSuccess("Cleared recent history")
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("library_clear_recent_button")
                ) {
                    Text(
                        text = "Clear",
                        color = AppColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
            }

            if (activeTab != 0 && currentTabHasTitles) {
                IconButton(
                    onClick = { displayMode = displayMode.next(allowListAndTitle = true) },
                    modifier = Modifier.testTag("library_layout_toggle_button")
                ) {
                    Icon(
                        imageVector = when (displayMode) {
                            GridDisplayMode.GRID_NO_TITLE -> AppIcons.GridView
                            GridDisplayMode.GRID_WITH_TITLE -> AppIcons.ViewAgenda
                            GridDisplayMode.LIST_ROW -> AppIcons.ViewList
                        },
                        contentDescription = "Toggle layout",
                        tint = AppColors.Primary,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }

        // Joined Pill Cluster segmented switcher synced bidirectionally with HorizontalPager
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 10.dp)
        ) {
            val tabLabels = remember(downloads.size, watchlist.size, recentViewed.size) {
                listOf(
                    if (downloads.isNotEmpty()) "Downloads (${downloads.size})" else "Downloads",
                    if (watchlist.isNotEmpty()) "Watchlist (${watchlist.size})" else "Watchlist",
                    if (recentViewed.isNotEmpty()) "Recent (${recentViewed.size})" else "Recent"
                )
            }
            JoinedPillClusterSelector(
                labels = tabLabels,
                selectedIndex = activeTab,
                onSelect = { idx ->
                    selectedSeriesKey = null
                    scope.launch { pagerState.animateScrollToPage(idx) }
                },
                height = 38.dp
            )
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { page ->
            when (page) {
                0 -> DownloadsContent(
                    selectedSeriesKey = selectedSeriesKey,
                    onSelectedSeriesKeyChange = { selectedSeriesKey = it },
                    bottomContentPadding = 108.dp,
                    onPlayDownload = onPlayOfflineDownload,
                    onOpenOfflineMeta = onOpenOfflineMeta
                )

                1 -> LibraryMediaCollectionPage(
                    items = watchlist,
                    watchlist = watchlist,
                    isWatchlistTab = true,
                    selectedType = selectedTypeForWatchlist,
                    onSelectType = { selectedTypeForWatchlist = it },
                    displayMode = displayMode,
                    onMediaClick = onMediaClick
                )

                else -> LibraryMediaCollectionPage(
                    items = recentViewed,
                    watchlist = watchlist,
                    isWatchlistTab = false,
                    selectedType = selectedTypeForRecent,
                    onSelectType = { selectedTypeForRecent = it },
                    displayMode = displayMode,
                    onMediaClick = onMediaClick
                )
            }
        }
    }
}

@Composable
private fun LibraryMediaCollectionPage(
    items: List<MediaCardItem>,
    watchlist: List<MediaCardItem>,
    isWatchlistTab: Boolean,
    selectedType: String?,
    onSelectType: (String?) -> Unit,
    displayMode: GridDisplayMode,
    onMediaClick: (MediaCardItem, Rect?) -> Unit
) {
    val dynamicTypes = remember(items) {
        items
            .mapNotNull { it.type.trim().takeIf { t -> t.isNotBlank() } }
            .distinct()
    }
    // Keep user's type selection only if it still exists; default to null ("All")
    val activeType = remember(selectedType, dynamicTypes) {
        selectedType?.takeIf { sel -> dynamicTypes.any { it.equals(sel, ignoreCase = true) } }
    }
    val displayedItems = remember(items, activeType) {
        if (activeType == null) items
        else items.filter { it.type.trim().equals(activeType, ignoreCase = true) }
    }
    val hasAnyTitles = remember(displayedItems) {
        displayedItems.isEmpty() || displayedItems.any { it.title.isNotBlank() }
    }
    val effectiveMode = if (!hasAnyTitles) GridDisplayMode.GRID_NO_TITLE else displayMode

    Column(modifier = Modifier.fillMaxSize()) {
        // Dynamic item-derived type filter pills with "All" FIRST
        if (dynamicTypes.isNotEmpty()) {
            val typeRowState = rememberLazyListState()
            val fadeStart by remember { derivedStateOf { typeRowState.canScrollBackward } }
            val fadeEnd by remember { derivedStateOf { typeRowState.canScrollForward } }
            LazyRow(
                state = typeRowState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScrollEdgeFade(
                        fadeWidthFraction = 0.05f,
                        fadeStart = fadeStart,
                        fadeEnd = fadeEnd
                    )
            ) {
                item(key = "lib_type_${isWatchlistTab}_all") {
                    val selected = activeType == null
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) AppColors.Primary else AppColors.SurfaceCard)
                            .clickable { onSelectType(null) }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "All",
                            color = if (selected) AppColors.OnPrimary else AppColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
                items(dynamicTypes, key = { "lib_type_${isWatchlistTab}_$it" }) { typeName ->
                    val selected = activeType.equals(typeName, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) AppColors.Primary else AppColors.SurfaceCard)
                            .clickable { onSelectType(typeName) }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = typeName,
                            color = if (selected) AppColors.OnPrimary else AppColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }

        if (displayedItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 90.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .padding(horizontal = 32.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(AppColors.SurfaceCard)
                        .padding(horizontal = 28.dp, vertical = 28.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(AppColors.SurfaceElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isWatchlistTab) AppIcons.BookmarksOutlined else AppIcons.History,
                            contentDescription = null,
                            tint = AppColors.Primary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = if (isWatchlistTab) "Your Watchlist is Empty" else "No Recent History",
                        color = AppColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (isWatchlistTab) {
                            "Tap Save on any movie or series to keep it ready here."
                        } else {
                            "Titles you browse will show up here automatically."
                        },
                        color = AppColors.TextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 18.sp
                    )
                }
            }
        } else {
            val edgeFadeModifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.03f to Color.Black,
                                0.89f to Color.Black,
                                1.0f to Color.Transparent
                            )
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }

            if (effectiveMode == GridDisplayMode.GRID_NO_TITLE || effectiveMode == GridDisplayMode.GRID_WITH_TITLE) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 108.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = edgeFadeModifier
                ) {
                    gridItemsIndexed(displayedItems, key = { idx, it -> "${isWatchlistTab}_${idx}_${it.apiKey}_${it.url}" }) { _, item ->
                        PosterCard(
                            item = item,
                            forceVertical = true,
                            showTitle = effectiveMode == GridDisplayMode.GRID_WITH_TITLE,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { bounds -> onMediaClick(item, bounds) }
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(top = 8.dp, bottom = 108.dp),
                    modifier = edgeFadeModifier
                ) {
                    itemsIndexed(displayedItems, key = { idx, it -> "${isWatchlistTab}_list_${idx}_${it.apiKey}_${it.url}" }) { _, item ->
                        val saved = WatchlistStore.isInWatchlist(item.url)
                        MediaListRowCard(
                            item = item,
                            onClick = { onMediaClick(item, null) },
                            trailingContent = if (saved) {
                                {
                                    IconButton(
                                        onClick = {
                                            WatchlistStore.removeFromWatchlist(item.url)
                                            AppToastManager.showSuccess("Removed from Watchlist")
                                        }
                                    ) {
                                        Icon(AppIcons.Delete, "Remove", tint = AppColors.TextMuted, modifier = Modifier.size(18.dp))
                                    }
                                }
                            } else null
                        )
                    }
                }
            }
        }
    }
}
