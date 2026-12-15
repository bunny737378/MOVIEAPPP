package com.xtsream.app.ui.screens.meta

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.xtsream.app.download.DownloadItem
import com.xtsream.app.download.DownloadStatus
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.components.NotchedEpisodeThumbnail
import com.xtsream.app.ui.components.buildCoilRequest
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.provider.data.MetaEpisodeItem
import com.xtsream.provider.data.MetaSeasonGroup
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun MetaEpisodesHeader(
    episodeCount: Int,
    rawChunksCount: Int,
    selectedRangeIndex: Int,
    chunkSize: Int,
    episodeLayout: EpisodeLayoutMode,
    onOpenRangePicker: () -> Unit,
    onToggleLayout: () -> Unit
) {
    // Episodes header: Left label + count; Right Range pill (when > 50 eps) + layout toggle
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Episodes",
            color = AppColors.TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "$episodeCount",
            color = AppColors.TextMuted,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )

        Spacer(modifier = Modifier.weight(1f))

        if (rawChunksCount > 1) {
            val start = selectedRangeIndex * chunkSize + 1
            val end = minOf((selectedRangeIndex + 1) * chunkSize, episodeCount)
            MetaRangeChipButton(
                label = formatRangeLabel(start, end),
                onClick = onOpenRangePicker
            )
            Spacer(modifier = Modifier.width(6.dp))
        }

        IconButton(
            onClick = onToggleLayout,
            modifier = Modifier
                .size(40.dp)
                .testTag("meta_episodes_layout_toggle")
        ) {
            Icon(
                imageVector = if (episodeLayout == EpisodeLayoutMode.Detailed) {
                    AppIcons.ViewAgenda
                } else {
                    AppIcons.GridView
                },
                contentDescription = "Switch episode layout",
                tint = AppColors.TextPrimary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
internal fun MetaSeasonsRow(
    seasons: List<MetaSeasonGroup>,
    selectedSeasonIndex: Int,
    onSelectSeason: (Int) -> Unit
) {
    if (seasons.size <= 1) return
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .testTag("meta_seasons_row")
    ) {
        itemsIndexed(seasons, key = { idx, s -> "season_pill_${idx}_${s.seasonNumber}_${s.displayName}" }) { idx, season ->
            val selected = idx == selectedSeasonIndex
            Box(
                modifier = Modifier
                    .heightIn(min = 36.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) AppColors.Primary else AppColors.SurfaceCard)
                    .clickable { onSelectSeason(idx) }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("meta_season_pill_$idx"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = season.displayName,
                    color = if (selected) AppColors.OnPrimary else AppColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
internal fun MetaRangeChipButton(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(AppColors.SurfaceCard)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("meta_episode_range_button"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = AppColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
        Spacer(modifier = Modifier.width(4.dp))
        Icon(
            imageVector = AppIcons.ChevronDown,
            contentDescription = "Select episode range",
            tint = AppColors.TextSecondary,
            modifier = Modifier.size(14.dp)
        )
    }
}

@Composable
internal fun DetailedEpisodeRow(
    episode: MetaEpisodeItem,
    fallbackPoster: String?,
    headers: Map<String, String>,
    mediaType: String? = null,
    isActive: Boolean = false,
    downloadItem: DownloadItem? = null,
    onDownloadClick: (() -> Unit)? = null,
    onLongHoldPreview: ((MetaEpisodeItem) -> Unit)? = null,
    onClick: () -> Unit
) {
    val thumb = episode.posterUrl ?: fallbackPoster
    val airDate = remember(episode.airDateMs) {
        episode.airDateMs?.takeIf { it > 0L }?.let { ms ->
            runCatching { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(ms)) }.getOrNull()
        }
    }

    var hasDescriptionOverflow by remember(episode.data, episode.description) { mutableStateOf(false) }
    val canPreview = onLongHoldPreview != null && !episode.description.isNullOrBlank() && hasDescriptionOverflow
    val haptic = LocalHapticFeedback.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val currentOnClick by rememberUpdatedState(onClick)
    val currentOnHold by rememberUpdatedState(onLongHoldPreview)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(episode.data, canPreview) {
                coroutineScope {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var holdTriggered = false
                        var cancelledByMove = false
                        val timerJob = if (canPreview) {
                            launch {
                                delay(550L)
                                holdTriggered = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                currentOnHold?.invoke(episode)
                            }
                        } else null

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                timerJob?.cancel()
                                if (holdTriggered) {
                                    change?.consume()
                                } else if (!cancelledByMove && change != null && !change.isConsumed) {
                                    currentOnClick()
                                }
                                break
                            }
                            val movedFar = (change.position - down.position).getDistance() > touchSlop ||
                                change.positionChange().getDistance() > touchSlop
                            if (change.isConsumed || movedFar) {
                                cancelledByMove = true
                                timerJob?.cancel()
                                break
                            }
                            if (holdTriggered) {
                                change.consume()
                            }
                        }
                    }
                }
            }
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("meta_episode_row_${episode.number ?: 0}")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NotchedEpisodeThumbnail(
                imageUrl = thumb,
                headers = headers,
                episodeNumber = episode.number,
                score = episode.score,
                hasSub = episode.hasSub,
                hasDub = episode.hasDub,
                isDownloaded = downloadItem?.status == DownloadStatus.COMPLETED,
                mediaType = mediaType,
                notchBgColor = AppColors.Background,
                modifier = Modifier.width(138.dp)
            )

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (episode.number != null && !episode.title.startsWith("Episode", ignoreCase = true)) {
                        "${episode.number}. ${episode.title}"
                    } else {
                        episode.title
                    },
                    color = if (isActive) AppColors.Accent else AppColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 19.sp
                )
                Spacer(modifier = Modifier.height(5.dp))
                val subMeta = listOfNotNull(
                    if (isActive) "Playing" else null,
                    episode.runTime?.takeIf { it > 0 }?.let { "${it}m" },
                    airDate
                ).joinToString(" • ")
                if (subMeta.isNotBlank()) {
                    Text(
                        text = subMeta,
                        color = if (isActive) AppColors.Accent else AppColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }

            if (onDownloadClick != null) {
                val isDownloading = downloadItem?.status == DownloadStatus.DOWNLOADING ||
                    downloadItem?.status == DownloadStatus.QUEUED ||
                    downloadItem?.status == DownloadStatus.PAUSED
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clickable { onDownloadClick() }
                        .testTag("meta_episode_download_${episode.number ?: 0}"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isDownloading && downloadItem != null) {
                        if (downloadItem.progress > 0f) {
                            CircularProgressIndicator(
                                progress = { downloadItem.progress.coerceIn(0f, 1f) },
                                color = AppColors.Accent,
                                trackColor = AppColors.SurfaceCard,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(30.dp)
                            )
                        } else {
                            CircularProgressIndicator(
                                color = AppColors.Accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                    Icon(
                        imageVector = AppIcons.Download,
                        contentDescription = "Download episode",
                        tint = if (isDownloading) {
                            AppColors.Accent
                        } else {
                            AppColors.TextSecondary
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        if (!episode.description.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = episode.description.orEmpty(),
                color = AppColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { res ->
                    val overflow = res.didOverflowHeight || res.hasVisualOverflow
                    if (hasDescriptionOverflow != overflow) {
                        hasDescriptionOverflow = overflow
                    }
                }
            )
        }
    }
}

@Composable
internal fun EpisodeNumberGridRow(
    rowEpisodes: List<MetaEpisodeItem>,
    fallbackPoster: String?,
    headers: Map<String, String>,
    metaUrl: String,
    downloadByMediaKey: Map<String, DownloadItem>,
    activeEpisodeData: String? = null,
    onDownloadClick: ((MetaEpisodeItem) -> Unit)? = null,
    onLongHoldPreview: ((MetaEpisodeItem) -> Unit)? = null,
    onEpisodeClick: (MetaEpisodeItem) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current
    val touchSlop = viewConfig.touchSlop
    val doubleTapTimeoutMs = viewConfig.doubleTapTimeoutMillis.coerceIn(180L, 260L)
    val currentOnEpisodeClick by rememberUpdatedState(onEpisodeClick)
    val currentOnDownloadClick by rememberUpdatedState(onDownloadClick)
    val currentOnHold by rememberUpdatedState(onLongHoldPreview)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        rowEpisodes.forEach { ep ->
            val isActive = activeEpisodeData != null && ep.data == activeEpisodeData
            val epDownload = downloadByMediaKey["ep::$metaUrl::${ep.data}"]
            val isDownloaded = epDownload?.status == DownloadStatus.COMPLETED
            val thumbUrl = ep.posterUrl ?: fallbackPoster
            val canPreview = onLongHoldPreview != null && !ep.description.isNullOrBlank()

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(AppColors.SurfaceCard)
                    .pointerInput(ep.data, canPreview, onDownloadClick != null) {
                        coroutineScope {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                var holdTriggered = false
                                var cancelledByMove = false
                                val timerJob = if (canPreview) {
                                    launch {
                                        delay(550L)
                                        holdTriggered = true
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        currentOnHold?.invoke(ep)
                                    }
                                } else null

                                var releasedCleanly = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                    if (change == null || !change.pressed) {
                                        timerJob?.cancel()
                                        if (holdTriggered) {
                                            change?.consume()
                                        } else if (!cancelledByMove && change != null && !change.isConsumed) {
                                            releasedCleanly = true
                                        }
                                        break
                                    }
                                    val movedFar = (change.position - down.position).getDistance() > touchSlop ||
                                        change.positionChange().getDistance() > touchSlop
                                    if (change.isConsumed || movedFar) {
                                        cancelledByMove = true
                                        timerJob?.cancel()
                                        break
                                    }
                                    if (holdTriggered) {
                                        change.consume()
                                    }
                                }

                                if (releasedCleanly) {
                                    val dlHandler = currentOnDownloadClick
                                    if (dlHandler == null) {
                                        currentOnEpisodeClick(ep)
                                    } else {
                                        val secondDown = withTimeoutOrNull(doubleTapTimeoutMs) {
                                            awaitFirstDown(requireUnconsumed = false)
                                        }
                                        if (secondDown == null) {
                                            currentOnEpisodeClick(ep)
                                        } else {
                                            var secondCancelled = false
                                            while (true) {
                                                val ev2 = awaitPointerEvent()
                                                val ch2 = ev2.changes.firstOrNull { it.id == secondDown.id }
                                                if (ch2 == null || !ch2.pressed) {
                                                    if (!secondCancelled && ch2 != null && !ch2.isConsumed) {
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        dlHandler(ep)
                                                    }
                                                    break
                                                }
                                                val moved2 = (ch2.position - secondDown.position).getDistance() > touchSlop ||
                                                    ch2.positionChange().getDistance() > touchSlop
                                                if (ch2.isConsumed || moved2) {
                                                    secondCancelled = true
                                                    break
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    .testTag("meta_episode_box_${ep.number ?: 0}"),
                contentAlignment = Alignment.Center
            ) {
                if (!thumbUrl.isNullOrBlank()) {
                    val imgMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Modifier.fillMaxSize().blur(6.dp)
                    } else {
                        Modifier.fillMaxSize()
                    }
                    AsyncImage(
                        model = buildCoilRequest(context, thumbUrl, headers),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = imgMod
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(AppColors.Background.copy(alpha = 0.56f))
                    )
                }

                Text(
                    text = "${ep.number ?: "?"}",
                    color = if (isActive) AppColors.Accent else AppColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold
                )

                if (isDownloaded) {
                    Icon(
                        imageVector = AppIcons.Downloaded,
                        contentDescription = "Downloaded",
                        tint = AppColors.TextSecondary,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .size(12.dp)
                    )
                }
            }
        }
        repeat(5 - rowEpisodes.size) {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

internal fun formatRangeLabel(start: Int, end: Int): String {
    val s = if (start < 10) start.toString().padStart(2, '0') else start.toString()
    val e = if (end < 10) end.toString().padStart(2, '0') else end.toString()
    return "$s-$e"
}
