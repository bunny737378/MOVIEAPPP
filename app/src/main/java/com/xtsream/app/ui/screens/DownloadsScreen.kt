package com.xtsream.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.xtsream.app.download.DownloadItem
import com.xtsream.app.download.DownloadManagerController
import com.xtsream.app.download.DownloadStatus
import com.xtsream.app.download.DownloadStore
import com.xtsream.app.download.formatBytesCompact
import com.xtsream.app.download.formatSpeedCompact
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.components.AppToastManager
import com.xtsream.app.ui.components.buildCoilRequest
import com.xtsream.app.ui.theme.AppColors

@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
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
    val totalUsedBytes = remember(downloads) {
        downloads.sumOf { it.downloadedBytes.coerceAtLeast(0L) }
    }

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

        HorizontalDivider(thickness = 0.5.dp, color = AppColors.Divider)

        if (downloads.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .padding(horizontal = 32.dp)
                        .clip(RoundedCornerShape(12.dp))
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
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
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
                    items(completedList, key = { "done_${it.id}" }) { item ->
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
    }
}

@Composable
private fun ActiveDownloadCard(
    item: DownloadItem,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDelete: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(AppColors.SurfaceCard)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    color = AppColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subLine = listOfNotNull(
                    item.episodeLabel,
                    item.qualityLabel,
                    item.audioLabel
                ).joinToString(" · ")
                if (subLine.isNotBlank()) {
                    Text(
                        text = subLine,
                        color = AppColors.TextSecondary,
                        fontSize = 11.5.sp,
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
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = when (item.status) {
                        DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> AppIcons.Pause
                        DownloadStatus.FAILED -> AppIcons.Refresh
                        else -> AppIcons.Play
                    },
                    contentDescription = "Pause or Resume",
                    tint = AppColors.Accent,
                    modifier = Modifier.size(21.dp)
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = AppIcons.Delete,
                    contentDescription = "Delete download",
                    tint = AppColors.TextMuted,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        if (item.totalBytes > 0L || item.totalSegments > 0 || item.status == DownloadStatus.DOWNLOADING) {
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
        }

        val statusText = when (item.status) {
            DownloadStatus.QUEUED -> "Queued..."
            DownloadStatus.PAUSED -> "Paused · ${(item.progress * 100f).toInt()}%"
            DownloadStatus.FAILED -> item.errorMessage ?: "Download failed"
            DownloadStatus.DOWNLOADING -> {
                val pct = (item.progress * 100f).toInt()
                val sizePart = if (item.totalBytes > 0L) {
                    "${formatBytesCompact(item.downloadedBytes)} / ${formatBytesCompact(item.totalBytes)}"
                } else {
                    formatBytesCompact(item.downloadedBytes)
                }
                val segPart = if (item.totalSegments > 0) " (${item.completedSegments}/${item.totalSegments})" else ""
                val spdPart = if (item.speedBytesPerSec > 0L) " · ${formatSpeedCompact(item.speedBytesPerSec)}" else ""
                "$pct% · $sizePart$segPart$spdPart"
            }
            DownloadStatus.COMPLETED -> "Completed"
        }

        Text(
            text = statusText,
            color = if (item.status == DownloadStatus.FAILED) AppColors.Danger else AppColors.TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun CompletedDownloadCard(
    item: DownloadItem,
    onPlay: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(AppColors.SurfaceCard)
            .clickable { onPlay() }
            .padding(10.dp)
            .testTag("completed_download_card_${item.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(64.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .background(AppColors.SurfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            if (!item.posterUrl.isNullOrBlank()) {
                AsyncImage(
                    model = buildCoilRequest(context, item.posterUrl, item.headers),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(AppIcons.Movie, null, tint = AppColors.TextMuted, modifier = Modifier.size(22.dp))
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = item.title,
                color = AppColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!item.episodeLabel.isNullOrBlank()) {
                Text(
                    text = item.episodeLabel,
                    color = AppColors.Accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val metaLine = listOfNotNull(
                item.qualityLabel,
                item.audioLabel,
                if (item.subtitles.isNotEmpty()) "${item.subtitles.size} CC" else null,
                formatBytesCompact(item.downloadedBytes)
            ).joinToString(" · ")
            Text(
                text = metaLine,
                color = AppColors.TextMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(
            onClick = onPlay,
            modifier = Modifier.size(44.dp)
        ) {
            Icon(
                imageVector = AppIcons.Play,
                contentDescription = "Play offline",
                tint = AppColors.Primary,
                modifier = Modifier.size(22.dp)
            )
        }

        IconButton(
            onClick = onDelete,
            modifier = Modifier.size(44.dp)
        ) {
            Icon(
                imageVector = AppIcons.Delete,
                contentDescription = "Delete offline download",
                tint = AppColors.TextMuted,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}
