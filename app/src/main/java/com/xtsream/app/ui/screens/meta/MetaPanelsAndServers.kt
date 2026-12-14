package com.xtsream.app.ui.screens.meta

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.components.AutoFitSingleLineText
import com.xtsream.app.ui.components.GlassBackdropBox
import com.xtsream.app.ui.components.GlassBlurState
import com.xtsream.app.ui.components.M3InlineSpinner
import com.xtsream.app.ui.components.NotchedEpisodeThumbnail
import com.xtsream.app.ui.components.buildCoilRequest
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.app.viewmodel.StreamSheetState
import com.xtsream.provider.data.MetaActorItem
import com.xtsream.provider.data.MetaEpisodeItem
import com.xtsream.provider.data.MetaUiData
import com.xtsream.provider.data.StreamServerItem
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Hard YouTube-Style Docked Bottom Panel:
 * - Sized by [panelHeight] to rise up cleanly to meet the exact bottom edge of the 16:9 top banner.
 * - Optional [headerTrailing] slot placed on the right before the Close button.
 */
@Composable
internal fun HardDockedPanel(
    visible: Boolean,
    title: String,
    panelHeight: Dp,
    showScrim: Boolean = true,
    onDismiss: () -> Unit,
    headerTrailing: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    BackHandler(enabled = visible) { onDismiss() }

    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val dragOffsetPx = remember(visible) { Animatable(0f) }
    val dismissThresholdPx = with(density) { 78.dp.toPx() }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (showScrim) Color.Black.copy(alpha = 0.32f) else Color.Transparent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onDismiss() }
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = tween(durationMillis = 230)
            ),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(durationMillis = 190)
            ),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(panelHeight)
                    .offset { IntOffset(0, dragOffsetPx.value.roundToInt().coerceAtLeast(0)) }
                    .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                    .background(AppColors.Surface)
                    .navigationBarsPadding()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(title) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    if (dragOffsetPx.value >= dismissThresholdPx) {
                                        onDismiss()
                                    } else {
                                        scope.launch {
                                            dragOffsetPx.animateTo(
                                                0f,
                                                animationSpec = spring(
                                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                                    stiffness = Spring.StiffnessMedium
                                                )
                                            )
                                        }
                                    }
                                },
                                onDragCancel = {
                                    scope.launch { dragOffsetPx.animateTo(0f) }
                                },
                                onVerticalDrag = { _, dragAmount ->
                                    scope.launch {
                                        val next = (dragOffsetPx.value + dragAmount).coerceAtLeast(0f)
                                        dragOffsetPx.snapTo(next)
                                    }
                                }
                            )
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(34.dp)
                                .height(3.5.dp)
                                .clip(CircleShape)
                                .background(AppColors.BorderStrong)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 10.dp, top = 6.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = title,
                            color = AppColors.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (headerTrailing != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            headerTrailing()
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("meta_panel_close_button")
                        ) {
                            Icon(
                                imageVector = AppIcons.Close,
                                contentDescription = "Close",
                                tint = AppColors.Primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                ) {
                    content()
                }
            }
        }
    }
}

/**
 * Narrow, centered frosted floating dialog for selecting >50 episode ranges.
 */
@Composable
internal fun FrostedRangeDialog(
    totalEpisodes: Int,
    chunkCount: Int,
    chunkSize: Int,
    selectedRangeIndex: Int,
    glassState: GlassBlurState,
    blurRadiusDp: Float,
    onSelectRange: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val rangeLabels = remember(chunkCount, totalEpisodes, chunkSize) {
        (0 until chunkCount).map { idx ->
            val start = idx * chunkSize + 1
            val end = minOf((idx + 1) * chunkSize, totalEpisodes)
            idx to formatRangeLabel(start, end)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        GlassBackdropBox(
            glassState = glassState,
            blurRadiusDp = blurRadiusDp,
            shape = RoundedCornerShape(16.dp),
            tintColor = AppColors.NavBarBg.copy(alpha = 0.80f),
            borderColor = null,
            modifier = Modifier
                .widthIn(min = 200.dp, max = 250.dp)
                .heightIn(max = 380.dp)
                .testTag("meta_frosted_range_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Episode Range",
                        color = AppColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = "Close",
                            tint = AppColors.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rangeLabels.chunked(2).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowItems.forEach { (chunkIdx, label) ->
                                val selected = chunkIdx == selectedRangeIndex
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (selected) AppColors.Primary else AppColors.SurfaceCard.copy(alpha = 0.72f))
                                        .clickable { onSelectRange(chunkIdx) }
                                        .testTag("meta_range_option_$chunkIdx"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        color = if (selected) AppColors.OnPrimary else AppColors.TextPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                            if (rowItems.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Frosted floating modal shown when user holds an episode for ~1 second.
 */
@Composable
internal fun EpisodeHoldPreviewDialog(
    episode: MetaEpisodeItem,
    fallbackPoster: String?,
    headers: Map<String, String>,
    isDownloaded: Boolean,
    glassState: GlassBlurState,
    blurRadiusDp: Float,
    onPlay: () -> Unit,
    onDismiss: () -> Unit
) {
    val thumb = episode.posterUrl ?: fallbackPoster
    val airDate = remember(episode.airDateMs) {
        episode.airDateMs?.takeIf { it > 0L }?.let { ms ->
            runCatching { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(ms)) }.getOrNull()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        GlassBackdropBox(
            glassState = glassState,
            blurRadiusDp = blurRadiusDp,
            shape = RoundedCornerShape(18.dp),
            tintColor = AppColors.NavBarBg.copy(alpha = 0.84f),
            borderColor = null,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .testTag("meta_episode_hold_preview_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NotchedEpisodeThumbnail(
                    imageUrl = thumb,
                    headers = headers,
                    episodeNumber = episode.number,
                    score = episode.score,
                    hasSub = episode.hasSub,
                    hasDub = episode.hasDub,
                    isDownloaded = isDownloaded,
                    badgeScale = 1.18f,
                    notchBgColor = AppColors.Surface,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = if (episode.number != null && !episode.title.startsWith("Episode", ignoreCase = true)) {
                        "${episode.number}. ${episode.title}"
                    } else {
                        episode.title
                    },
                    color = AppColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 21.sp
                )

                val metaLine = listOfNotNull(
                    episode.season?.takeIf { it > 0 }?.let { "Season $it" },
                    episode.runTime?.takeIf { it > 0 }?.let { "${it}m" },
                    airDate
                ).joinToString(" · ")
                if (metaLine.isNotBlank()) {
                    Text(
                        text = metaLine,
                        color = AppColors.TextMuted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (!episode.description.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = episode.description.orEmpty(),
                            color = AppColors.TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(AppColors.SurfaceCard)
                            .clickable { onDismiss() }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "Close",
                            color = AppColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(AppColors.Primary)
                            .clickable {
                                onDismiss()
                                onPlay()
                            }
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(AppIcons.Play, contentDescription = null, tint = AppColors.OnPrimary, modifier = Modifier.size(14.dp))
                        Text(
                            text = "Play",
                            color = AppColors.OnPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DescriptionPanelBody(
    meta: MetaUiData,
    detailRows: List<Pair<String, String>>
) {
    val context = LocalContext.current
    val posterUrl = meta.posterUrl ?: meta.backgroundUrl

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .width(92.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AppColors.SurfaceCard),
                contentAlignment = Alignment.Center
            ) {
                if (!posterUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = buildCoilRequest(context, posterUrl, meta.posterHeaders),
                        contentDescription = meta.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(AppIcons.Movie, null, tint = AppColors.TextMuted, modifier = Modifier.size(24.dp))
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = meta.title,
                    color = AppColors.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 24.sp
                )

                val quickMeta = listOfNotNull(
                    meta.typeLabel.takeIf { it.isNotBlank() },
                    meta.year?.takeIf { it > 0 }?.toString(),
                    meta.durationMinutes?.takeIf { it > 0 }?.let { "${it}m" }
                ).joinToString("  •  ")

                if (quickMeta.isNotBlank()) {
                    Text(
                        text = quickMeta,
                        color = AppColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    meta.score?.takeIf { it.isNotBlank() }?.let { s ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(AppColors.Gold.copy(alpha = 0.16f))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(AppIcons.Star, null, tint = AppColors.Gold, modifier = Modifier.size(11.dp))
                            Text(
                                text = s,
                                color = AppColors.Gold,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    meta.sourceDisplayName.trim().takeIf { it.isNotBlank() }?.let { src ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(AppColors.SurfaceCard)
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = src,
                                color = AppColors.TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        if (meta.plot.isNotBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(AppColors.SurfaceCard)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "SYNOPSIS",
                    color = AppColors.TextMuted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
                Text(
                    text = meta.plot,
                    color = AppColors.TextPrimary.copy(alpha = 0.90f),
                    fontSize = 13.5.sp,
                    lineHeight = 21.sp
                )
            }
        }

        if (detailRows.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(AppColors.SurfaceCard)
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                detailRows.forEach { (label, value) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = label,
                            color = AppColors.TextMuted,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.widthIn(min = 84.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Text(
                            text = value,
                            color = AppColors.TextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (meta.actors.isNotEmpty()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "CAST",
                    color = AppColors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(meta.actors, key = { idx, it -> "${idx}_${it.name}_${it.role}" }) { _, actor ->
                        ActorItem(actor = actor, headers = meta.posterHeaders)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
    }
}

@Composable
internal fun StreamServersPanelBody(
    streamState: StreamSheetState,
    onSelectServer: (StreamServerItem) -> Unit,
    onRetry: () -> Unit
) {
    var selectedQuality by remember(streamState.activeKey) { mutableStateOf<String?>(null) }
    var selectedAudio by remember(streamState.activeKey) { mutableStateOf<String?>(null) }

    val availableQualities = remember(streamState.servers) {
        streamState.servers
            .map { it.qualityLabel.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
    }
    val availableAudioTags = remember(streamState.servers) {
        streamState.servers
            .mapNotNull { it.audioTag?.trim()?.takeIf { t -> t.isNotBlank() } }
            .distinctBy { it.lowercase() }
    }

    val filteredServers = remember(streamState.servers, selectedQuality, selectedAudio) {
        streamState.servers.filter { srv ->
            val qOk = selectedQuality == null ||
                srv.qualityLabel.isBlank() ||
                srv.qualityLabel.equals(selectedQuality, ignoreCase = true)
            val aOk = selectedAudio == null ||
                srv.audioTag.isNullOrBlank() ||
                srv.audioTag.equals(selectedAudio, ignoreCase = true)
            qOk && aOk
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (streamState.servers.isNotEmpty() && (availableQualities.isNotEmpty() || availableAudioTags.isNotEmpty())) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (availableQualities.isNotEmpty()) {
                    ServerFilterDropdownPill(
                        prefix = "Quality",
                        selectedValue = selectedQuality,
                        options = availableQualities,
                        tag = "server_filter_quality_pill",
                        onSelect = { selectedQuality = it }
                    )
                }

                if (availableAudioTags.isNotEmpty()) {
                    ServerFilterDropdownPill(
                        prefix = "Audio",
                        selectedValue = selectedAudio,
                        options = availableAudioTags,
                        tag = "server_filter_audio_pill",
                        onSelect = { selectedAudio = it }
                    )
                }
            }
        }

        when {
            streamState.isLoading && streamState.servers.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        M3InlineSpinner(size = 34.dp, color = AppColors.Primary)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Fetching stream servers...",
                            color = AppColors.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            !streamState.isLoading && streamState.servers.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = streamState.errorMessage ?: "No stream servers found.",
                            color = AppColors.TextSecondary,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        androidx.compose.material3.Button(
                            onClick = onRetry,
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = AppColors.SurfaceCard,
                                contentColor = AppColors.TextPrimary
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("meta_servers_retry_button")
                        ) {
                            Icon(AppIcons.Refresh, null, tint = AppColors.TextPrimary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry", color = AppColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    itemsIndexed(
                        items = filteredServers,
                        key = { idx, srv -> "srv_${idx}_${srv.id}" }
                    ) { idx, server ->
                        val isSelected = streamState.selectedServer?.id == server.id
                        StreamServerRow(
                            server = server,
                            index = idx,
                            isSelected = isSelected,
                            onClick = { onSelectServer(server) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ServerFilterDropdownPill(
    prefix: String,
    selectedValue: String?,
    options: List<String>,
    tag: String,
    onSelect: (String?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val isActive = selectedValue != null

    Box {
        Row(
            modifier = Modifier
                .height(30.dp)
                .clip(RoundedCornerShape(50))
                .background(if (isActive) AppColors.Primary else AppColors.SurfaceCard)
                .clickable { expanded = true }
                .padding(horizontal = 12.dp)
                .testTag(tag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = if (selectedValue != null) "$prefix: $selectedValue" else "$prefix: All",
                color = if (isActive) AppColors.OnPrimary else AppColors.TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1
            )
            Icon(
                imageVector = AppIcons.ChevronDown,
                contentDescription = "Filter $prefix",
                tint = if (isActive) AppColors.OnPrimary else AppColors.TextSecondary,
                modifier = Modifier.size(13.dp)
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = AppColors.SurfaceElevated,
            shape = RoundedCornerShape(10.dp)
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = "All",
                        color = if (selectedValue == null) AppColors.Primary else AppColors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (selectedValue == null) FontWeight.Bold else FontWeight.Medium
                    )
                },
                trailingIcon = if (selectedValue == null) {
                    { Icon(AppIcons.Check, null, tint = AppColors.Primary, modifier = Modifier.size(15.dp)) }
                } else null,
                onClick = {
                    onSelect(null)
                    expanded = false
                }
            )
            options.forEach { option ->
                val isSelected = selectedValue.equals(option, ignoreCase = true)
                DropdownMenuItem(
                    text = {
                        Text(
                            text = option,
                            color = if (isSelected) AppColors.Primary else AppColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    trailingIcon = if (isSelected) {
                        { Icon(AppIcons.Check, null, tint = AppColors.Primary, modifier = Modifier.size(15.dp)) }
                    } else null,
                    onClick = {
                        onSelect(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun StreamServerRow(
    server: StreamServerItem,
    index: Int,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .testTag("meta_server_row_$index"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AutoFitSingleLineText(
                    text = server.name,
                    color = if (isSelected) AppColors.Accent else AppColors.TextPrimary,
                    maxFontSizeSp = 13.5f,
                    minFontSizeSp = 9.5f,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (server.qualityLabel.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(AppColors.Primary)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = server.qualityLabel,
                            color = AppColors.OnPrimary,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }

                if (server.typeBadge.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(AppColors.SurfaceCard)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = server.typeBadge,
                            color = AppColors.TextSecondary,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(AppColors.SurfaceCard)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.ClosedCaption,
                        contentDescription = "Subtitles",
                        tint = AppColors.Primary,
                        modifier = Modifier.size(10.5.dp)
                    )
                    Text(
                        text = "${server.subtitleCount}",
                        color = AppColors.TextPrimary,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }

                if (!server.audioTag.isNullOrBlank()) {
                    val audioTag = server.audioTag.orEmpty()
                    val isDub = audioTag.equals("Dub", ignoreCase = true)
                    val pillBg = if (isDub) AppColors.DubPill else AppColors.SubPill
                    val icon = if (isDub) AppIcons.Mic else AppIcons.ClosedCaption
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(pillBg)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = audioTag,
                            tint = AppColors.AudioBadgeInk,
                            modifier = Modifier.size(10.dp)
                        )
                        Text(
                            text = audioTag,
                            color = AppColors.AudioBadgeInk,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }

                if (!server.extraInfo.isNullOrBlank()) {
                    Text(
                        text = server.extraInfo.orEmpty(),
                        color = AppColors.TextMuted,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (isSelected) {
            Icon(
                imageVector = AppIcons.Check,
                contentDescription = "Playing server",
                tint = AppColors.Accent,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun ActorItem(actor: MetaActorItem, headers: Map<String, String>) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.width(72.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(CircleShape)
                .background(AppColors.SurfaceCard),
            contentAlignment = Alignment.Center
        ) {
            if (!actor.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = buildCoilRequest(context, actor.imageUrl, headers),
                    contentDescription = actor.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(AppIcons.Person, null, tint = AppColors.TextMuted, modifier = Modifier.size(24.dp))
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = actor.name,
            color = AppColors.TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 14.sp
        )
        if (!actor.role.isNullOrBlank()) {
            Text(
                text = actor.role.orEmpty(),
                color = AppColors.TextMuted,
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
