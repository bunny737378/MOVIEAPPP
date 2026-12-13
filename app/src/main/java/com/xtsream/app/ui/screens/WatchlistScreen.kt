package com.xtsream.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtsream.app.data.WatchlistStore
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.components.AppToastManager
import com.xtsream.app.ui.components.MediaListRowCard
import com.xtsream.app.ui.components.PosterCard
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.provider.data.MediaCardItem

@Composable
fun WatchlistScreen(
    onMediaClick: (MediaCardItem, Rect?) -> Unit
) {
    val watchlist by WatchlistStore.watchlist.collectAsState()
    val recentViewed by WatchlistStore.recentlyViewed.collectAsState()
    var activeTab by remember { mutableIntStateOf(0) }
    var isGridView by remember { mutableStateOf(true) }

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
            Text(
                text = "Library",
                color = AppColors.TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (activeTab == 1 && recentViewed.isNotEmpty()) {
                TextButton(
                    onClick = {
                        WatchlistStore.clearRecentlyViewed()
                        AppToastManager.showSuccess("Cleared recent history")
                    },
                    modifier = Modifier.testTag("library_clear_recent_button")
                ) {
                    Text("Clear", color = AppColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            IconButton(
                onClick = { isGridView = !isGridView },
                modifier = Modifier.testTag("library_layout_toggle_button")
            ) {
                Icon(
                    imageVector = if (isGridView) AppIcons.ViewList else AppIcons.GridView,
                    contentDescription = "Toggle layout",
                    tint = AppColors.Primary,
                    modifier = Modifier.size(21.dp)
                )
            }
        }

        // Sleek Segmented Pill Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(AppColors.SurfaceCard)
                .border(0.6.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            LibraryPillTab(
                label = "Watchlist",
                count = watchlist.size,
                selected = activeTab == 0,
                modifier = Modifier
                    .weight(1f)
                    .testTag("library_tab_watchlist"),
                onClick = { activeTab = 0 }
            )
            LibraryPillTab(
                label = "Recent",
                count = recentViewed.size,
                selected = activeTab == 1,
                modifier = Modifier
                    .weight(1f)
                    .testTag("library_tab_recent"),
                onClick = { activeTab = 1 }
            )
        }

        HorizontalDivider(thickness = 0.5.dp, color = AppColors.Divider)

        val currentItems = if (activeTab == 0) watchlist else recentViewed

        if (currentItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                    Icon(
                        imageVector = if (activeTab == 0) AppIcons.BookmarksOutlined else AppIcons.History,
                        contentDescription = null,
                        tint = AppColors.TextMuted,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (activeTab == 0) "Watchlist is Empty" else "No Recent History",
                        color = AppColors.TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (activeTab == 0) {
                            "Save titles to keep them organized here."
                        } else {
                            "Titles you open appear here automatically."
                        },
                        color = AppColors.TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
        } else if (isGridView) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 104.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                gridItemsIndexed(currentItems, key = { idx, it -> "${activeTab}_${idx}_${it.apiKey}_${it.url}" }) { _, item ->
                    PosterCard(
                        item = item,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { bounds -> onMediaClick(item, bounds) }
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(top = 8.dp, bottom = 104.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(currentItems, key = { idx, it -> "${activeTab}_list_${idx}_${it.apiKey}_${it.url}" }) { _, item ->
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
    Row(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) AppColors.Primary else Color.Transparent)
            .clickable { onClick() },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = if (selected) AppColors.OnPrimary else AppColors.TextSecondary,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
        if (count > 0) {
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) AppColors.OnPrimary.copy(alpha = 0.14f) else AppColors.SurfaceElevated)
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "$count",
                    color = if (selected) AppColors.OnPrimary else AppColors.TextMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
