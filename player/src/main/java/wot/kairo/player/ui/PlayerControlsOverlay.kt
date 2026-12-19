package wot.kairo.player.ui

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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.minimumInteractiveComponentSize
import wot.kairo.player.model.PlayerUiState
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
    onOpenServers: () -> Unit,
    onEnterPip: (() -> Unit)? = null
) {
    var controlsVisible by remember { mutableStateOf(true) }
    var controlsInteractionToken by remember { mutableIntStateOf(0) }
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

    val latestState by rememberUpdatedState(state)
    val latestIsLocked by rememberUpdatedState(isLocked)
    val latestHasMenuOpen by rememberUpdatedState(hasMenuOpen)
    val latestOnSeekTo by rememberUpdatedState(onSeekTo)
    val latestOnSeekBy by rememberUpdatedState(onSeekBy)
    val latestOnTogglePlayPause by rememberUpdatedState(onTogglePlayPause)

    // Auto-hide HUD cleanly both while playing AND while paused/buffering, resetting on every interaction
    LaunchedEffect(
        controlsVisible,
        controlsInteractionToken,
        state.hasUserStarted,
        hasMenuOpen,
        isScrubbing,
        slideSeeking,
        isLocked
    ) {
        if (
            controlsVisible &&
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
            delay(1000L)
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
                .pointerInput(widthPx) {
                    detectTapGestures(
                        onTap = {
                            if (activeHud != GestureHudType.None) {
                                activeHud = GestureHudType.None
                                if (latestState.hasUserStarted && !latestHasMenuOpen && !latestIsLocked) {
                                    controlsVisible = true
                                    controlsInteractionToken++
                                }
                                return@detectTapGestures
                            }
                            if (latestIsLocked) {
                                unlockPillVisible = !unlockPillVisible
                            } else if (latestState.hasUserStarted && !latestHasMenuOpen) {
                                controlsVisible = !controlsVisible
                                if (controlsVisible) {
                                    controlsInteractionToken++
                                }
                            }
                        },
                        onDoubleTap = { offset ->
                            if (
                                latestIsLocked ||
                                !latestState.hasUserStarted ||
                                latestHasMenuOpen
                            ) {
                                return@detectTapGestures
                            }
                            if (activeHud != GestureHudType.None) {
                                activeHud = GestureHudType.None
                            }

                            val relX = offset.x / widthPx
                            when {
                                relX < 0.38f -> {
                                    latestOnSeekBy(-10_000L)
                                    doubleTapSeekDeltaSec =
                                        if (doubleTapSeekDeltaSec < 0) {
                                            doubleTapSeekDeltaSec - 10
                                        } else {
                                            -10
                                        }
                                    doubleTapTriggerToken++
                                    controlsInteractionToken++
                                }

                                relX > 0.62f -> {
                                    latestOnSeekBy(10_000L)
                                    doubleTapSeekDeltaSec =
                                        if (doubleTapSeekDeltaSec > 0) {
                                            doubleTapSeekDeltaSec + 10
                                        } else {
                                            10
                                        }
                                    doubleTapTriggerToken++
                                    controlsInteractionToken++
                                }

                                else -> {
                                    latestOnTogglePlayPause()
                                    controlsInteractionToken++
                                }
                            }
                        }
                    )
                }
                .pointerInput(widthPx) {
                    var dragActive = false
                    var startPosMs = 0L
                    var anchorDurationMs = 0L
                    var accumDragPx = 0f

                    detectHorizontalDragGestures(
                        onDragStart = {
                            val st = latestState
                            if (latestIsLocked || !st.hasUserStarted || latestHasMenuOpen || st.durationMs <= 0L) {
                                dragActive = false
                                return@detectHorizontalDragGestures
                            }
                            dragActive = true
                            anchorDurationMs = st.durationMs
                            startPosMs = st.currentPositionMs.coerceIn(0L, anchorDurationMs)
                            accumDragPx = 0f
                            slideSeekTargetMs = startPosMs
                            slideSeekDeltaMs = 0L
                            slideSeeking = true
                        },
                        onDragEnd = {
                            if (dragActive && slideSeeking && kotlin.math.abs(slideSeekTargetMs - startPosMs) >= 600L) {
                                latestOnSeekTo(slideSeekTargetMs)
                                controlsInteractionToken++
                            }
                            dragActive = false
                            slideSeeking = false
                        },
                        onDragCancel = {
                            dragActive = false
                            slideSeeking = false
                        }
                    ) { change, dragAmount ->
                        if (!dragActive) return@detectHorizontalDragGestures
                        change.consume()
                        accumDragPx += dragAmount

                        val frac = (accumDragPx / widthPx).toDouble().coerceIn(-1.5, 1.5)
                        val spanMs = minOf(anchorDurationMs.toDouble(), 240_000.0)
                        val deltaMs = (frac * spanMs + (frac * kotlin.math.abs(frac) * spanMs * 0.45)).toLong()
                        val endGuardMs = minOf(1_000L, anchorDurationMs / 20L)
                        val latestTarget = (anchorDurationMs - endGuardMs).coerceAtLeast(0L)
                        val nextTarget = (startPosMs + deltaMs).coerceIn(0L, latestTarget)

                        slideSeekTargetMs = nextTarget
                        slideSeekDeltaMs = nextTarget - startPosMs
                    }
                }
                .pointerInput(widthPx, heightPx) {
                    var dragZone = 0
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            if (latestIsLocked || latestHasMenuOpen) {
                                dragZone = 0
                                return@detectVerticalDragGestures
                            }
                            val relX = startOffset.x / widthPx
                            dragZone = when {
                                relX <= 0.36f -> -1
                                relX >= 0.64f -> 1
                                else -> 0
                            }

                            if (dragZone == -1) {
                                brightnessAccum = brightnessAccum.coerceIn(0.05f, 1f)
                            } else if (dragZone == 1) {
                                volumeAccum = volumeAccum.coerceIn(0f, 2f)
                            }
                        },
                        onVerticalDrag = { _, dragAmount ->
                            if (dragZone == 0) {
                                return@detectVerticalDragGestures
                            }

                            val delta = -dragAmount / (heightPx * 0.68f)
                            if (dragZone == -1) {
                                brightnessAccum =
                                    (brightnessAccum + delta).coerceIn(0.05f, 1f)
                                onBrightnessChange(brightnessAccum)
                                activeHud = GestureHudType.Brightness
                                hudValue = brightnessAccum
                                hudTriggerToken++
                            } else if (dragZone == 1) {
                                volumeAccum =
                                    (volumeAccum + delta * 1.35f).coerceIn(0f, 2f)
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

        // Prebuffer / Tap-to-Start overlay (animates cleanly, no fullscreen icon until playback starts)
        AnimatedVisibility(
            visible = !state.hasUserStarted && state.errorMessage == null && !hasMenuOpen,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize()
        ) {
            PrebufferStartOverlay(
                isSearchingStreams = state.activeSource == null,
                isPrepared = state.isPrepared,
                statusMessage = state.bufferingMessage,
                isFullscreen = isFullscreen,
                mediaType = state.activeSource?.mediaType,
                glassContainer = glassContainer,
                onBackClick = onBackClick,
                onStartPlayback = {
                    controlsInteractionToken++
                    onStartPlayback()
                },
                onOpenSettings = {
                    controlsInteractionToken++
                    onOpenSettings()
                }
            )
        }

        // Error overlay
        AnimatedVisibility(
            visible = state.errorMessage != null && !hasMenuOpen,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160)),
            modifier = Modifier.fillMaxSize()
        ) {
            PlayerErrorOverlay(
                message = state.errorMessage.orEmpty(),
                isFullscreen = isFullscreen,
                onBackClick = onBackClick,
                onRetry = onRetry,
                onToggleFullscreen = onToggleFullscreen
            )
        }

        // Active Controls HUD (auto-hides even while paused; hides cleanly during brightness/volume HUD)
        if (
            state.hasUserStarted &&
            state.errorMessage == null &&
            !isLocked &&
            !hasMenuOpen
        ) {
            val isSeekingNow = slideSeeking || isScrubbing
            val showControlsLayer = (controlsVisible || isSeekingNow) && activeHud == GestureHudType.None

            AnimatedVisibility(
                visible = showControlsLayer,
                enter = fadeIn(tween(170)),
                exit = fadeOut(tween(190)),
                modifier = Modifier.fillMaxSize()
            ) {
                ActiveControlsHud(
                    state = state,
                    isFullscreen = isFullscreen,
                    hasEpisodes = hasEpisodes,
                    hasServers = hasServers,
                    glassContainer = glassContainer,
                    hideChromeForSeek = isSeekingNow,
                    slideSeeking = slideSeeking,
                    slideTargetMs = slideSeekTargetMs,
                    onBackClick = onBackClick,
                    onTogglePlayPause = {
                        controlsInteractionToken++
                        onTogglePlayPause()
                    },
                    onSeekTo = { target ->
                        controlsInteractionToken++
                        onSeekTo(target)
                    },
                    onScrubStateChanged = { scrubbing ->
                        isScrubbing = scrubbing
                        if (!scrubbing) controlsInteractionToken++
                    },
                    onToggleFullscreen = {
                        controlsInteractionToken++
                        onToggleFullscreen()
                    },
                    onToggleLock = {
                        controlsInteractionToken++
                        onToggleLock()
                    },
                    onCycleResizeMode = {
                        controlsInteractionToken++
                        onCycleResizeMode()
                    },
                    onOpenSettings = {
                        controlsInteractionToken++
                        onOpenSettings()
                    },
                    onOpenEpisodes = {
                        controlsInteractionToken++
                        onOpenEpisodes()
                    },
                    onOpenServers = {
                        controlsInteractionToken++
                        onOpenServers()
                    },
                    onEnterPip = onEnterPip
                )
            }

            // AniSkip floating skip pill (OP / ED / Recap)
            val activeSkipSegment = remember(state.skipSegments, state.currentPositionMs) {
                state.skipSegments.firstOrNull { seg ->
                    state.currentPositionMs in seg.startMs until seg.endMs
                }
            }
            AnimatedVisibility(
                visible = activeSkipSegment != null && !slideSeeking && activeHud == GestureHudType.None,
                enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.92f, animationSpec = tween(180)),
                exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.92f, animationSpec = tween(150)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .then(
                        if (isFullscreen) {
                            Modifier
                                .navigationBarsPadding()
                                .padding(end = 22.dp, bottom = 78.dp)
                        } else {
                            Modifier.padding(end = 12.dp, bottom = 46.dp)
                        }
                    )
            ) {
                if (activeSkipSegment != null) {
                    glassContainer(
                        Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                controlsInteractionToken++
                                onSeekTo(activeSkipSegment.endMs)
                            }
                            .testTag("player_aniskip_button"),
                        RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                imageVector = PlayerIcons.SkipNext,
                                contentDescription = activeSkipSegment.label,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = activeSkipSegment.label,
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Thin edge progress line when portrait controls are hidden
            AnimatedVisibility(
                visible = !isFullscreen && !showControlsLayer,
                enter = fadeIn(tween(160)),
                exit = fadeOut(tween(120)),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                PortraitEdgeProgressBar(
                    positionMs = state.currentPositionMs,
                    bufferedMs = state.bufferedPositionMs,
                    durationMs = state.durationMs
                )
            }

            // Unified steady centered Pure-White M3 LoadingIndicator whenever buffering (stays visible even if controls hide)
            AnimatedVisibility(
                visible = state.isBuffering && !slideSeeking && activeHud == GestureHudType.None,
                enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.85f, animationSpec = tween(150)),
                exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.85f, animationSpec = tween(150)),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SnoraLoadingIndicator(
                        modifier = Modifier.size(44.dp),
                        color = Color.White
                    )
                    val msg = state.bufferingMessage
                    if (!msg.isNullOrBlank()) {
                        Text(
                            text = msg,
                            color = Color.White.copy(alpha = 0.90f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        // Double-tap seek ripple animation
        AnimatedVisibility(
            visible = doubleTapSeekDeltaSec != 0 && !hasMenuOpen,
            enter = fadeIn(tween(130)),
            exit = fadeOut(tween(170)),
            modifier = Modifier.fillMaxSize()
        ) {
            YouTubeSeekRippleOverlay(
                seekSeconds = doubleTapSeekDeltaSec,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Horizontal slide-seek indicator
        AnimatedVisibility(
            visible = slideSeeking && !hasMenuOpen,
            enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.92f, animationSpec = tween(120)),
            exit = fadeOut(tween(140)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            SlideSeekFloatingOverlay(
                targetMs = slideSeekTargetMs,
                deltaMs = slideSeekDeltaMs,
                durationMs = state.durationMs
            )
        }

        // Top-center frosted Gesture HUD (Brightness / Volume + Audio Boost)
        AnimatedVisibility(
            visible = activeHud != GestureHudType.None && !hasMenuOpen,
            enter = fadeIn(tween(140)) + slideInVertically(tween(140)) { -it / 2 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(160)) { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .then(
                    if (isFullscreen) {
                        Modifier
                            .statusBarsPadding()
                            .padding(top = 14.dp)
                    } else {
                        Modifier.padding(top = 10.dp)
                    }
                )
        ) {
            when (activeHud) {
                GestureHudType.Brightness -> TopCenterBrightnessHud(
                    fraction = hudValue,
                    glassContainer = glassContainer
                )

                GestureHudType.Volume -> TopCenterVolumeHud(
                    fraction = hudValue,
                    glassContainer = glassContainer
                )

                GestureHudType.None -> Unit
            }
        }

        // Frosted Unlock pill
        AnimatedVisibility(
            visible = isLocked && unlockPillVisible && !hasMenuOpen,
            enter = fadeIn(tween(160)) + slideInVertically(tween(160)) { it / 2 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { it / 2 },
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
    statusMessage: String?,
    isFullscreen: Boolean,
    mediaType: String?,
    glassContainer: PlayerGlassContainer,
    onBackClick: () -> Unit,
    onStartPlayback: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val startMediaIcon = remember(mediaType) {
        val norm = mediaType.orEmpty().lowercase()
        when {
            norm.contains("anime") -> PlayerIcons.Anime
            norm.contains("live") || norm.contains("channel") -> PlayerIcons.Live
            norm.contains("tv") || norm.contains("series") || norm.contains("show") || norm.contains("drama") -> PlayerIcons.Tv
            norm.contains("movie") || norm.contains("film") -> PlayerIcons.Movie
            else -> PlayerIcons.Play
        }
    }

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
            }
        }

        AnimatedContent(
            targetState = when {
                isSearchingStreams -> 0
                !isPrepared -> 1
                else -> 2
            },
            transitionSpec = {
                (fadeIn(tween(180)) + scaleIn(initialScale = 0.92f, animationSpec = tween(180))) togetherWith
                    (fadeOut(tween(130)) + scaleOut(targetScale = 0.92f, animationSpec = tween(130)))
            },
            modifier = Modifier.align(Alignment.Center),
            label = "prebuffer_stage"
        ) { stage ->
            when (stage) {
                0 -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SnoraLoadingIndicator(
                            modifier = Modifier.size(44.dp),
                            color = Color.White
                        )
                        Text(
                            text = statusMessage ?: "Finding stream servers...",
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                1 -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SnoraLoadingIndicator(
                            modifier = Modifier.size(44.dp),
                            color = Color.White
                        )
                        Text(
                            text = statusMessage ?: "Buffering video...",
                            color = Color.White.copy(alpha = 0.88f),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                else -> {
                    glassContainer(
                        Modifier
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
                            Icon(
                                imageVector = startMediaIcon,
                                contentDescription = "Start playing",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )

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
    hideChromeForSeek: Boolean,
    slideSeeking: Boolean,
    slideTargetMs: Long,
    onBackClick: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onScrubStateChanged: (Boolean) -> Unit,
    onToggleFullscreen: () -> Unit,
    onToggleLock: () -> Unit,
    onCycleResizeMode: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenEpisodes: () -> Unit,
    onOpenServers: () -> Unit,
    onEnterPip: (() -> Unit)? = null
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

    val headerTitle = remember(state.activeSource) {
        val rawTitle = state.activeSource?.title?.trim().orEmpty()
        val rawEp = state.activeSource?.episodeLabel?.trim().orEmpty()
        val hasRealEp = rawEp.isNotBlank() &&
            !rawEp.equals("Movie", ignoreCase = true) &&
            !rawEp.equals("Offline", ignoreCase = true) &&
            !rawEp.equals("Local File", ignoreCase = true)
        if (hasRealEp) rawEp else rawTitle
    }

    val chromeAlpha by animateFloatAsState(
        targetValue = if (hideChromeForSeek) 0f else 1f,
        animationSpec = tween(140),
        label = "hud_chrome_alpha"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Black.copy(alpha = if (hideChromeForSeek) 0.12f else 0.68f),
                        0.32f to Color.Black.copy(alpha = if (hideChromeForSeek) 0.04f else 0.14f),
                        0.68f to Color.Black.copy(alpha = if (hideChromeForSeek) 0.04f else 0.14f),
                        1.0f to Color.Black.copy(alpha = 0.78f)
                    )
                )
            )
    ) {
        val minDim = minOf(maxWidth, maxHeight)
        val topIconSize = (minDim * 0.085f).coerceIn(21.dp, 26.dp)
        val playIconSize = (minDim * 0.21f).coerceIn(44.dp, 68.dp)
        val landscapeBarWidth = (maxWidth * 0.88f).coerceIn(280.dp, 860.dp)

        // Top Bar
        if (!hideChromeForSeek) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .graphicsLayer { alpha = chromeAlpha }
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
                    val epMeta = state.activeSource?.episodeLabel?.trim().orEmpty().takeIf {
                        it.isNotBlank() &&
                            !it.equals("Movie", ignoreCase = true) &&
                            !it.equals("Offline", ignoreCase = true) &&
                            !it.equals("Local File", ignoreCase = true)
                    }.orEmpty()
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp)
                    ) {
                        Text(
                            text = state.activeSource?.title.orEmpty(),
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (epMeta.isNotBlank()) {
                            Text(
                                text = epMeta,
                                color = Color.White.copy(alpha = 0.78f),
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (onEnterPip != null) {
                        IconButton(
                            onClick = onEnterPip,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("player_pip_button")
                        ) {
                            Icon(
                                imageVector = PlayerIcons.PictureInPicture,
                                contentDescription = "Picture-in-Picture",
                                tint = Color.White,
                                modifier = Modifier.size((topIconSize.value * 0.88f).dp)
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
                    Text(
                        text = headerTitle,
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp)
                    )

                    if (onEnterPip != null) {
                        IconButton(
                            onClick = onEnterPip,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("player_pip_button")
                        ) {
                            Icon(
                                imageVector = PlayerIcons.PictureInPicture,
                                contentDescription = "Picture-in-Picture",
                                tint = Color.White,
                                modifier = Modifier.size((topIconSize.value * 0.88f).dp)
                            )
                        }
                    }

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
        }

        // Centered Play / Pause / Replay control (spinner handled cleanly above so controls fade never flickers it)
        if (!hideChromeForSeek && !state.isBuffering) {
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
                state.hasEnded -> 1
                state.isPlaying -> 2
                else -> 3
            }

            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(82.dp)
                    .graphicsLayer {
                        scaleX = playScale
                        scaleY = playScale
                        alpha = chromeAlpha
                    }
                    .clickable(
                        interactionSource = playInteraction,
                        indication = ripple(
                            bounded = false,
                            radius = 42.dp,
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
                        skipSegments = state.skipSegments,
                        chapters = state.chapters,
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

                if (!hideChromeForSeek) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = chromeAlpha },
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
            }
        } else {
            // Portrait bottom HUD: timers + fullscreen close to bottom border, thin seekbar flush along boundary
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(start = 12.dp, end = 2.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(
                                SpanStyle(
                                    color = Color.White.copy(alpha = 0.96f),
                                    fontWeight = FontWeight.SemiBold
                                )
                            ) {
                                append(formatDurationMs(displayPos))
                            }
                            withStyle(
                                SpanStyle(
                                    color = Color.White.copy(alpha = 0.68f),
                                    fontWeight = FontWeight.Medium
                                )
                            ) {
                                append(" / ")
                                append(formatDurationMs(duration))
                            }
                        },
                        fontSize = 11.5.sp
                    )

                    Spacer(modifier = Modifier.weight(1f))

                    if (!hideChromeForSeek) {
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
                                modifier = Modifier.size((topIconSize.value * 0.90f).dp)
                            )
                        }
                    }
                }

                SleekSeekBar(
                    positionMs = displayPos,
                    bufferedMs = state.bufferedPositionMs,
                    durationMs = duration,
                    flushBottom = true,
                    skipSegments = state.skipSegments,
                    chapters = state.chapters,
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
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                )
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