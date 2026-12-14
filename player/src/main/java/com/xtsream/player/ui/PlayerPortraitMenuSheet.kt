package com.xtsream.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtsream.player.model.PlayerUiState

private enum class PortraitMenuPage(val title: String) {
    Root("Player Settings"),
    Quality("Video Quality"),
    Audio("Audio Track"),
    Caption("Subtitles"),
    Speed("Playback Speed")
}

private val PortraitSheetShape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)

@Composable
fun PlayerPortraitMenuSheet(
    state: PlayerUiState,
    onSelectVideoTrack: (String?) -> Unit,
    onSelectAudioTrack: (String) -> Unit,
    onSelectSubtitleTrack: (String?) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onCycleResizeMode: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    glassContainer: PlayerGlassContainer = { mod, shape, content ->
        Box(
            modifier = mod
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)),
            content = content
        )
    }
) {
    val cs = MaterialTheme.colorScheme
    var page by remember { mutableStateOf(PortraitMenuPage.Root) }

    val currentQualityLabel = remember(state.selectedVideoTrackId, state.videoTracks, state.activeSource?.qualityLabel) {
        state.videoTracks.firstOrNull { it.id == state.selectedVideoTrackId }?.label
            ?: state.activeSource?.qualityLabel?.takeIf { it.isNotBlank() }
            ?: "Auto"
    }
    val currentAudioLabel = remember(state.selectedAudioTrackId, state.audioTracks) {
        state.audioTracks.firstOrNull { it.id == state.selectedAudioTrackId }?.label ?: "Default"
    }
    val currentCaptionLabel = remember(state.subtitlesEnabled, state.selectedSubtitleTrackId, state.subtitleTracks) {
        if (!state.subtitlesEnabled || state.selectedSubtitleTrackId == null) "Off"
        else state.subtitleTracks.firstOrNull { it.id == state.selectedSubtitleTrackId }?.label ?: "On"
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() },
        contentAlignment = Alignment.BottomCenter
    ) {
        glassContainer(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
                .testTag("player_portrait_menu_sheet"),
            PortraitSheetShape
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (page == PortraitMenuPage.Root) 16.dp else 6.dp,
                            end = 6.dp,
                            top = 10.dp,
                            bottom = 6.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (page != PortraitMenuPage.Root) {
                        IconButton(
                            onClick = { page = PortraitMenuPage.Root },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = PlayerIcons.ChevronBack,
                                contentDescription = "Back",
                                tint = cs.onSurface,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }
                    Text(
                        text = page.title,
                        color = cs.onSurface,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = PlayerIcons.Close,
                            contentDescription = "Close",
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                HorizontalDivider(thickness = 0.7.dp, color = cs.outlineVariant.copy(alpha = 0.45f))

                AnimatedContent(
                    targetState = page,
                    transitionSpec = {
                        val toRoot = targetState == PortraitMenuPage.Root
                        (slideInHorizontally(animationSpec = tween(190)) { width ->
                            if (toRoot) -width / 3 else width / 3
                        } + fadeIn(tween(160))) togetherWith (slideOutHorizontally(animationSpec = tween(150)) { width ->
                            if (toRoot) width / 3 else -width / 3
                        } + fadeOut(tween(120)))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    label = "portrait_menu_page_transition"
                ) { currentPage ->
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        when (currentPage) {
                            PortraitMenuPage.Root -> {
                                item(key = "pm_quality") {
                                    PortraitMenuRootItem(
                                        icon = PlayerIcons.Quality,
                                        title = "Quality",
                                        value = currentQualityLabel,
                                        showChevron = true,
                                        onClick = { page = PortraitMenuPage.Quality }
                                    )
                                }
                                item(key = "pm_audio") {
                                    PortraitMenuRootItem(
                                        icon = PlayerIcons.Audio,
                                        title = "Audio Track",
                                        value = currentAudioLabel,
                                        showChevron = true,
                                        onClick = { page = PortraitMenuPage.Audio }
                                    )
                                }
                                item(key = "pm_captions") {
                                    PortraitMenuRootItem(
                                        icon = PlayerIcons.SubtitlesOn,
                                        title = "Captions",
                                        value = currentCaptionLabel,
                                        showChevron = true,
                                        onClick = { page = PortraitMenuPage.Caption }
                                    )
                                }
                                item(key = "pm_speed") {
                                    PortraitMenuRootItem(
                                        icon = PlayerIcons.Speed,
                                        title = "Playback Speed",
                                        value = "${formatSpeedLabel(state.playbackSpeed)}x",
                                        showChevron = true,
                                        onClick = { page = PortraitMenuPage.Speed }
                                    )
                                }
                                item(key = "pm_resize") {
                                    PortraitMenuRootItem(
                                        icon = PlayerIcons.AspectRatio,
                                        title = "Screen Mode",
                                        value = state.resizeMode.label,
                                        showChevron = false,
                                        onClick = { onCycleResizeMode() }
                                    )
                                }
                                item(key = "pm_decoder") {
                                    Text(
                                        text = "Active Engine: ${state.backendMode.label}",
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.5.sp,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                    )
                                }
                            }

                            PortraitMenuPage.Quality -> {
                                item(key = "pq_auto") {
                                    PortraitMenuChoiceItem(
                                        title = "Auto",
                                        subtitle = "Adaptive stream quality",
                                        selected = state.selectedVideoTrackId == null,
                                        onClick = {
                                            onSelectVideoTrack(null)
                                            onDismiss()
                                        }
                                    )
                                }
                                items(state.videoTracks, key = { it.id }) { track ->
                                    PortraitMenuChoiceItem(
                                        title = track.label,
                                        subtitle = track.detail,
                                        selected = track.id == state.selectedVideoTrackId,
                                        onClick = {
                                            onSelectVideoTrack(track.id)
                                            onDismiss()
                                        }
                                    )
                                }
                            }

                            PortraitMenuPage.Audio -> {
                                if (state.audioTracks.isEmpty()) {
                                    item(key = "pa_default") {
                                        PortraitMenuChoiceItem(
                                            title = "Default Audio",
                                            subtitle = "Single audio track",
                                            selected = true,
                                            onClick = { onDismiss() }
                                        )
                                    }
                                } else {
                                    items(state.audioTracks, key = { it.id }) { track ->
                                        PortraitMenuChoiceItem(
                                            title = track.label,
                                            subtitle = track.detail,
                                            selected = track.id == state.selectedAudioTrackId,
                                            onClick = {
                                                onSelectAudioTrack(track.id)
                                                onDismiss()
                                            }
                                        )
                                    }
                                }
                            }

                            PortraitMenuPage.Caption -> {
                                item(key = "pc_off") {
                                    PortraitMenuChoiceItem(
                                        title = "Off",
                                        subtitle = "Hide subtitles",
                                        selected = !state.subtitlesEnabled || state.selectedSubtitleTrackId == null,
                                        onClick = {
                                            onSelectSubtitleTrack(null)
                                            onDismiss()
                                        }
                                    )
                                }
                                items(state.subtitleTracks, key = { it.id }) { track ->
                                    PortraitMenuChoiceItem(
                                        title = track.label,
                                        subtitle = track.detail,
                                        selected = state.subtitlesEnabled && track.id == state.selectedSubtitleTrackId,
                                        onClick = {
                                            onSelectSubtitleTrack(track.id)
                                            onDismiss()
                                        }
                                    )
                                }
                            }

                            PortraitMenuPage.Speed -> {
                                items(PLAYER_SPEED_PRESETS, key = { "ps_$it" }) { spd ->
                                    val selected = kotlin.math.abs(state.playbackSpeed - spd) < 0.02f
                                    PortraitMenuChoiceItem(
                                        title = if (spd == 1.0f) "Normal (1.0x)" else "${formatSpeedLabel(spd)}x",
                                        subtitle = null,
                                        selected = selected,
                                        onClick = {
                                            onSelectSpeed(spd)
                                            onDismiss()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PortraitMenuRootItem(
    icon: ImageVector,
    title: String,
    value: String,
    showChevron: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = cs.onSurface,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = title,
            color = cs.onSurface,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            color = cs.onSurfaceVariant,
            fontSize = 12.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 120.dp)
        )
        if (showChevron) {
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = PlayerIcons.ChevronRight,
                contentDescription = null,
                tint = cs.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun PortraitMenuChoiceItem(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) cs.secondary.copy(alpha = 0.14f) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (selected) cs.secondary else cs.onSurface,
                fontSize = 13.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = cs.onSurfaceVariant,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (selected) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = PlayerIcons.Check,
                contentDescription = "Selected",
                tint = cs.secondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
