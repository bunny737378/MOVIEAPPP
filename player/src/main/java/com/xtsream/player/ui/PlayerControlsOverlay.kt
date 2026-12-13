package com.xtsream.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtsream.player.model.PlayerUiState
import kotlinx.coroutines.delay

internal enum class GestureHudType {
    None,
    Brightness,
    Volume
}

@Composable
internal fun PlayerInteractiveLayer(
    state: PlayerUiState,
    isFullscreen: Boolean,
    isLocked: Boolean,
    hasMenuOpen: Boolean,
    hasEpisodes: Boolean,
    hasServers: Boolean,
    glassContainer: PlayerGlassContainer,
    initialBrightness: Float,
    initialVolumeFraction: Float,
    onBrightnessChange: (Float) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onBackClick: () -> Unit,
    onStartPlayback: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onRetry: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onToggleLock: () -> Unit,
    onCycleResizeMode: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenEpisodes: () -> Unit,
    onOpenServers: () -> Unit
) {
    var controlsVisible by remember { mutableStateOf(true) }
    var unlockPillVisible by remember { mutableStateOf(false) }

    var activeHud by remember { mutableStateOf(GestureHudType.None) }
    var hudValue by remember { mutableFloatStateOf(0.5f) }
    var hudTriggerToken by remember { mutableIntStateOf(0) }

    var doubleTapSeekDeltaSec by remember { mutableIntStateOf(0) }
    var doubleTapTriggerToken by remember { mutableIntStateOf(0) }

    var slideSeeking by remember { mutableStateOf(false) }
    var slideSeekTargetMs by remember { mutableLongStateOf(0L) }
    var slideSeekDeltaMs by remember { mutableLongStateOf(0L) }

    var brightnessAccum by remember(initialBrightness) { mutableFloatStateOf(initialBrightness) }
    var volumeAccum by remember(initialVolumeFraction) { mutableFloatStateOf(initialVolumeFraction) }
    var isScrubbing by remember { mutableStateOf(false) }

    // Auto-hide controls after inactivity while actively playing
    LaunchedEffect(
        controlsVisible,
        state.isPlaying,
        state.hasUserStarted,
        hasMenuOpen,
        isScrubbing,
        slideSeeking,
        isLocked
    ) {
        if (controlsVisible && state.isPlaying && state.hasUserStarted && !hasMenuOpen && !isScrubbing && !slideSeeking && !isLocked) {
            delay(3600L)
            controlsVisible = false
        }
    }

    LaunchedEffect(unlockPillVisible, isLocked) {
        if (unlockPillVisible && isLocked) {
            delay(2800L)
            unlockPillVisible = false
        }
    }

    LaunchedEffect(hudTriggerToken) {
        if (hudTriggerToken > 0) {
            delay(950L)
            activeHud = GestureHudType.None
        }
    }

    LaunchedEffect(doubleTapTriggerToken) {
        if (doubleTapTriggerToken > 0) {
            delay(750L)
            doubleTapSeekDeltaSec = 0
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val heightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)

        // Base Tap + Double-Tap + Full-width Horizontal Slide-Seek + Edge Vertical Gestures
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isLocked, state.hasUserStarted, hasMenuOpen) {
                    detectTapGestures(
                        onTap = {
                            if (isLocked) {
                                unlockPillVisible = !unlockPillVisible
                            } else if (state.hasUserStarted && !hasMenuOpen) {
                                controlsVisible = !controlsVisible
                            }
                        },
                        onDoubleTap = { offset ->
                            if (isLocked || !state.hasUserStarted || hasMenuOpen) return@detectTapGestures
                            val relX = offset.x / widthPx
                            when {
                                relX < 0.38f -> {
                                    onSeekBy(-10_000L)
                                    doubleTapSeekDeltaSec = if (doubleTapSeekDeltaSec < 0) doubleTapSeekDeltaSec - 10 else -10
                                    doubleTapTriggerToken++
                                }
                                relX > 0.62f -> {
                                    onSeekBy(10_000L)
                                    doubleTapSeekDeltaSec = if (doubleTapSeekDeltaSec > 0) doubleTapSeekDeltaSec + 10 else 10
                                    doubleTapTriggerToken++
                                }
                                else -> onTogglePlayPause()
                            }
                        }
                    )
                }
                .pointerInput(isLocked, state.hasUserStarted, hasMenuOpen, state.durationMs, widthPx) {
                    if (isLocked || !state.hasUserStarted || hasMenuOpen || state.durationMs <= 0L) return@pointerInput
                    var startPosMs = 0L
                    var accumDragPx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = {
                            startPosMs = state.currentPositionMs.coerceIn(0L, state.durationMs)
                            accumDragPx = 0f
                            slideSeekTargetMs = startPosMs
                            slideSeekDeltaMs = 0L
                            slideSeeking = true
                        },
                        onDragEnd = {
                            if (slideSeeking) {
                                onSeekTo(slideSeekTargetMs)
                            }
                            slideSeeking = false
                        },
                        onDragCancel = {
                            slideSeeking = false
                        }
                    ) { change, dragAmount ->
                        change.consume()
                        accumDragPx += dragAmount
                        val maxSpanMs = minOf(state.durationMs.coerceAtLeast(60_000L), 180_000L)
                        val deltaMs = ((accumDragPx / widthPx) * maxSpanMs).toLong()
                        val nextTarget = (startPosMs + deltaMs).coerceIn(0L, state.durationMs)
                        slideSeekTargetMs = nextTarget
                        slideSeekDeltaMs = nextTarget - startPosMs
                    }
                }
                .pointerInput(isLocked, hasMenuOpen, widthPx, heightPx) {
                    if (isLocked || hasMenuOpen) return@pointerInput
                    var dragZone = 0 // 0=none, -1=left(brightness), 1=right(volume)
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            val relX = startOffset.x / widthPx
                            dragZone = when {
                                relX <= 0.36f -> -1
                                relX >= 0.64f -> 1
                                else -> 0
                            }
                            if (dragZone == -1) {
                                brightnessAccum = brightnessAccum.coerceIn(0.05f, 1f)
                            } else if (dragZone == 1) {
                                volumeAccum = volumeAccum.coerceIn(0f, 1f)
                            }
                        },
                        onVerticalDrag = { _, dragAmount ->
                            if (dragZone == 0) return@detectVerticalDragGestures
                            val delta = -dragAmount / (heightPx * 0.72f)
                            if (dragZone == -1) {
                                brightnessAccum = (brightnessAccum + delta).coerceIn(0.05f, 1.0f)
                                onBrightnessChange(brightnessAccum)
                                activeHud = GestureHudType.Brightness
                                hudValue = brightnessAccum
                                hudTriggerToken++
                            } else if (dragZone == 1) {
                                volumeAccum = (volumeAccum + delta).coerceIn(0.0f, 1.0f)
                                onVolumeChange(volumeAccum)
                                activeHud = GestureHudType.Volume
                                hudValue = volumeAccum
                                hudTriggerToken++
                            }
                        },
                        onDragEnd = { dragZone = 0 },
                        onDragCancel = { dragZone = 0 }
                    )
                }
        )

        // Pre-buffer prompt ("Tap to start playing" without auto-play)
        if (!state.hasUserStarted && state.errorMessage == null && !hasMenuOpen) {
            PrebufferStartOverlay(
                isSearchingStreams = state.activeSource == null,
                isPrepared = state.isPrepared,
                isBuffering = state.isBuffering,
                isFullscreen = isFullscreen,
                glassContainer = glassContainer,
                onBackClick = onBackClick,
                onStartPlayback = onStartPlayback,
                onToggleFullscreen = onToggleFullscreen,
                onOpenSettings = onOpenSettings
            )
        }

        // Playback Error Overlay
        if (state.errorMessage != null && !hasMenuOpen) {
            PlayerErrorOverlay(
                message = state.errorMessage,
                isFullscreen = isFullscreen,
                onBackClick = onBackClick,
                onRetry = onRetry,
                onToggleFullscreen = onToggleFullscreen
            )
        }

        // Full Controls HUD (when user started playback & screen is unlocked)
        if (state.hasUserStarted && state.errorMessage == null && !isLocked && !hasMenuOpen) {
            AnimatedVisibility(
                visible = controlsVisible || !state.isPlaying || slideSeeking,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                ActiveControlsHud(
                    state = state,
                    isFullscreen = isFullscreen,
                    hasEpisodes = hasEpisodes,
                    hasServers = hasServers,
                    slideSeeking = slideSeeking,
                    slideTargetMs = slideSeekTargetMs,
                    onBackClick = onBackClick,
                    onTogglePlayPause = onTogglePlayPause,
                    onSeekTo = onSeekTo,
                    onSeekBy = onSeekBy,
                    onScrubStateChanged = { isScrubbing = it },
                    onToggleFullscreen = onToggleFullscreen,
                    onToggleLock = onToggleLock,
                    onCycleResizeMode = onCycleResizeMode,
                    onOpenSettings = onOpenSettings,
                    onOpenEpisodes = onOpenEpisodes,
                    onOpenServers = onOpenServers
                )
            }

            // Center buffering spinner even while controls are hidden during active playback
            if (state.isBuffering && !controlsVisible && state.isPlaying && !slideSeeking) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.secondary,
                    strokeWidth = 3.dp,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(36.dp)
                )
            }
        }

        // Snora Double-Tap Ripple Overlay (animated chevrons)
        if (doubleTapSeekDeltaSec != 0 && !hasMenuOpen) {
            YouTubeSeekRippleOverlay(
                seekSeconds = doubleTapSeekDeltaSec,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Snora Full-width Slide Seek Floating Pill
        if (slideSeeking && !hasMenuOpen) {
            SlideSeekFloatingOverlay(
                targetMs = slideSeekTargetMs,
                deltaMs = slideSeekDeltaMs,
                durationMs = state.durationMs,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (isFullscreen) 26.dp else 14.dp)
            )
        }

        // Brightness / Volume Gesture HUD Pill
        AnimatedVisibility(
            visible = activeHud != GestureHudType.None && !hasMenuOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = if (isFullscreen) {
                Modifier
                    .align(if (activeHud == GestureHudType.Brightness) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 24.dp)
            } else {
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 14.dp)
            }
        ) {
            when (activeHud) {
                GestureHudType.Brightness -> BrightnessGesturePill(fraction = hudValue, isLandscape = isFullscreen)
                GestureHudType.Volume -> VolumeGesturePill(fraction = hudValue, isLandscape = isFullscreen)
                GestureHudType.None -> Unit
            }
        }

        // Locked Mode Floating Unlock Pill
        AnimatedVisibility(
            visible = isLocked && unlockPillVisible && !hasMenuOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 26.dp)
        ) {
            glassContainer(
                Modifier
                    .clickable {
                        onToggleLock()
                        unlockPillVisible = false
                        controlsVisible = true
                    }
                    .testTag("player_unlock_pill"),
                RoundedCornerShape(50)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = PlayerIcons.Lock,
                        contentDescription = "Unlock screen",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Tap to unlock",
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun PrebufferStartOverlay(
    isSearchingStreams: Boolean,
    isPrepared: Boolean,
    isBuffering: Boolean,
    isFullscreen: Boolean,
    glassContainer: PlayerGlassContainer,
    onBackClick: () -> Unit,
    onStartPlayback: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.secondary

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isFullscreen) Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)
                    else Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier
                    .size(44.dp)
                    .testTag("player_prebuffer_back_button")
            ) {
                Icon(
                    imageVector = PlayerIcons.ChevronBack,
                    contentDescription = if (isFullscreen) "Exit fullscreen" else "Back",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            if (!isSearchingStreams) {
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = PlayerIcons.Tune,
                        contentDescription = "Player settings",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }
                if (!isFullscreen) {
                    IconButton(
                        onClick = onToggleFullscreen,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = PlayerIcons.Fullscreen,
                            contentDescription = "Enter fullscreen",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        if (isSearchingStreams) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CircularProgressIndicator(
                    color = accent,
                    strokeWidth = 2.8.dp,
                    modifier = Modifier.size(30.dp)
                )
                Text(
                    text = "Finding stream servers...",
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        } else {
            glassContainer(
                Modifier
                    .align(Alignment.Center)
                    .clickable { onStartPlayback() }
                    .testTag("player_tap_to_start_pill"),
                RoundedCornerShape(50)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isBuffering && !isPrepared) {
                        CircularProgressIndicator(
                            color = accent,
                            strokeWidth = 2.2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(accent),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = PlayerIcons.Play,
                                contentDescription = "Start playing",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    Text(
                        text = "Tap to start playing",
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerErrorOverlay(
    message: String,
    isFullscreen: Boolean,
    onBackClick: () -> Unit,
    onRetry: () -> Unit,
    onToggleFullscreen: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBackClick, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = PlayerIcons.ChevronBack,
                    contentDescription = if (isFullscreen) "Exit fullscreen" else "Back",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            if (!isFullscreen) {
                IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = PlayerIcons.Fullscreen,
                        contentDescription = "Enter fullscreen",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = 320.dp)
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = message,
                color = Color.White.copy(alpha = 0.90f),
                fontSize = 12.5.sp,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.16f))
                    .border(BorderStroke(0.8.dp, Color.White.copy(alpha = 0.30f)), RoundedCornerShape(50))
                    .clickable { onRetry() }
                    .padding(horizontal = 14.dp, vertical = 7.dp)
                    .testTag("player_error_retry_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(PlayerIcons.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                Text(
                    text = "Retry",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun ActiveControlsHud(
    state: PlayerUiState,
    isFullscreen: Boolean,
    hasEpisodes: Boolean,
    hasServers: Boolean,
    slideSeeking: Boolean,
    slideTargetMs: Long,
    onBackClick: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekBy: (Long) -> Unit,
    onScrubStateChanged: (Boolean) -> Unit,
    onToggleFullscreen: () -> Unit,
    onToggleLock: () -> Unit,
    onCycleResizeMode: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenEpisodes: () -> Unit,
    onOpenServers: () -> Unit
) {
    val duration = state.durationMs.coerceAtLeast(0L)
    var scrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(state.currentPositionMs) }
    val displayPos = when {
        slideSeeking -> slideTargetMs.coerceAtLeast(0L)
        scrubbing -> scrubPositionMs
        else -> state.currentPositionMs.coerceAtLeast(0L)
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Black.copy(alpha = 0.68f),
                        0.32f to Color.Black.copy(alpha = 0.18f),
                        0.68f to Color.Black.copy(alpha = 0.18f),
                        1.0f to Color.Black.copy(alpha = 0.78f)
                    )
                )
            )
    ) {
        val barWidth16x9 = (maxHeight * 16f / 9f)
            .coerceAtMost(maxWidth - 36.dp)
            .coerceAtLeast(240.dp)

        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .then(
                    if (isFullscreen) {
                        Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                    } else {
                        Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                    }
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier
                    .size(44.dp)
                    .testTag("player_controls_back_button")
            ) {
                Icon(
                    imageVector = PlayerIcons.ChevronBack,
                    contentDescription = if (isFullscreen) "Exit fullscreen" else "Back",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }

            if (isFullscreen) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                ) {
                    Text(
                        text = state.activeSource?.title.orEmpty(),
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val epMeta = listOfNotNull(
                        state.activeSource?.episodeLabel?.takeIf { it.isNotBlank() },
                        state.activeSource?.qualityLabel?.takeIf { it.isNotBlank() }
                    ).joinToString(" • ")
                    if (epMeta.isNotBlank()) {
                        Text(
                            text = epMeta,
                            color = Color.White.copy(alpha = 0.76f),
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onToggleLock,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("player_fullscreen_lock_button")
                ) {
                    Icon(
                        imageVector = PlayerIcons.LockOpen,
                        contentDescription = "Lock screen",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else {
                // Portrait Top Right: ONLY Menu / Tune icon (no CC toggle button)
                val srcLabel = listOfNotNull(
                    state.activeSource?.episodeLabel?.takeIf { it.isNotBlank() },
                    state.activeSource?.qualityLabel?.takeIf { it.isNotBlank() }
                ).joinToString(" • ")
                Text(
                    text = srcLabel,
                    color = Color.White.copy(alpha = 0.86f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                )
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("player_portrait_settings_button")
                ) {
                    Icon(
                        imageVector = PlayerIcons.Tune,
                        contentDescription = "Player menu",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        // Center Transport Row (-10s, Play/Pause, +10s)
        Row(
            modifier = Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isFullscreen) 44.dp else 28.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(if (isFullscreen) 50.dp else 44.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.36f))
                    .clickable { onSeekBy(-10_000L) }
                    .testTag("player_replay_10_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = PlayerIcons.Replay10,
                    contentDescription = "Rewind 10 seconds",
                    tint = Color.White,
                    modifier = Modifier.size(if (isFullscreen) 26.dp else 22.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(if (isFullscreen) 64.dp else 54.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.50f))
                    .clickable { onTogglePlayPause() }
                    .testTag("player_play_pause_button"),
                contentAlignment = Alignment.Center
            ) {
                if (state.isBuffering) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.6.dp,
                        modifier = Modifier.size(if (isFullscreen) 30.dp else 24.dp)
                    )
                } else {
                    Icon(
                        imageVector = when {
                            state.hasEnded -> PlayerIcons.Refresh
                            state.isPlaying -> PlayerIcons.Pause
                            else -> PlayerIcons.Play
                        },
                        contentDescription = when {
                            state.hasEnded -> "Replay"
                            state.isPlaying -> "Pause"
                            else -> "Play"
                        },
                        tint = Color.White,
                        modifier = Modifier.size(if (isFullscreen) 32.dp else 26.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(if (isFullscreen) 50.dp else 44.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.36f))
                    .clickable { onSeekBy(10_000L) }
                    .testTag("player_forward_10_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = PlayerIcons.Forward10,
                    contentDescription = "Forward 10 seconds",
                    tint = Color.White,
                    modifier = Modifier.size(if (isFullscreen) 26.dp else 22.dp)
                )
            }
        }

        // Bottom Controls
        if (isFullscreen) {
            Column(
                modifier = Modifier
                    .width(barWidth16x9)
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Seekbar Row: Played left, SleekSeekBar center, Total right
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatDurationMs(displayPos),
                        color = Color.White.copy(alpha = 0.94f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    SleekSeekBar(
                        positionMs = displayPos,
                        bufferedMs = state.bufferedPositionMs,
                        durationMs = duration,
                        onSeek = { targetMs -> onSeekTo(targetMs) },
                        onScrubbingChange = { active ->
                            scrubbing = active
                            onScrubStateChanged(active)
                        },
                        onPreviewSeek = { targetMs, _, active ->
                            scrubPositionMs = targetMs
                            scrubbing = active
                        },
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 10.dp)
                    )
                    Text(
                        text = formatDurationMs(duration),
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                // Compact Action Row below Seekbar: Adjust, Server, Episode, Fill/Fit/Crop
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LandscapeBottomActionButton(
                        icon = PlayerIcons.Tune,
                        label = "Adjust",
                        tag = "player_landscape_adjust_button",
                        onClick = onOpenSettings
                    )
                    if (hasServers) {
                        LandscapeBottomActionButton(
                            icon = PlayerIcons.Servers,
                            label = "Server",
                            tag = "player_landscape_servers_button",
                            onClick = onOpenServers
                        )
                    }
                    if (hasEpisodes) {
                        LandscapeBottomActionButton(
                            icon = PlayerIcons.Episodes,
                            label = "Episode",
                            tag = "player_landscape_episodes_button",
                            onClick = onOpenEpisodes
                        )
                    }
                    LandscapeBottomActionButton(
                        icon = PlayerIcons.AspectRatio,
                        label = state.resizeMode.label,
                        tag = "player_resize_mode_button",
                        onClick = onCycleResizeMode
                    )
                }
            }
        } else {
            // Portrait Bottom Row: Played time + SleekSeekBar + Duration + Fullscreen icon
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(start = 12.dp, end = 6.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatDurationMs(displayPos),
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                SleekSeekBar(
                    positionMs = displayPos,
                    bufferedMs = state.bufferedPositionMs,
                    durationMs = duration,
                    onSeek = { targetMs -> onSeekTo(targetMs) },
                    onScrubbingChange = { active ->
                        scrubbing = active
                        onScrubStateChanged(active)
                    },
                    onPreviewSeek = { targetMs, _, active ->
                        scrubPositionMs = targetMs
                        scrubbing = active
                    },
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                )
                Text(
                    text = formatDurationMs(duration),
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
                IconButton(
                    onClick = onToggleFullscreen,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("player_enter_fullscreen_button")
                ) {
                    Icon(
                        imageVector = PlayerIcons.Fullscreen,
                        contentDescription = "Enter fullscreen",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun LandscapeBottomActionButton(
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.44f))
            .border(BorderStroke(0.7.dp, Color.White.copy(alpha = 0.24f)), RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            color = Color.White,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}
