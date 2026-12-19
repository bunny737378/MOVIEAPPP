package wot.kairo.player.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.minimumInteractiveComponentSize
import wot.kairo.player.model.PlayerChapterEntry
import wot.kairo.player.model.PlayerUiState

private enum class PortraitMenuPage(val title: String) {
    Root("Player Settings"),
    Quality("Video Quality"),
    Audio("Audio Track"),
    Subtitles("Subtitles"),
    AdvanceSync("Advance Sync"),
    Chapters("Chapters"),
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
    onShiftSubtitleDelay: (Long) -> Unit = {},
    onSetSubtitleDelay: (Long) -> Unit = {},
    onImportSubtitle: (Uri) -> Unit = {},
    onSelectChapter: (PlayerChapterEntry) -> Unit = {},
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
    val subtitlePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportSubtitle(uri)
        }
    }

    val hasMultiQuality = state.videoTracks.size > 1
    val hasMultiAudio = state.audioTracks.size > 1

    val currentQualityLabel = remember(
        state.selectedVideoTrackId,
        state.videoTracks,
        state.activeSource?.qualityLabel,
        state.videoHeight
    ) {
        when {
            state.selectedVideoTrackId != null ->
                state.videoTracks.firstOrNull { it.id == state.selectedVideoTrackId }?.label ?: "Original"
            state.videoTracks.size == 1 -> state.videoTracks.first().label
            !state.activeSource?.qualityLabel.isNullOrBlank() -> state.activeSource!!.qualityLabel
            state.videoHeight > 0 -> "${state.videoHeight}p"
            else -> "Original"
        }
    }

    val currentAudioLabel = remember(state.selectedAudioTrackId, state.audioTracks, state.activeSource?.audioTag) {
        state.audioTracks.firstOrNull { it.id == state.selectedAudioTrackId }?.label
            ?: state.audioTracks.firstOrNull()?.label
            ?: state.activeSource?.audioTag?.takeIf { it.isNotBlank() }
            ?: "Default"
    }

    val currentSubtitleLabel = remember(state.subtitlesEnabled, state.selectedSubtitleTrackId, state.subtitleTracks) {
        if (!state.subtitlesEnabled || state.selectedSubtitleTrackId == null) "Off"
        else state.subtitleTracks.firstOrNull { it.id == state.selectedSubtitleTrackId }?.label ?: "On"
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() },
        contentAlignment = Alignment.BottomCenter
    ) {
        val maxContentHeight = (maxHeight * 0.72f).coerceAtLeast(220.dp)

        glassContainer(
            Modifier
                .fillMaxWidth()
                .wrapContentHeight()
                .animateContentSize(animationSpec = tween(180))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
                .testTag("player_portrait_menu_sheet"),
            PortraitSheetShape
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = if (page == PortraitMenuPage.Root) 16.dp else 6.dp,
                            end = 6.dp,
                            top = 10.dp,
                            bottom = 4.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (page != PortraitMenuPage.Root) {
                        IconButton(
                            onClick = {
                                page = if (page == PortraitMenuPage.AdvanceSync) {
                                    PortraitMenuPage.Subtitles
                                } else {
                                    PortraitMenuPage.Root
                                }
                            },
                            modifier = Modifier.size(48.dp)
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
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = PlayerIcons.Close,
                            contentDescription = "Close",
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                AnimatedContent(
                    targetState = page,
                    transitionSpec = {
                        val toPrev = targetState == PortraitMenuPage.Root ||
                            (initialState == PortraitMenuPage.AdvanceSync && targetState == PortraitMenuPage.Subtitles)
                        (slideInHorizontally(animationSpec = tween(190)) { width ->
                            if (toPrev) -width / 3 else width / 3
                        } + fadeIn(tween(160))) togetherWith (slideOutHorizontally(animationSpec = tween(150)) { width ->
                            if (toPrev) width / 3 else -width / 3
                        } + fadeOut(tween(120)))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight(),
                    label = "portrait_menu_page_transition"
                ) { currentPage ->
                    if (currentPage == PortraitMenuPage.AdvanceSync) {
                        AdvanceSyncSubPage(
                            cues = state.subtitleCues,
                            currentPositionMs = state.currentPositionMs,
                            delayMs = state.subtitleDelayMs,
                            textPrimary = cs.onSurface,
                            textSecondary = cs.onSurfaceVariant,
                            accent = cs.secondary,
                            surfaceTint = cs.onSurface.copy(alpha = 0.08f),
                            maxHeight = maxContentHeight,
                            onSelectCue = { cue ->
                                onSetSubtitleDelay(state.currentPositionMs - cue.startMs)
                                page = PortraitMenuPage.Subtitles
                            }
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = maxContentHeight)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            when (currentPage) {
                                PortraitMenuPage.Root -> {
                                    PortraitMenuRootItem(
                                        icon = PlayerIcons.Quality,
                                        title = "Quality",
                                        value = currentQualityLabel,
                                        showChevron = hasMultiQuality,
                                        enabled = hasMultiQuality,
                                        onClick = { page = PortraitMenuPage.Quality }
                                    )
                                    PortraitMenuRootItem(
                                        icon = PlayerIcons.Audio,
                                        title = "Audio Track",
                                        value = currentAudioLabel,
                                        showChevron = hasMultiAudio,
                                        enabled = hasMultiAudio,
                                        onClick = { page = PortraitMenuPage.Audio }
                                    )
                                    PortraitMenuRootItem(
                                        icon = PlayerIcons.SubtitlesOn,
                                        title = "Subtitles",
                                        value = currentSubtitleLabel,
                                        showChevron = true,
                                        enabled = true,
                                        onClick = { page = PortraitMenuPage.Subtitles }
                                    )
                                    if (state.chapters.isNotEmpty()) {
                                        val activeChapter = state.chapters.lastOrNull {
                                            state.currentPositionMs >= it.startMs
                                        }
                                        PortraitMenuRootItem(
                                            icon = PlayerIcons.Chapters,
                                            title = "Chapters",
                                            value = activeChapter?.title ?: "${state.chapters.size}",
                                            showChevron = true,
                                            enabled = true,
                                            onClick = { page = PortraitMenuPage.Chapters }
                                        )
                                    }
                                    PortraitMenuRootItem(
                                        icon = PlayerIcons.Speed,
                                        title = "Playback Speed",
                                        value = "${formatSpeedLabel(state.playbackSpeed)}x",
                                        showChevron = true,
                                        enabled = true,
                                        onClick = { page = PortraitMenuPage.Speed }
                                    )
                                    PortraitMenuRootItem(
                                        icon = PlayerIcons.AspectRatio,
                                        title = "Screen Mode",
                                        value = state.resizeMode.label,
                                        showChevron = false,
                                        enabled = true,
                                        onClick = { onCycleResizeMode() }
                                    )
                                    Text(
                                        text = "Active Engine: ${state.backendMode.label}",
                                        color = cs.onSurfaceVariant,
                                        fontSize = 11.5.sp,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }

                                PortraitMenuPage.Quality -> {
                                    state.videoTracks.forEach { track ->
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
                                    state.audioTracks.forEach { track ->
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

                                PortraitMenuPage.Subtitles -> {
                                    ImportSubtitleRow(
                                        textPrimary = cs.onSurface,
                                        textSecondary = cs.onSurfaceVariant,
                                        surfaceTint = cs.onSurface.copy(alpha = 0.08f),
                                        onClick = {
                                            subtitlePickerLauncher.launch(arrayOf("*/*"))
                                        }
                                    )
                                    SubtitleSyncPanel(
                                        delayMs = state.subtitleDelayMs,
                                        onShiftDelay = onShiftSubtitleDelay,
                                        onSetDelay = onSetSubtitleDelay,
                                        onOpenAdvanceSync = { page = PortraitMenuPage.AdvanceSync },
                                        textPrimary = cs.onSurface,
                                        textSecondary = cs.onSurfaceVariant,
                                        accent = cs.secondary,
                                        surfaceTint = cs.onSurface.copy(alpha = 0.08f)
                                    )
                                    PortraitMenuChoiceItem(
                                        title = "Off",
                                        subtitle = "Hide subtitles",
                                        selected = !state.subtitlesEnabled || state.selectedSubtitleTrackId == null,
                                        onClick = {
                                            onSelectSubtitleTrack(null)
                                            onDismiss()
                                        }
                                    )
                                    state.subtitleTracks.forEach { track ->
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

                                PortraitMenuPage.Chapters -> {
                                    state.chapters.forEach { chapter ->
                                        val isCurrent = state.currentPositionMs in chapter.startMs..chapter.endMs
                                        PortraitMenuChoiceItem(
                                            title = chapter.title,
                                            subtitle = formatDurationMs(chapter.startMs),
                                            selected = isCurrent,
                                            onClick = {
                                                onSelectChapter(chapter)
                                                onDismiss()
                                            }
                                        )
                                    }
                                }

                                PortraitMenuPage.Speed -> {
                                    PLAYER_SPEED_PRESETS.forEach { spd ->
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

                                PortraitMenuPage.AdvanceSync -> Unit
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
    enabled: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 12.dp, vertical = 12.dp),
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
            modifier = Modifier.widthIn(max = 140.dp)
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
            .padding(horizontal = 12.dp, vertical = 11.dp),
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
