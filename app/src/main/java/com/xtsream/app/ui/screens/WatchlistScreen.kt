package com.xtsream.app.ui.screens

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtsream.app.data.WatchlistStore
import com.xtsream.app.download.DownloadItem
import com.xtsream.app.download.DownloadStore
import com.xtsream.app.download.formatBytesCompact
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.components.AppToastManager
import com.xtsream.app.ui.components.GridDisplayMode
import com.xtsream.app.ui.components.MediaListRowCard
import com.xtsream.app.ui.components.PosterCard
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.provider.data.MediaCardItem

@Composable
fun WatchlistScreen(
    onMediaClick: (MediaCardItem, Rect?) -> Unit,
    onPlayOfflineDownload: (DownloadItem) -> Unit = {}
) {
    val watchlist by WatchlistStore.watchlist.collectAsState()
    val recentViewed by WatchlistStore.recentlyViewed.collectAsState()
    val downloads by DownloadStore.downloads.collectAsState()

    // 0 = Downloads, 1 = Watchlist, 2 = Recent
    var activeTab by remember { mutableIntStateOf(0) }
    var displayMode by remember { mutableStateOf(GridDisplayMode.GRID_WITH_TITLE) }
    var selectedSeriesKey by remember { mutableStateOf<String?>(null) }

    val currentMediaItems = remember(activeTab, watchlist, recentViewed) {
        when (activeTab) {
            1 -> watchlist
            2 -> recentViewed
            else -> emptyList()
        }
    }

    // Dynamic type pills derived purely from saved items (no hardcoded defaults!)
    val dynamicTypes = remember(currentMediaItems) {
        currentMediaItems
            .mapNotNull { it.type.trim().takeIf { t -> t.isNotBlank() } }
            .distinct()
    }
    var selectedTypeForWatchlist by remember { mutableStateOf<String?>(null) }
    var selectedTypeForRecent by remember { mutableStateOf<String?>(null) }

    val activeSelectedType = when (activeTab) {
        1 -> selectedTypeForWatchlist?.takeIf { dynamicTypes.any { t -> t.equals(it, ignoreCase = true) } }
            ?: dynamicTypes.firstOrNull()
        2 -> selectedTypeForRecent?.takeIf { dynamicTypes.any { t -> t.equals(it, ignoreCase = true) } }
            ?: dynamicTypes.firstOrNull()
        else -> null
    }

    val displayedMediaItems = remember(currentMediaItems, activeSelectedType) {
        if (activeSelectedType == null) currentMediaItems
        else currentMediaItems.filter { it.type.trim().equals(activeSelectedType, ignoreCase = true) }
    }

    val hasAnyTitles = remember(displayedMediaItems) {
        displayedMediaItems.isEmpty() || displayedMediaItems.any { it.title.isNotBlank() }
    }
    val effectiveMode = if (!hasAnyTitles) GridDisplayMode.GRID_NO_TITLE else displayMode

    val totalDownloadBytes = remember(downloads) {
        downloads.sumOf { it.downloadedBytes.coerceAtLeast(0L) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .statusBarsPadding()
    ) {
        // Editorial Top Header (Downloads icon removed; Downloads sits in tab bar)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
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

            if (activeTab != 0 && hasAnyTitles) {
                IconButton(
                    onClick = { displayMode = displayMode.next(allowListAndTitle = true) },
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("library_layout_toggle_button")
                ) {
                    Icon(
                        imageVector = when (effectiveMode) {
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

        // Compact 3-Tab Segmented Switcher: Downloads | Watchlist | Recent
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 10.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(AppColors.SurfaceCard)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            LibraryPillTab(
                label = "Downloads",
                count = downloads.size,
                selected = activeTab == 0,
                modifier = Modifier
                    .weight(1f)
                    .testTag("library_tab_downloads"),
                onClick = { activeTab = 0 }
            )
            LibraryPillTab(
                label = "Watchlist",
                count = watchlist.size,
                selected = activeTab == 1,
                modifier = Modifier
                    .weight(1f)
                    .testTag("library_tab_watchlist"),
                onClick = {
                    selectedSeriesKey = null
                    activeTab = 1
                }
            )
            LibraryPillTab(
                label = "Recent",
                count = recentViewed.size,
                selected = activeTab == 2,
                modifier = Modifier
                    .weight(1f)
                    .testTag("library_tab_recent"),
                onClick = {
                    selectedSeriesKey = null
                    activeTab = 2
                }
            )
        }

        if (activeTab == 0) {
            DownloadsContent(
                selectedSeriesKey = selectedSeriesKey,
                onSelectedSeriesKeyChange = { selectedSeriesKey = it },
                bottomContentPadding = 108.dp,
                onPlayDownload = onPlayOfflineDownload
            )
            return@Column
        }

        // Dynamic item-derived type filter pills for Watchlist & Recent
        if (dynamicTypes.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(dynamicTypes, key = { "lib_type_${activeTab}_$it" }) { typeName ->
                    val selected = activeSelectedType.equals(typeName, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) AppColors.Primary else AppColors.SurfaceCard)
                            .clickable {
                                if (activeTab == 1) selectedTypeForWatchlist = typeName
                                else selectedTypeForRecent = typeName
                            }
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

        if (displayedMediaItems.isEmpty()) {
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
                            imageVector = if (activeTab == 1) AppIcons.BookmarksOutlined else AppIcons.History,
                            contentDescription = null,
                            tint = AppColors.Primary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = if (activeTab == 1) "Your Watchlist is Empty" else "No Recent History",
                        color = AppColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (activeTab == 1) {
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
        } else if (effectiveMode == GridDisplayMode.GRID_NO_TITLE || effectiveMode == GridDisplayMode.GRID_WITH_TITLE) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 108.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                gridItemsIndexed(displayedMediaItems, key = { idx, it -> "${activeTab}_${idx}_${it.apiKey}_${it.url}" }) { _, item ->
                    PosterCard(
                        item = item,
                        showTitle = effectiveMode == GridDisplayMode.GRID_WITH_TITLE,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { bounds -> onMediaClick(item, bounds) }
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(top = 8.dp, bottom = 108.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(displayedMediaItems, key = { idx, it -> "${activeTab}_list_${idx}_${it.apiKey}_${it.url}" }) { _, item ->
                    val saved = watchlist.any { it.url == item.url }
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

@Composable
private fun LibraryPillTab(
    label: String,
    count: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) AppColors.Primary else Color.Transparent,
        label = "lib_tab_bg"
    )
    Row(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bgColor)
            .clickable { onClick() }
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = if (selected) AppColors.OnPrimary else AppColors.TextSecondary,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (count > 0) {
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) AppColors.OnPrimary.copy(alpha = 0.16f) else AppColors.SurfaceElevated)
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "$count",
                    color = if (selected) AppColors.OnPrimary else AppColors.TextMuted,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
