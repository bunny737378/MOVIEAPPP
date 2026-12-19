package wot.kairo.app.ui.screens.meta

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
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
import wot.kairo.app.download.DownloadItem
import wot.kairo.app.download.DownloadStatus
import wot.kairo.app.ui.components.AppIcons
import wot.kairo.app.ui.components.NotchedEpisodeThumbnail
import wot.kairo.app.ui.components.buildCoilRequest
import wot.kairo.app.ui.components.horizontalScrollEdgeFade
import wot.kairo.app.ui.theme.AppColors
import wot.kairo.provider.data.MetaEpisodeItem
import wot.kairo.provider.data.MetaSeasonGroup
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Immutable
internal data class EpisodeChunk(
    val index: Int,
    val episodes: List<MetaEpisodeItem>,
    val label: String
)

/**
 * Splits season episodes into 50-episode chunks, merging any trailing remainder of <= 25 episodes
 * into the previous chunk and labeling each range by actual episode numbers (e.g., 53-102).
 */
internal fun buildEpisodeChunks(
    episodes: List<MetaEpisodeItem>,
    chunkSize: Int = 50
): List<EpisodeChunk> {
    if (episodes.isEmpty()) return listOf(EpisodeChunk(0, emptyList(), ""))
    val indexed = episodes.mapIndexed { idx, ep -> idx to ep }
    val rawGroups = indexed.chunked(chunkSize).map { it.toMutableList() }.toMutableList()
    if (rawGroups.size > 1 && rawGroups.last().size <= 25) {
        val tail = rawGroups.removeAt(rawGroups.lastIndex)
        rawGroups.last().addAll(tail)
    }
    return rawGroups.mapIndexed { chunkIdx, pairList ->
        val firstPair = pairList.first()
        val lastPair = pairList.last()
        val firstNum = firstPair.second.number?.takeIf { it > 0 } ?: (firstPair.first + 1)
        val lastNum = lastPair.second.number?.takeIf { it > 0 } ?: (lastPair.first + 1)
        EpisodeChunk(
            index = chunkIdx,
            episodes = pairList.map { it.second },
            label = formatRangeLabel(minOf(firstNum, lastNum), maxOf(firstNum, lastNum))
        )
    }
}

@Composable
internal fun MetaEpisodesHeader(
    episodeCount: Int,
    rangeLabel: String?,
    showRangeButton: Boolean,
    episodeLayout: EpisodeLayoutMode,
    onOpenRangePicker: () -> Unit,
    onToggleLayout: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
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

        if (showRangeButton && !rangeLabel.isNullOrBlank()) {
            MetaRangeChipButton(
                label = rangeLabel,
                onClick = onOpenRangePicker
            )
            Spacer(modifier = Modifier.width(2.dp))
        }

        IconButton(
            onClick = onToggleLayout,
            modifier = Modifier.testTag("meta_episodes_layout_toggle")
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
            .horizontalScrollEdgeFade(fadeWidthFraction = 0.05f)
            .padding(bottom = 4.dp)
            .testTag("meta_seasons_row")
    ) {
        itemsIndexed(seasons, key = { idx, s -> "season_pill_${idx}_${s.seasonNumber}_${s.displayName}" }) { idx, season ->
            val selected = idx == selectedSeasonIndex
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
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
            .minimumInteractiveComponentSize()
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
    progressFraction: Float = 0f,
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
                progressFraction = progressFraction,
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
                        .size(48.dp)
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
    progressByEpisodeData: Map<String, Float> = emptyMap(),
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
            val epProgress = (progressByEpisodeData[ep.data] ?: 0f).coerceIn(0f, 1f)
            val thumbUrl = ep.posterUrl ?: fallbackPoster
            val canPreview = onLongHoldPreview != null && !ep.description.isNullOrBlank()

            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .height(38.dp)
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
                            .padding(end = 4.dp, bottom = if (epProgress > 0.01f) 5.dp else 4.dp)
                            .size(12.dp)
                    )
                }

                if (epProgress > 0.01f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Color.Black.copy(alpha = 0.55f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(epProgress)
                                .background(AppColors.Accent)
                        )
                    }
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

@Composable
internal fun EpisodeSkeletonList(count: Int = 4) {
    val transition = rememberInfiniteTransition(label = "episode_skeleton_pulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.78f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse
        ),
        label = "episode_skeleton_alpha"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("meta_episode_skeleton_list")
    ) {
        repeat(count) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(138.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(AppColors.SurfaceCard.copy(alpha = pulseAlpha))
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.78f)
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(AppColors.SurfaceCard.copy(alpha = pulseAlpha))
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.45f)
                            .height(11.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(AppColors.SurfaceElevated.copy(alpha = pulseAlpha))
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.62f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(AppColors.SurfaceElevated.copy(alpha = pulseAlpha * 0.8f))
                    )
                }
            }
        }
    }
}

@Composable
internal fun EpisodeSkeletonGrid(rows: Int = 2) {
    val transition = rememberInfiniteTransition(label = "episode_grid_skeleton_pulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.78f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse
        ),
        label = "episode_grid_skeleton_alpha"
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("meta_episode_skeleton_grid"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        repeat(rows) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                repeat(5) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(AppColors.SurfaceCard.copy(alpha = pulseAlpha))
                    )
                }
            }
        }
    }
}
