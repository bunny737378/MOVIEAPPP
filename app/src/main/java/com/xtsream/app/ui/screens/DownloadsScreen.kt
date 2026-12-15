package com.xtsream.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtsream.app.download.DownloadItem
import com.xtsream.app.download.DownloadManagerController
import com.xtsream.app.download.DownloadStatus
import com.xtsream.app.download.DownloadStore
import com.xtsream.app.download.formatBytesCompact
import com.xtsream.app.download.formatSpeedCompact
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.components.AppToastManager
import com.xtsream.app.ui.components.NotchedEpisodeThumbnail
import com.xtsream.app.ui.components.PosterCard
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.provider.data.MediaCardItem
import java.util.Locale

@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
    onPlayDownload: (DownloadItem) -> Unit,
    onOpenOfflineMeta: (OfflineMetaGroup) -> Unit = { group ->
        group.episodes.firstOrNull()?.let(onPlayDownload)
    }
) {
    val downloads by DownloadStore.downloads.collectAsState()
    val totalUsedBytes = remember(downloads) {
        downloads.sumOf { it.downloadedBytes.coerceAtLeast(0L) }
    }
    var selectedSeriesKey by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("downloads_back_button")
            ) {
                Icon(
                    imageVector = AppIcons.ChevronBack,
                    contentDescription = "Back",
                    tint = AppColors.Primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Downloads",
                    color = AppColors.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "${downloads.size} items · ${formatBytesCompact(totalUsedBytes)}",
                    color = AppColors.TextMuted,
                    fontSize = 11.5.sp
                )
            }
        }

        DownloadsContent(
            selectedSeriesKey = selectedSeriesKey,
            onSelectedSeriesKeyChange = { selectedSeriesKey = it },
            bottomContentPadding = 24.dp,
            onPlayDownload = onPlayDownload,
            onOpenOfflineMeta = onOpenOfflineMeta
        )
    }
}

@Composable
fun DownloadsContent(
    @Suppress("UNUSED_PARAMETER") selectedSeriesKey: String?,
    @Suppress("UNUSED_PARAMETER") onSelectedSeriesKeyChange: (String?) -> Unit,
    bottomContentPadding: Dp = 24.dp,
    onPlayDownload: (DownloadItem) -> Unit,
    onOpenOfflineMeta: (OfflineMetaGroup) -> Unit = { group ->
        group.episodes.firstOrNull()?.let(onPlayDownload)
    }
) {
    val context = LocalContext.current
    val downloads by DownloadStore.downloads.collectAsState()

    val activeList = remember(downloads) {
        downloads.filter { it.status != DownloadStatus.COMPLETED }
    }
    val completedList = remember(downloads) {
        downloads.filter { it.status == DownloadStatus.COMPLETED }
    }

    val completedGridRows = remember(completedList) {
        val grouped = linkedMapOf<String, MutableList<DownloadItem>>()
        completedList.forEach { item ->
            val key = item.seriesKey?.takeIf { it.isNotBlank() }
                ?: item.seriesTitle?.takeIf { it.isNotBlank() }?.let { "title::${it.lowercase(Locale.US)}" }
                ?: item.mediaKey.ifBlank { item.id }
            grouped.getOrPut(key) { mutableListOf() }.add(item)
        }

        val entries = grouped.entries.map { (key, list) ->
            val sorted = list.sortedWith(
                compareBy<DownloadItem> { it.episodeNumber ?: Int.MAX_VALUE }
                    .thenByDescending { it.createdAtMs }
            )
            val first = sorted.first()
            val resolvedMetaUrl = first.seriesKey?.takeIf { it.isNotBlank() }
                ?: when {
                    first.mediaKey.startsWith("movie::") -> first.mediaKey.removePrefix("movie::")
                    first.mediaKey.startsWith("ep::") -> first.mediaKey.removePrefix("ep::").substringBefore("::")
                    else -> ""
                }
            OfflineMetaGroup(
                groupKey = key,
                title = first.seriesTitle?.takeIf { it.isNotBlank() } ?: first.title,
                posterUrl = first.seriesPosterUrl ?: first.posterUrl,
                headers = first.headers,
                mediaType = first.mediaType,
                apiKey = first.apiKey,
                apiName = first.apiName,
                metaUrl = resolvedMetaUrl,
                episodes = sorted
            )
        }.sortedByDescending { grp -> grp.episodes.maxOfOrNull { it.createdAtMs } ?: 0L }

        entries.chunked(3)
    }

    if (downloads.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = bottomContentPadding),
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
                        imageVector = AppIcons.Download,
                        contentDescription = null,
                        tint = AppColors.Accent,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(modifier = Modifier.size(14.dp))
                Text(
                    text = "No Offline Downloads",
                    color = AppColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(
                    text = "Tap Download on any movie or episode to choose quality, audio tracks, and subtitles.",
                    color = AppColors.TextSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 18.sp
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier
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
            },
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (activeList.isNotEmpty()) {
            item(key = "header_active") {
                Text(
                    text = "IN PROGRESS (${activeList.size})",
                    color = AppColors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
            }
            items(activeList, key = { "act_${it.id}" }) { item ->
                ActiveDownloadCard(
                    item = item,
                    onPause = { DownloadManagerController.pause(item.id) },
                    onResume = { DownloadManagerController.resume(context, item.id) },
                    onDelete = {
                        DownloadManagerController.delete(context, item.id)
                        AppToastManager.showSuccess("Download deleted")
                    }
                )
            }
        }

        if (completedGridRows.isNotEmpty()) {
            item(key = "header_completed") {
                Text(
                    text = "OFFLINE LIBRARY (${completedList.size})",
                    color = AppColors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(top = if (activeList.isNotEmpty()) 8.dp else 0.dp)
                )
            }

            items(
                items = completedGridRows,
                key = { row -> "offline_row_${row.joinToString("_") { it.groupKey }}" }
            ) { rowGroups ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowGroups.forEach { group ->
                        val isMultiEpisode = group.episodes.size >= 2
                        val primary = group.episodes.first()
                        val cardItem = remember(group, isMultiEpisode) {
                            MediaCardItem(
                                title = group.title,
                                url = group.metaUrl.ifBlank { group.groupKey },
                                apiName = group.apiName,
                                apiKey = group.apiKey,
                                posterUrl = group.posterUrl,
                                posterHeaders = group.headers,
                                type = group.mediaType?.takeIf { it.isNotBlank() }
                                    ?: if (isMultiEpisode) "Series" else "Movie",
                                shortType = group.mediaType?.takeIf { it.isNotBlank() }
                                    ?: if (isMultiEpisode) "Series" else "Movie",
                                score = primary.episodeScore,
                                isHorizontal = false
                            )
                        }
                        PosterCard(
                            item = cardItem,
                            showTitle = true,
                            topRightBadgeText = if (isMultiEpisode) "${group.episodes.size} EP" else null,
                            topRightBadgeBgColor = AppColors.Accent,
                            topRightBadgeTextColor = AppColors.OnPrimary,
                            hideSubDubBadges = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("offline_grid_card_${group.groupKey}"),
                            onClick = { onOpenOfflineMeta(group) }
                        )
                    }
                    repeat(3 - rowGroups.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveDownloadCard(
    item: DownloadItem,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AppColors.SurfaceCard)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NotchedEpisodeThumbnail(
            imageUrl = item.posterUrl,
            headers = item.headers,
            episodeNumber = item.episodeNumber,
            score = item.episodeScore,
            hasSub = item.hasSub,
            hasDub = item.hasDub,
            mediaType = item.mediaType,
            notchBgColor = AppColors.SurfaceCard,
            modifier = Modifier.width(136.dp)
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    val heading = if (!item.seriesTitle.isNullOrBlank()) {
                        if (item.episodeNumber != null) "${item.seriesTitle} · EP ${item.episodeNumber}" else item.seriesTitle
                    } else item.title
                    Text(
                        text = heading,
                        color = AppColors.TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val sub = listOfNotNull(
                        item.qualityLabel.takeIf { it.isNotBlank() },
                        item.audioLabel?.takeIf { it.isNotBlank() }
                    ).joinToString(" · ")
                    if (sub.isNotBlank()) {
                        Text(
                            text = sub,
                            color = AppColors.TextSecondary,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // CircularProgressIndicator around the pause/resume control
                Box(
                    modifier = Modifier.size(38.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.progress > 0f) {
                        CircularProgressIndicator(
                            progress = { item.progress.coerceIn(0f, 1f) },
                            color = AppColors.Accent,
                            trackColor = AppColors.SurfaceElevated,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.QUEUED) {
                        CircularProgressIndicator(
                            color = AppColors.Accent,
                            trackColor = AppColors.SurfaceElevated,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    IconButton(
                        onClick = {
                            if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.QUEUED) {
                                onPause()
                            } else {
                                onResume()
                            }
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = when (item.status) {
                                DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> AppIcons.Pause
                                DownloadStatus.FAILED -> AppIcons.Refresh
                                else -> AppIcons.Play
                            },
                            contentDescription = "Pause or Resume",
                            tint = AppColors.Accent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Delete,
                        contentDescription = "Delete download",
                        tint = AppColors.TextMuted,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val leftSizeText = if (item.totalBytes > 0L) {
                    "${formatBytesCompact(item.downloadedBytes)} / ${formatBytesCompact(item.totalBytes)}"
                } else {
                    formatBytesCompact(item.downloadedBytes)
                }
                Text(
                    text = leftSizeText,
                    color = AppColors.TextMuted,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )

                val rightStatusText = when (item.status) {
                    DownloadStatus.DOWNLOADING -> formatSpeedCompact(item.speedBytesPerSec)
                    DownloadStatus.QUEUED -> "Queued"
                    DownloadStatus.PAUSED -> "Paused · ${(item.progress * 100f).toInt()}%"
                    DownloadStatus.FAILED -> item.errorMessage ?: "Failed"
                    DownloadStatus.COMPLETED -> "Done"
                }
                Text(
                    text = rightStatusText,
                    color = if (item.status == DownloadStatus.FAILED) AppColors.Danger else AppColors.Accent,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
