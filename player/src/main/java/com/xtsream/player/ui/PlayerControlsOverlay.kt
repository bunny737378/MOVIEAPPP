package com.xtsream.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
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
import androidx.compose.ui.graphics.graphicsLayer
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

    var brightnessAccum by remember(initialBrightness) {
        mutableFloatStateOf(initialBrightness)
    }
    var volumeAccum by remember(initialVolumeFraction) {
        mutableFloatStateOf(initialVolumeFraction)
    }
    var isScrubbing by remember { mutableStateOf(false) }

    LaunchedEffect(
        controlsVisible,
        state.isPlaying,
        state.hasUserStarted,
        hasMenuOpen,
        isScrubbing,
        slideSeeking,
        isLocked
    ) {
        if (
            controlsVisible &&
            state.isPlaying &&
            state.hasUserStarted &&
            !hasMenuOpen &&
            !isScrubbing &&
            !slideSeeking &&
            !isLocked
        ) {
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
                            if (
                                isLocked ||
                                !state.hasUserStarted ||
                                hasMenuOpen
                            ) {
                                return@detectTapGestures
                            }

                            val relX = offset.x / widthPx
                            when {
                                relX < 0.38f -> {
                                    onSeekBy(-10_000L)
                                    doubleTapSeekDeltaSec =
                                        if (doubleTapSeekDeltaSec < 0) {
                                            doubleTapSeekDeltaSec - 10
                                        } else {
                                            -10
                                        }
                                    doubleTapTriggerToken++
                                }

                                relX > 0.62f -> {
                                    onSeekBy(10_000L)
                                    doubleTapSeekDeltaSec =
                                        if (doubleTapSeekDeltaSec > 0) {
                                            doubleTapSeekDeltaSec + 10
                                        } else {
                                            10
                                        }
                                    doubleTapTriggerToken++
                                }

                                else -> onTogglePlayPause()
                            }
                        }
                    )
                }
                .pointerInput(
                    isLocked,
                    state.hasUserStarted,
                    hasMenuOpen,
                    state.durationMs,
                    widthPx
                ) {
                    if (
                        isLocked ||
                        !state.hasUserStarted ||
                        hasMenuOpen ||
                        state.durationMs <= 0L
                    ) {
                        return@pointerInput
                    }

                    var startPosMs = 0L
                    var accumDragPx = 0f

                    detectHorizontalDragGestures(
                        onDragStart = {
                            startPosMs =
                                (state.currentPositionMs
                                    .coerceIn(0L, state.durationMs) / 1_000L) * 1_000L
                            accumDragPx = 0f
                            slideSeekTargetMs = startPosMs
                            slideSeekDeltaMs = 0L
                            slideSeeking = true
                        },
                        onDragEnd = {
                            if (
                                slideSeeking &&
                                kotlin.math.abs(slideSeekTargetMs - startPosMs) > 7_000L
                            ) {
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

                        // Cloudstream-style quadratic seek.
                        val diffX =
                            accumDragPx.toDouble() * 2.0 / widthPx.toDouble()
                        val direction = if (diffX < 0.0) -1.0 else 1.0
                        val rawTarget = startPosMs +
                            (
                                state.durationMs.toDouble() *
                                    diffX *
                                    diffX *
                                    direction
                                ).toLong()

                        val endGuardMs = minOf(1_000L, state.durationMs / 20L)
                        val latestTarget =
                            (state.durationMs - endGuardMs).coerceAtLeast(0L)
                        val nextTarget = rawTarget.coerceIn(0L, latestTarget)

                        slideSeekTargetMs = nextTarget
                        slideSeekDeltaMs = nextTarget - startPosMs
                    }
                }
                .pointerInput(isLocked, hasMenuOpen, widthPx, heightPx) {
                    if (isLocked || hasMenuOpen) {
                        return@pointerInput
                    }

                    var dragZone = 0
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            val relX = startOffset.x / widthPx
                            dragZone = when {
                                relX <= 0.36f -> -1
                                relX >= 0.64f -> 1
                                else -> 0
                            }

                            if (dragZone == -1) {
                                brightnessAccum =
                                    brightnessAccum.coerceIn(0.05f, 1f)
                            } else if (dragZone == 1) {
                                volumeAccum = volumeAccum.coerceIn(0f, 1f)
                            }
                        },
                        onVerticalDrag = { _, dragAmount ->
                            if (dragZone == 0) {
                                return@detectVerticalDragGestures
                            }

                            val delta = -dragAmount / (heightPx * 0.72f)
                            if (dragZone == -1) {
                                brightnessAccum =
                                    (brightnessAccum + delta).coerceIn(0.05f, 1f)
                                onBrightnessChange(brightnessAccum)
                                activeHud = GestureHudType.Brightness
                                hudValue = brightnessAccum
                                hudTriggerToken++
                            } else if (dragZone == 1) {
                                volumeAccum =
                                    (volumeAccum + delta).coerceIn(0f, 1f)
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

        if (
            !state.hasUserStarted &&
            state.errorMessage == null &&
            !hasMenuOpen
        ) {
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

        if (state.errorMessage != null && !hasMenuOpen) {
            PlayerErrorOverlay(
                message = state.errorMessage,
                isFullscreen = isFullscreen,
                onBackClick = onBackClick,
                onRetry = onRetry,
                onToggleFullscreen = onToggleFullscreen
            )
        }

        if (
            state.hasUserStarted &&
            state.errorMessage == null &&
            !isLocked &&
            !hasMenuOpen
        ) {
            AnimatedVisibility(
                visible = controlsVisible || !state.isPlaying || slideSeeking,
                enter = fadeIn(tween(160)),
                exit = fadeOut(tween(180)),
                modifier = Modifier.fillMaxSize()
            ) {
                ActiveControlsHud(
                    state = state,
                    isFullscreen = isFullscreen,
                    hasEpisodes = hasEpisodes,
                    hasServers = hasServers,
                    glassContainer = glassContainer,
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

            if (
                state.isBuffering &&
                !controlsVisible &&
                state.isPlaying &&
                !slideSeeking
            ) {
                SnoraLoadingIndicator(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(44.dp),
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }

        if (doubleTapSeekDeltaSec != 0 && !hasMenuOpen) {
            YouTubeSeekRippleOverlay(
                seekSeconds = doubleTapSeekDeltaSec,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (slideSeeking && !hasMenuOpen) {
            SlideSeekFloatingOverlay(
                targetMs = slideSeekTargetMs,
                deltaMs = slideSeekDeltaMs,
                durationMs = state.durationMs,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        AnimatedVisibility(
            visible = activeHud != GestureHudType.None && !hasMenuOpen,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(160)),
            modifier = Modifier
                .align(
                    if (activeHud == GestureHudType.Brightness) {
                        Alignment.CenterEnd
                    } else {
                        Alignment.CenterStart
                    }
                )
                .padding(horizontal = 24.dp)
        ) {
            when (activeHud) {
                GestureHudType.Brightness -> BrightnessGesturePill(
                    fraction = hudValue,
                    isLandscape = isFullscreen
                )

                GestureHudType.Volume -> VolumeGesturePill(
                    fraction = hudValue,
                    isLandscape = isFullscreen
                )

                GestureHudType.None -> Unit
            }
        }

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
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        onToggleLock()
                        unlockPillVisible = false
                        controlsVisible = true
                    }
                    .testTag("player_unlock_pill"),
                RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = 16.dp,
                        vertical = 9.dp
                    ),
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

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
    ) {
        val navIconSize =
            (minOf(maxWidth, maxHeight) * 0.085f).coerceIn(20.dp, 26.dp)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isFullscreen) {
                        Modifier
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    } else {
                        Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                    }
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("player_prebuffer_back_button")
            ) {
                Icon(
                    imageVector = PlayerIcons.ChevronBack,
                    contentDescription = if (isFullscreen) {
                        "Exit fullscreen"
                    } else {
                        "Back"
                    },
                    tint = Color.White,
                    modifier = Modifier.size(navIconSize)
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            if (!isSearchingStreams) {
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = PlayerIcons.Tune,
                        contentDescription = "Player settings",
                        tint = Color.White,
                        modifier = Modifier.size((navIconSize.value * 0.9f).dp)
                    )
                }

                if (!isFullscreen) {
                    IconButton(
                        onClick = onToggleFullscreen,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = PlayerIcons.Fullscreen,
                            contentDescription = "Enter fullscreen",
                            tint = Color.White,
                            modifier = Modifier.size(navIconSize)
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
                SnoraLoadingIndicator(
                    modifier = Modifier.size(36.dp),
                    color = accent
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
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onStartPlayback() }
                    .testTag("player_tap_to_start_pill"),
                RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = 18.dp,
                        vertical = 11.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isBuffering && !isPrepared) {
                        SnoraLoadingIndicator(
                            modifier = Modifier.size(20.dp),
                            color = accent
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
                                modifier = Modifier.size(16.dp)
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
            IconButton(
                onClick = onBackClick,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = PlayerIcons.ChevronBack,
                    contentDescription = if (isFullscreen) {
                        "Exit fullscreen"
                    } else {
                        "Back"
                    },
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            if (!isFullscreen) {
                IconButton(
                    onClick = onToggleFullscreen,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = PlayerIcons.Fullscreen,
                        contentDescription = "Enter fullscreen",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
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
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.16f))
                    .clickable { onRetry() }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("player_error_retry_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = PlayerIcons.Refresh,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Retry",
                    color = Color.White,
                    fontSize = 12.5.sp,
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
    glassContainer: PlayerGlassContainer,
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
    var scrubPositionMs by remember {
        mutableLongStateOf(state.currentPositionMs)
    }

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
                        0.32f to Color.Black.copy(alpha = 0.14f),
                        0.68f to Color.Black.copy(alpha = 0.14f),
                        1.0f to Color.Black.copy(alpha = 0.78f)
                    )
                )
            )
    ) {
        val minDim = minOf(maxWidth, maxHeight)
        val topIconSize = (minDim * 0.08f).coerceIn(21.dp, 26.dp)
        val seekIconSize = (minDim * 0.115f).coerceIn(28.dp, 40.dp)
        val playIconSize = (minDim * 0.155f).coerceIn(36.dp, 54.dp)
        val transportSpacing = (maxWidth * 0.085f).coerceIn(28.dp, 58.dp)
        val landscapeBarWidth = (maxWidth * 0.88f).coerceIn(280.dp, 860.dp)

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
                    .size(48.dp)
                    .testTag("player_controls_back_button")
            ) {
                Icon(
                    imageVector = PlayerIcons.ChevronBack,
                    contentDescription = if (isFullscreen) {
                        "Exit fullscreen"
                    } else {
                        "Back"
                    },
                    tint = Color.White,
                    modifier = Modifier.size(topIconSize)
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
                    ).joinToString(" · ")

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
                        .size(48.dp)
                        .testTag("player_fullscreen_lock_button")
                ) {
                    Icon(
                        imageVector = PlayerIcons.LockOpen,
                        contentDescription = "Lock screen",
                        tint = Color.White,
                        modifier = Modifier.size((topIconSize.value * 0.88f).dp)
                    )
                }
            } else {
                val srcLabel = listOfNotNull(
                    state.activeSource?.episodeLabel?.takeIf { it.isNotBlank() },
                    state.activeSource?.qualityLabel?.takeIf { it.isNotBlank() }
                ).joinToString(" · ")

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
                        .size(48.dp)
                        .testTag("player_portrait_settings_button")
                ) {
                    Icon(
                        imageVector = PlayerIcons.Tune,
                        contentDescription = "Player menu",
                        tint = Color.White,
                        modifier = Modifier.size((topIconSize.value * 0.90f).dp)
                    )
                }
            }
        }

        // SNORA-style center transport controls.
        Row(
            modifier = Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(transportSpacing)
        ) {
            val replayInteraction = remember { MutableInteractionSource() }
            val replayPressed by replayInteraction.collectIsPressedAsState()
            val replayScale by animateFloatAsState(
                targetValue = if (replayPressed) 0.82f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "replay_scale"
            )

            Box(
                modifier = Modifier
                    .size(56.dp)
                    .graphicsLayer {
                        scaleX = replayScale
                        scaleY = replayScale
                    }
                    .clickable(
                        interactionSource = replayInteraction,
                        indication = ripple(
                            bounded = false,
                            radius = 30.dp,
                            color = Color.White
                        ),
                        onClick = { onSeekBy(-10_000L) }
                    )
                    .testTag("player_replay_10_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = PlayerIcons.Replay10,
                    contentDescription = "Rewind 10 seconds",
                    tint = Color.White,
                    modifier = Modifier.size(seekIconSize)
                )
            }

            val playInteraction = remember { MutableInteractionSource() }
            val playPressed by playInteraction.collectIsPressedAsState()
            val playScale by animateFloatAsState(
                targetValue = if (playPressed) 0.84f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "play_scale"
            )

            val centerStateKey = when {
                state.isBuffering -> 0
                state.hasEnded -> 1
                state.isPlaying -> 2
                else -> 3
            }

            Box(
                modifier = Modifier
                    .size(68.dp)
                    .graphicsLayer {
                        scaleX = playScale
                        scaleY = playScale
                    }
                    .clickable(
                        interactionSource = playInteraction,
                        indication = ripple(
                            bounded = false,
                            radius = 36.dp,
                            color = Color.White
                        ),
                        onClick = { onTogglePlayPause() }
                    )
                    .testTag("player_play_pause_button"),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = centerStateKey,
                    transitionSpec = {
                        (
                            scaleIn(
                                initialScale = 0.72f,
                                animationSpec = tween(150)
                            ) + fadeIn(tween(150))
                        ) togetherWith (
                            scaleOut(
                                targetScale = 0.72f,
                                animationSpec = tween(120)
                            ) + fadeOut(tween(120))
                        )
                    },
                    label = "play_pause_morph"
                ) { mode ->
                    when (mode) {
                        0 -> SnoraLoadingIndicator(
                            color = Color.White,
                            modifier = Modifier.size((playIconSize.value * 0.78f).dp)
                        )

                        1 -> Icon(
                            imageVector = PlayerIcons.Refresh,
                            contentDescription = "Replay",
                            tint = Color.White,
                            modifier = Modifier.size(playIconSize)
                        )

                        2 -> Icon(
                            imageVector = PlayerIcons.Pause,
                            contentDescription = "Pause",
                            tint = Color.White,
                            modifier = Modifier.size(playIconSize)
                        )

                        else -> Icon(
                            imageVector = PlayerIcons.Play,
                            contentDescription = "Play",
                            tint = Color.White,
                            modifier = Modifier.size(playIconSize)
                        )
                    }
                }
            }

            val forwardInteraction = remember { MutableInteractionSource() }
            val forwardPressed by forwardInteraction.collectIsPressedAsState()
            val forwardScale by animateFloatAsState(
                targetValue = if (forwardPressed) 0.82f else 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "forward_scale"
            )

            Box(
                modifier = Modifier
                    .size(56.dp)
                    .graphicsLayer {
                        scaleX = forwardScale
                        scaleY = forwardScale
                    }
                    .clickable(
                        interactionSource = forwardInteraction,
                        indication = ripple(
                            bounded = false,
                            radius = 30.dp,
                            color = Color.White
                        ),
                        onClick = { onSeekBy(10_000L) }
                    )
                    .testTag("player_forward_10_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = PlayerIcons.Forward10,
                    contentDescription = "Forward 10 seconds",
                    tint = Color.White,
                    modifier = Modifier.size(seekIconSize)
                )
            }
        }

        // Bottom Controls
        if (isFullscreen) {
            Column(
                modifier = Modifier
                    .width(landscapeBarWidth)
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatDurationMs(displayPos),
                        color = Color.White.copy(alpha = 0.94f),
                        fontSize = 12.sp,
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
                            .padding(horizontal = 12.dp)
                    )

                    Text(
                        text = formatDurationMs(duration),
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(
                        10.dp,
                        Alignment.CenterHorizontally
                    ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LandscapeBottomActionButton(
                        icon = PlayerIcons.Tune,
                        label = "Adjust",
                        tag = "player_landscape_adjust_button",
                        glassContainer = glassContainer,
                        onClick = onOpenSettings
                    )

                    if (hasServers) {
                        LandscapeBottomActionButton(
                            icon = PlayerIcons.Servers,
                            label = "Server",
                            tag = "player_landscape_servers_button",
                            glassContainer = glassContainer,
                            onClick = onOpenServers
                        )
                    }

                    if (hasEpisodes) {
                        LandscapeBottomActionButton(
                            icon = PlayerIcons.Episodes,
                            label = "Episode",
                            tag = "player_landscape_episodes_button",
                            glassContainer = glassContainer,
                            onClick = onOpenEpisodes
                        )
                    }

                    LandscapeBottomActionButton(
                        icon = PlayerIcons.AspectRatio,
                        label = state.resizeMode.label,
                        tag = "player_resize_mode_button",
                        glassContainer = glassContainer,
                        onClick = onCycleResizeMode
                    )
                }
            }
        } else {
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
                        .size(48.dp)
                        .testTag("player_enter_fullscreen_button")
                ) {
                    Icon(
                        imageVector = PlayerIcons.Fullscreen,
                        contentDescription = "Enter fullscreen",
                        tint = Color.White,
                        modifier = Modifier.size((topIconSize.value * 0.92f).dp)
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
    glassContainer: PlayerGlassContainer,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)

    glassContainer(
        Modifier
            .clip(shape)
            .clickable { onClick() }
            .testTag(tag),
        shape
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}