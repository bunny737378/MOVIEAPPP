package com.xtsream.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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

private sealed class CompletedDisplayEntry {
    data class Single(val item: DownloadItem) : CompletedDisplayEntry()
    data class SeriesGroup(
        val groupKey: String,
        val seriesTitle: String,
        val posterUrl: String?,
        val headers: Map<String, String>,
        val episodes: List<DownloadItem>
    ) : CompletedDisplayEntry()
}

@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
    onPlayDownload: (DownloadItem) -> Unit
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
        if (selectedSeriesKey == null) {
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
        }

        DownloadsContent(
            selectedSeriesKey = selectedSeriesKey,
            onSelectedSeriesKeyChange = { selectedSeriesKey = it },
            bottomContentPadding = 24.dp,
            onPlayDownload = onPlayDownload
        )
    }
}

@Composable
fun DownloadsContent(
    selectedSeriesKey: String?,
    onSelectedSeriesKeyChange: (String?) -> Unit,
    bottomContentPadding: Dp = 24.dp,
    onPlayDownload: (DownloadItem) -> Unit
) {
    val context = LocalContext.current
    val downloads by DownloadStore.downloads.collectAsState()

    val activeList = remember(downloads) {
        downloads.filter { it.status != DownloadStatus.COMPLETED }
    }
    val completedList = remember(downloads) {
        downloads.filter { it.status == DownloadStatus.COMPLETED }
    }

    val (singleEntries, seriesGroupRows) = remember(completedList) {
        val withSeriesKey = linkedMapOf<String, MutableList<DownloadItem>>()
        val standalone = mutableListOf<DownloadItem>()

        completedList.forEach { item ->
            val key = item.seriesKey?.takeIf { it.isNotBlank() }
                ?: item.seriesTitle?.takeIf { it.isNotBlank() }?.let { "title::${it.lowercase(Locale.US)}" }
            if (key != null) {
                withSeriesKey.getOrPut(key) { mutableListOf() }.add(item)
            } else {
                standalone.add(item)
            }
        }

        val groups = mutableListOf<CompletedDisplayEntry.SeriesGroup>()
        withSeriesKey.forEach { (key, list) ->
            if (list.size >= 2) {
                val sorted = list.sortedBy { it.episodeNumber ?: Int.MAX_VALUE }
                val first = sorted.first()
                groups.add(
                    CompletedDisplayEntry.SeriesGroup(
                        groupKey = key,
                        seriesTitle = first.seriesTitle?.takeIf { it.isNotBlank() } ?: first.title,
                        posterUrl = first.seriesPosterUrl ?: first.posterUrl,
                        headers = first.headers,
                        episodes = sorted
                    )
                )
            } else {
                standalone.addAll(list)
            }
        }
        val sortedSingles = standalone.sortedByDescending { it.createdAtMs }
        sortedSingles to groups.chunked(3)
    }

    val selectedSeries = remember(selectedSeriesKey, seriesGroupRows) {
        selectedSeriesKey?.let { key ->
            seriesGroupRows.flatten().firstOrNull { it.groupKey == key }
        }
    }

    BackHandler(enabled = selectedSeries != null) {
        onSelectedSeriesKeyChange(null)
    }

    if (selectedSeries != null) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { onSelectedSeriesKeyChange(null) },
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("downloads_series_back_button")
                ) {
                    Icon(
                        imageVector = AppIcons.ChevronBack,
                        contentDescription = "Back to downloads",
                        tint = AppColors.Primary,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selectedSeries.seriesTitle,
                        color = AppColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Episodes (${selectedSeries.episodes.size})",
                        color = AppColors.TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomContentPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(selectedSeries.episodes, key = { "series_ep_${it.id}" }) { epItem ->
                    CompletedDownloadCard(
                        item = epItem,
                        onPlay = { onPlayDownload(epItem) },
                        onDelete = {
                            DownloadManagerController.delete(context, epItem.id)
                            AppToastManager.showSuccess("Offline file deleted")
                        }
                    )
                }
            }
        }
        return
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
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "No Offline Downloads",
                    color = AppColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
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
        modifier = Modifier.fillMaxSize(),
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

        if (completedList.isNotEmpty()) {
            item(key = "header_completed") {
                Text(
                    text = "COMPLETED (${completedList.size})",
                    color = AppColors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(top = if (activeList.isNotEmpty()) 8.dp else 0.dp)
                )
            }

            if (seriesGroupRows.isNotEmpty()) {
                items(
                    items = seriesGroupRows,
                    key = { row -> "series_row_${row.joinToString("_") { it.groupKey }}" }
                ) { rowGroups ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowGroups.forEach { group ->
                            val cardItem = remember(group) {
                                MediaCardItem(
                                    title = group.seriesTitle,
                                    url = group.groupKey,
                                    apiName = "",
                                    apiKey = "",
                                    posterUrl = group.posterUrl,
                                    posterHeaders = group.headers,
                                    type = "Series",
                                    shortType = "Series",
                                    isHorizontal = false
                                )
                            }
                            PosterCard(
                                item = cardItem,
                                showTitle = true,
                                topRightBadgeText = "${group.episodes.size} EP",
                                topRightBadgeBgColor = AppColors.Accent,
                                topRightBadgeTextColor = AppColors.OnPrimary,
                                hideSubDubBadges = true,
                                modifier = Modifier.weight(1f),
                                onClick = { onSelectedSeriesKeyChange(group.groupKey) }
                            )
                        }
                        repeat(3 - rowGroups.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            items(singleEntries, key = { "done_${it.id}" }) { item ->
                CompletedDownloadCard(
                    item = item,
                    onPlay = { onPlayDownload(item) },
                    onDelete = {
                        DownloadManagerController.delete(context, item.id)
                        AppToastManager.showSuccess("Offline file deleted")
                    }
                )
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
            notchBgColor = AppColors.SurfaceCard,
            modifier = Modifier.width(138.dp)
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
                        modifier = Modifier.size(18.dp)
                    )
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

            if (item.progress > 0f) {
                LinearProgressIndicator(
                    progress = { item.progress.coerceIn(0f, 1f) },
                    color = AppColors.Accent,
                    trackColor = AppColors.SurfaceElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
            } else if (item.status == DownloadStatus.DOWNLOADING) {
                LinearProgressIndicator(
                    color = AppColors.Accent,
                    trackColor = AppColors.SurfaceElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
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

@Composable
private fun CompletedDownloadCard(
    item: DownloadItem,
    onPlay: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AppColors.SurfaceCard)
            .clickable { onPlay() }
            .padding(10.dp)
            .testTag("completed_download_card_${item.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NotchedEpisodeThumbnail(
            imageUrl = item.posterUrl,
            headers = item.headers,
            episodeNumber = item.episodeNumber,
            score = item.episodeScore,
            hasSub = item.hasSub,
            hasDub = item.hasDub,
            isDownloaded = true,
            notchBgColor = AppColors.SurfaceCard,
            modifier = Modifier.width(138.dp)
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val displayTitle = when {
                item.episodeNumber != null && !item.title.startsWith("Episode", ignoreCase = true) ->
                    "${item.episodeNumber}. ${item.title}"
                else -> item.title
            }
            Text(
                text = displayTitle,
                color = AppColors.TextPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 18.sp
            )

            val exactBytes = item.totalBytes.takeIf { it > 0L } ?: item.downloadedBytes
            val infoLine1 = listOfNotNull(
                item.runtimeMinutes?.takeIf { it > 0 }?.let { "${it}m" },
                item.releaseDate?.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (infoLine1.isNotBlank()) {
                Text(
                    text = infoLine1,
                    color = AppColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val infoLine2 = listOfNotNull(
                if (item.durationMs > 0L) formatDurationCompact(item.durationMs) else null,
                formatBytesCompact(exactBytes),
                item.qualityLabel.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (infoLine2.isNotBlank()) {
                Text(
                    text = infoLine2,
                    color = AppColors.TextMuted,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        IconButton(
            onClick = onDelete,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = AppIcons.Delete,
                contentDescription = "Delete offline download",
                tint = AppColors.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun formatDurationCompact(durationMs: Long): String {
    if (durationMs <= 0L) return ""
    val totalSec = durationMs / 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}
