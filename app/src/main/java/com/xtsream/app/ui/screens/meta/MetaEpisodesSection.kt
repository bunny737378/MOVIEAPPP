package com.xtsream.app.ui.screens.meta

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.components.NotchedEpisodeThumbnail
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.provider.data.MetaEpisodeItem
import com.xtsream.provider.data.MetaSeasonGroup
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun MetaSeasonsAndEpisodesHeader(
    seasons: List<MetaSeasonGroup>,
    selectedSeasonIndex: Int,
    episodeCount: Int,
    rawChunksCount: Int,
    selectedRangeIndex: Int,
    chunkSize: Int,
    episodeLayout: EpisodeLayoutMode,
    onSelectSeason: (Int) -> Unit,
    onOpenRangePicker: () -> Unit,
    onToggleLayout: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
    ) {
        // Horizontal scrollable fully-curved Season pills directly below action buttons (NO divider line)
        if (seasons.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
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
            Spacer(modifier = Modifier.height(10.dp))
        }

        // Episodes header: Left label + count; Right Range outline button (when > 50 eps) + 2-mode Grid toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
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
                OutlineRangeButton(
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
}

@Composable
private fun OutlineRangeButton(
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Transparent)
            .border(
                border = BorderStroke(0.8.dp, AppColors.Border),
                shape = RoundedCornerShape(8.dp)
            )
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
            modifier = Modifier.size(15.dp)
        )
    }
}

@Composable
internal fun DetailedEpisodeRow(
    episode: MetaEpisodeItem,
    fallbackPoster: String?,
    headers: Map<String, String>,
    isActive: Boolean = false,
    onDownloadClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val thumb = episode.posterUrl ?: fallbackPoster
    val airDate = remember(episode.airDateMs) {
        episode.airDateMs?.takeIf { it > 0L }?.let { ms ->
            runCatching { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(ms)) }.getOrNull()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .testTag("meta_episode_row_${episode.number ?: 0}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NotchedEpisodeThumbnail(
                    imageUrl = thumb,
                    headers = headers,
                    episodeNumber = episode.number,
                    score = episode.score,
                    hasSub = episode.hasSub,
                    hasDub = episode.hasDub,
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
                    IconButton(
                        onClick = onDownloadClick,
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("meta_episode_download_${episode.number ?: 0}")
                    ) {
                        Icon(
                            imageVector = AppIcons.Download,
                            contentDescription = "Download episode",
                            tint = AppColors.TextSecondary,
                            modifier = Modifier.size(19.dp)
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
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 16.dp),
            thickness = 0.5.dp,
            color = AppColors.Divider
        )
    }
}

@Composable
internal fun EpisodeNumberGridRow(
    rowEpisodes: List<MetaEpisodeItem>,
    activeEpisodeData: String? = null,
    onEpisodeClick: (MetaEpisodeItem) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        rowEpisodes.forEach { ep ->
            val isActive = activeEpisodeData != null && ep.data == activeEpisodeData
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isActive) AppColors.Accent else AppColors.SurfaceCard)
                    .clickable { onEpisodeClick(ep) }
                    .testTag("meta_episode_box_${ep.number ?: 0}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${ep.number ?: "?"}",
                    color = if (isActive) Color.White else AppColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold
                )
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
