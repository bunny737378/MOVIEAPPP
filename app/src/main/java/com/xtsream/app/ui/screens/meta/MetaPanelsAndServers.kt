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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import coil3.compose.AsyncImage
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.components.AutoFitSingleLineText
import com.xtsream.app.ui.components.M3InlineSpinner
import com.xtsream.app.ui.components.buildCoilRequest
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.app.viewmodel.StreamSheetState
import com.xtsream.provider.data.MetaActorItem
import com.xtsream.provider.data.MetaUiData
import com.xtsream.provider.data.StreamServerItem
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Hard YouTube-Style Docked Bottom Panel:
 * - Sized by [panelHeight] to rise up cleanly to meet the exact bottom edge of the 16:9 top banner.
 * - Softened hairline white divider beneath header.
 */
@Composable
internal fun HardDockedPanel(
    visible: Boolean,
    title: String,
    panelHeight: Dp,
    showScrim: Boolean = true,
    onDismiss: () -> Unit,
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
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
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
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = title,
                            color = AppColors.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("meta_panel_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close",
                                tint = AppColors.Primary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    HorizontalDivider(
                        thickness = 0.75.dp,
                        color = Color.White.copy(alpha = 0.22f)
                    )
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

@Composable
internal fun DescriptionPanelBody(
    meta: MetaUiData,
    detailRows: List<Pair<String, String>>
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Text(
            text = meta.title,
            color = AppColors.TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 23.sp
        )

        val stats = remember(meta.sourceDisplayName, meta.typeLabel, meta.year, meta.score) {
            buildList {
                meta.sourceDisplayName.trim().takeIf { it.isNotBlank() }?.let { add(it to "Source") }
                meta.typeLabel.trim().takeIf { it.isNotBlank() }?.let { add(it to "Type") }
                meta.year?.takeIf { it > 0 }?.let { add(it.toString() to "Release") }
                meta.score?.takeIf { it.isNotBlank() }?.let { add("★ $it" to "Rating") }
            }
        }

        if (stats.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                stats.forEach { (value, label) ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = value,
                            color = if (label == "Rating") AppColors.Gold else AppColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = label,
                            color = AppColors.TextMuted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        if (meta.plot.isNotBlank()) {
            Text(
                text = meta.plot,
                color = AppColors.TextSecondary,
                fontSize = 14.sp,
                lineHeight = 21.sp
            )
        }

        if (detailRows.isNotEmpty()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.16f))
                detailRows.forEachIndexed { index, (label, value) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = label,
                            color = AppColors.TextMuted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.widthIn(min = 84.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Text(
                            text = value,
                            color = AppColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (index < detailRows.lastIndex) {
                        HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.14f))
                    }
                }
            }
        }

        if (meta.actors.isNotEmpty()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Cast",
                    color = AppColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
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
internal fun RangeGridPanelBody(
    totalEpisodes: Int,
    chunkCount: Int,
    chunkSize: Int,
    selectedRangeIndex: Int,
    onSelectRange: (Int) -> Unit
) {
    val rangeLabels = remember(chunkCount, totalEpisodes, chunkSize) {
        (0 until chunkCount).map { idx ->
            val start = idx * chunkSize + 1
            val end = minOf((idx + 1) * chunkSize, totalEpisodes)
            idx to formatRangeLabel(start, end)
        }
    }
    val gridRows = remember(rangeLabels) { rangeLabels.chunked(3) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(gridRows.size, key = { "range_grid_$it" }) { rowIdx ->
            val rowItems = gridRows[rowIdx]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                rowItems.forEach { (chunkIdx, label) ->
                    val selected = chunkIdx == selectedRangeIndex
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) AppColors.Primary else Color.Transparent)
                            .border(
                                width = if (selected) 0.dp else 0.8.dp,
                                color = if (selected) Color.Transparent else Color.White.copy(alpha = 0.24f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { onSelectRange(chunkIdx) }
                            .testTag("meta_range_option_$chunkIdx"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (selected) AppColors.OnPrimary else AppColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
                repeat(3 - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun MinimizedStreamFloatingBox(
    streamState: StreamSheetState,
    onExpand: () -> Unit
) {
    val countText = when {
        streamState.isLoading && streamState.servers.isEmpty() -> "Loading..."
        streamState.isLoading -> "${streamState.servers.size} found..."
        streamState.servers.isNotEmpty() -> "${streamState.servers.size} ${if (streamState.servers.size == 1) "server" else "servers"}"
        else -> "0 servers"
    }

    Row(
        modifier = Modifier
            .width(138.dp)
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(AppColors.SurfaceElevated)
            .border(
                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.22f)),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable { onExpand() }
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .testTag("meta_minimized_servers_box"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = streamState.barLabel.ifBlank { "Servers" },
                color = AppColors.Primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = countText,
                color = AppColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.Filled.KeyboardArrowUp,
            contentDescription = "Expand servers",
            tint = AppColors.Primary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
internal fun StreamServersPanelBody(
    streamState: StreamSheetState,
    onRetry: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Optional subtle live status strip (NO episode title shown here)
        if (streamState.isLoading || streamState.servers.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (streamState.isLoading) "Searching sources..." else "Available sources",
                    color = AppColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (streamState.isLoading) {
                        M3InlineSpinner(size = 15.dp, color = AppColors.Primary)
                    }
                    Text(
                        text = if (streamState.isLoading && streamState.servers.isEmpty()) {
                            "Loading..."
                        } else {
                            "${streamState.servers.size} ${if (streamState.servers.size == 1) "server" else "servers"}"
                        },
                        color = AppColors.TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.14f))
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
                        OutlinedButton(
                            onClick = onRetry,
                            border = BorderStroke(1.dp, AppColors.BorderStrong),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("meta_servers_retry_button")
                        ) {
                            Icon(Icons.Filled.Refresh, null, tint = AppColors.TextPrimary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry", color = AppColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(
                        items = streamState.servers,
                        key = { idx, srv -> "srv_${idx}_${srv.id}" }
                    ) { idx, server ->
                        StreamServerRow(
                            server = server,
                            index = idx
                        )
                    }
                }
            }
        }
    }
}

/**
 * Stroke-only 2-line server box:
 * - Line 1: Single-line auto-fitting server name
 * - Line 2: Quality pill + Type pill + CC icon with subtitle count + Audio (Sub/Dub) pill with icon
 */
@Composable
private fun StreamServerRow(
    server: StreamServerItem,
    index: Int
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Transparent)
            .border(
                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.24f)),
                shape = RoundedCornerShape(10.dp)
            )
            .clickable { /* Playback wiring kept display-only */ }
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("meta_server_row_$index"),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        AutoFitSingleLineText(
            text = server.name,
            color = AppColors.TextPrimary,
            maxFontSizeSp = 13.5f,
            minFontSizeSp = 8.5f,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (server.qualityLabel.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(AppColors.Primary)
                        .padding(horizontal = 6.dp, vertical = 2.5.dp)
                ) {
                    Text(
                        text = server.qualityLabel,
                        color = AppColors.OnPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }

            if (server.typeBadge.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(AppColors.SurfaceCard)
                        .border(0.6.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 6.dp, vertical = 2.5.dp)
                ) {
                    Text(
                        text = server.typeBadge,
                        color = AppColors.TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }

            // White CC icon + subtitle count inside compact pill box
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(AppColors.SurfaceCard)
                    .border(0.6.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 6.dp, vertical = 2.5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = AppIcons.ClosedCaption,
                    contentDescription = "Subtitles",
                    tint = AppColors.Primary,
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = "${server.subtitleCount}",
                    color = AppColors.TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            // Sub / Dub pill box with icon + label
            if (!server.audioTag.isNullOrBlank()) {
                val audioTag = server.audioTag.orEmpty()
                val isDub = audioTag.equals("Dub", ignoreCase = true)
                val pillBg = if (isDub) AppColors.DubPill else AppColors.SubPill
                val icon = if (isDub) AppIcons.Mic else AppIcons.ClosedCaption
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(pillBg)
                        .padding(horizontal = 6.dp, vertical = 2.5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = audioTag,
                        tint = AppColors.AudioBadgeInk,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = audioTag,
                        color = AppColors.AudioBadgeInk,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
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
                Icon(Icons.Filled.Person, null, tint = AppColors.TextMuted, modifier = Modifier.size(24.dp))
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
