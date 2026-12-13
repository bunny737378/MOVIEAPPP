package com.xtsream.player.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtsream.player.model.PlayerServerEntry
import com.xtsream.player.model.PlayerUiState

typealias PlayerGlassContainer = @Composable (
    modifier: Modifier,
    shape: Shape,
    content: @Composable BoxScope.() -> Unit
) -> Unit

internal enum class PlayerSettingsTab(val label: String) {
    Quality("Quality"),
    Speed("Speed"),
    Audio("Audio"),
    Subtitles("Subtitles")
}

private val SPEED_PRESETS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

@Composable
internal fun PlayerSettingsGlassMenu(
    state: PlayerUiState,
    servers: List<PlayerServerEntry>,
    isFullscreen: Boolean,
    glassContainer: PlayerGlassContainer,
    onSelectVideoTrack: (String?) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectAudioTrack: (String) -> Unit,
    onSelectSubtitleTrack: (String?) -> Unit,
    onSelectServer: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var activeTab by remember { mutableStateOf(PlayerSettingsTab.Quality) }
    val primaryColor = MaterialTheme.colorScheme.primary
    val accentColor = MaterialTheme.colorScheme.secondary

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() }
            .padding(horizontal = if (isFullscreen) 24.dp else 10.dp, vertical = if (isFullscreen) 20.dp else 8.dp),
        contentAlignment = if (isFullscreen) Alignment.CenterEnd else Alignment.Center
    ) {
        val panelMod = if (isFullscreen) {
            Modifier
                .widthIn(min = 290.dp, max = 380.dp)
                .fillMaxHeight()
        } else {
            Modifier
                .fillMaxWidth()
                .fillMaxHeight()
        }

        glassContainer(
            panelMod
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
                .testTag("player_settings_glass_panel"),
            RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header tabs + close button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlayerSettingsTab.entries.forEach { tab ->
                            val selected = tab == activeTab
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (selected) primaryColor else Color.White.copy(alpha = 0.10f))
                                    .clickable { activeTab = tab }
                                    .padding(horizontal = 11.dp, vertical = 5.dp)
                                    .testTag("player_settings_tab_${tab.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tab.label,
                                    color = if (selected) Color(0xFF121215) else Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("player_settings_close_button")
                    ) {
                        Icon(
                            imageVector = PlayerIcons.Close,
                            contentDescription = "Close settings",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(thickness = 0.6.dp, color = Color.White.copy(alpha = 0.14f))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    when (activeTab) {
                        PlayerSettingsTab.Quality -> {
                            item(key = "q_auto") {
                                SettingsOptionRow(
                                    title = "Auto",
                                    subtitle = "Adaptive stream quality",
                                    selected = state.selectedVideoTrackId == null,
                                    accent = accentColor,
                                    onClick = {
                                        onSelectVideoTrack(null)
                                        onDismiss()
                                    }
                                )
                            }

                            items(state.videoTracks, key = { it.id }) { track ->
                                SettingsOptionRow(
                                    title = track.label,
                                    subtitle = track.detail,
                                    selected = track.id == state.selectedVideoTrackId,
                                    accent = accentColor,
                                    onClick = {
                                        onSelectVideoTrack(track.id)
                                        onDismiss()
                                    }
                                )
                            }

                            if (servers.size > 1) {
                                item(key = "q_server_header") {
                                    Text(
                                        text = "SERVERS",
                                        color = Color.White.copy(alpha = 0.55f),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.sp,
                                        modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 2.dp)
                                    )
                                }
                                items(servers, key = { "set_srv_${it.id}" }) { srv ->
                                    val metaBits = listOfNotNull(
                                        srv.qualityLabel.takeIf { it.isNotBlank() },
                                        srv.typeBadge.takeIf { it.isNotBlank() },
                                        srv.audioTag
                                    ).joinToString(" • ")
                                    SettingsOptionRow(
                                        title = srv.name,
                                        subtitle = metaBits.ifBlank { null },
                                        selected = srv.isSelected,
                                        accent = accentColor,
                                        onClick = {
                                            onSelectServer(srv.id)
                                            onDismiss()
                                        }
                                    )
                                }
                            }
                        }

                        PlayerSettingsTab.Speed -> {
                            items(SPEED_PRESETS, key = { "spd_$it" }) { speed ->
                                val isCurrent = kotlin.math.abs(state.playbackSpeed - speed) < 0.02f
                                val label = if (speed == 1.0f) "Normal (1.0x)" else "${formatSpeedLabel(speed)}x"
                                SettingsOptionRow(
                                    title = label,
                                    subtitle = null,
                                    selected = isCurrent,
                                    accent = accentColor,
                                    onClick = {
                                        onSelectSpeed(speed)
                                        onDismiss()
                                    }
                                )
                            }
                        }

                        PlayerSettingsTab.Audio -> {
                            if (state.audioTracks.isEmpty()) {
                                item(key = "audio_default") {
                                    SettingsOptionRow(
                                        title = "Default Stream Audio",
                                        subtitle = "Single audio track in current stream",
                                        selected = true,
                                        accent = accentColor,
                                        onClick = { onDismiss() }
                                    )
                                }
                            } else {
                                items(state.audioTracks, key = { it.id }) { track ->
                                    SettingsOptionRow(
                                        title = track.label,
                                        subtitle = track.detail,
                                        selected = track.id == state.selectedAudioTrackId,
                                        accent = accentColor,
                                        onClick = {
                                            onSelectAudioTrack(track.id)
                                            onDismiss()
                                        }
                                    )
                                }
                            }
                        }

                        PlayerSettingsTab.Subtitles -> {
                            item(key = "sub_off") {
                                SettingsOptionRow(
                                    title = "Off",
                                    subtitle = "Hide subtitles",
                                    selected = !state.subtitlesEnabled || state.selectedSubtitleTrackId == null,
                                    accent = accentColor,
                                    onClick = {
                                        onSelectSubtitleTrack(null)
                                        onDismiss()
                                    }
                                )
                            }

                            items(state.subtitleTracks, key = { it.id }) { track ->
                                SettingsOptionRow(
                                    title = track.label,
                                    subtitle = track.detail,
                                    selected = state.subtitlesEnabled && track.id == state.selectedSubtitleTrackId,
                                    accent = accentColor,
                                    onClick = {
                                        onSelectSubtitleTrack(track.id)
                                        onDismiss()
                                    }
                                )
                            }

                            if (state.subtitleTracks.isEmpty()) {
                                item(key = "sub_empty") {
                                    Text(
                                        text = "No embedded or external subtitles reported for this stream yet.",
                                        color = Color.White.copy(alpha = 0.62f),
                                        fontSize = 11.5.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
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
private fun SettingsOptionRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .then(
                if (selected) Modifier.border(BorderStroke(0.75.dp, Color.White.copy(alpha = 0.28f)), RoundedCornerShape(10.dp))
                else Modifier
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (selected) Color.White else Color.White.copy(alpha = 0.88f),
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = Color.White.copy(alpha = 0.60f),
                    fontSize = 10.5.sp,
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
                tint = accent,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

internal fun formatSpeedLabel(speed: Float): String {
    val rounded = kotlin.math.round(speed * 100f) / 100f
    return if (rounded == rounded.toInt().toFloat()) {
        "${rounded.toInt()}.0"
    } else {
        rounded.toString().trimEnd('0').let { if (it.endsWith('.')) "${it}0" else it }
    }
}
