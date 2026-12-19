package wot.kairo.player.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import wot.kairo.player.engine.XtreamPlayerEngine
import wot.kairo.player.model.PlayerEpisodeEntry
import wot.kairo.player.model.PlayerServerEntry
import wot.kairo.player.model.PlayerSubtitleStyle

internal enum class ActivePlayerDrawer {
    None,
    Adjust,
    Episodes,
    Servers
}

@Composable
fun XtreamVideoPlayer(
    engine: XtreamPlayerEngine,
    isFullscreen: Boolean,
    episodes: List<PlayerEpisodeEntry>,
    servers: List<PlayerServerEntry>,
    glassContainer: PlayerGlassContainer,
    subtitleStyle: PlayerSubtitleStyle = PlayerSubtitleStyle(),
    audioServerFilter: String? = null,
    onAudioServerFilterChange: (String?) -> Unit = {},
    isPortraitMenuOpen: Boolean = false,
    isInPictureInPicture: Boolean = false,
    surfaceModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
    onFullscreenChange: (Boolean) -> Unit,
    onPortraitBack: () -> Unit,
    onOpenPortraitMenu: () -> Unit = {},
    onSelectEpisode: (PlayerEpisodeEntry) -> Unit,
    onSelectServer: (String) -> Unit,
    onEnterPip: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    val state by engine.uiState.collectAsState()
    var activeDrawer by remember { mutableStateOf(ActivePlayerDrawer.None) }
    var isLocked by remember { mutableStateOf(false) }
    var wasPlayingBeforeMenu by remember { mutableStateOf(false) }

    val anyOverlayOpen = !isInPictureInPicture &&
        ((isFullscreen && activeDrawer != ActivePlayerDrawer.None) || isPortraitMenuOpen)
    LaunchedEffect(anyOverlayOpen) {
        if (anyOverlayOpen) {
            if (state.isPlaying) {
                wasPlayingBeforeMenu = true
                engine.pause()
            }
        } else if (wasPlayingBeforeMenu) {
            wasPlayingBeforeMenu = false
            engine.playIfPrepared()
        }
    }

    LaunchedEffect(isFullscreen, isInPictureInPicture) {
        if (!isFullscreen || isInPictureInPicture) {
            isLocked = false
            activeDrawer = ActivePlayerDrawer.None
        }
    }

    DisposableEffect(isFullscreen, activity, view) {
        if (activity != null) {
            val controller = WindowCompat.getInsetsController(activity.window, view)
            if (isFullscreen) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose { }
    }

    DisposableEffect(activity, view) {
        onDispose {
            if (activity != null) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                val lp = activity.window.attributes
                if (lp.screenBrightness >= 0f) {
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    activity.window.attributes = lp
                }
                WindowCompat.getInsetsController(activity.window, view)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    BackHandler(enabled = activeDrawer != ActivePlayerDrawer.None || isFullscreen) {
        when {
            activeDrawer != ActivePlayerDrawer.None -> activeDrawer = ActivePlayerDrawer.None
            isLocked -> isLocked = false
            isFullscreen -> onFullscreenChange(false)
        }
    }

    val initialBrightness = remember(activity) {
        val current = activity?.window?.attributes?.screenBrightness ?: -1f
        if (current in 0.01f..1.0f) current else 0.5f
    }
    val initialVolume = remember(audioManager, state.audioBoostFraction) {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val sysFrac = (curVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f)
        if (sysFrac >= 0.99f && state.audioBoostFraction > 0.01f) {
            1f + state.audioBoostFraction
        } else {
            sysFrac
        }
    }

    // Do NOT clipToBounds on the root Box so the flush-bottom portrait seekbar thumb can straddle into MetaScreen
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        PlayerSurface(
            exoPlayer = engine.exoPlayer,
            backendMode = state.backendMode,
            resizeMode = state.resizeMode,
            subtitleStyle = subtitleStyle,
            isFullscreen = isFullscreen,
            subtitlesEnabled = state.subtitlesEnabled,
            selectedSubtitleTrackId = state.selectedSubtitleTrackId,
            subtitleDelayMs = state.subtitleDelayMs,
            currentPositionMs = state.currentPositionMs,
            subtitleCues = state.subtitleCues,
            media3SubtitleText = state.activeMedia3Cues,
            ffmpegSubtitleText = state.activeFfmpegSubText,
            isPlaying = state.isPlaying,
            onAttachFfmpegSurface = engine::attachFfmpegSurface,
            onFfmpegSurfaceChanged = engine::onFfmpegSurfaceChanged,
            onDetachFfmpegSurface = engine::detachFfmpegSurface,
            modifier = surfaceModifier
                .fillMaxSize()
                .clipToBounds()
        )

        if (!isInPictureInPicture) {
            PlayerInteractiveLayer(
                state = state,
                isFullscreen = isFullscreen,
                isLocked = isLocked,
                hasMenuOpen = activeDrawer != ActivePlayerDrawer.None || isPortraitMenuOpen,
                hasEpisodes = episodes.isNotEmpty(),
                hasServers = servers.isNotEmpty(),
                glassContainer = glassContainer,
                initialBrightness = initialBrightness,
                initialVolumeFraction = initialVolume,
                onBrightnessChange = { level ->
                    activity?.let { act ->
                        val lp = act.window.attributes
                        lp.screenBrightness = level.coerceIn(0.05f, 1.0f)
                        act.window.attributes = lp
                    }
                },
                onVolumeChange = { totalFrac ->
                    val clamped = totalFrac.coerceIn(0f, 2f)
                    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    if (clamped <= 1f) {
                        val target = kotlin.math.round(clamped * maxVol).toInt().coerceIn(0, maxVol)
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                        engine.setAudioBoost(0f)
                    } else {
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol, 0)
                        engine.setAudioBoost((clamped - 1f).coerceIn(0f, 1f))
                    }
                },
                onBackClick = {
                    if (isFullscreen) {
                        onFullscreenChange(false)
                    } else {
                        onPortraitBack()
                    }
                },
                onStartPlayback = { engine.startPlayback() },
                onTogglePlayPause = { engine.togglePlayPause() },
                onSeekTo = { pos -> engine.seekTo(pos) },
                onSeekBy = { delta -> engine.seekBy(delta) },
                onRetry = { engine.retry() },
                onToggleFullscreen = { onFullscreenChange(!isFullscreen) },
                onToggleLock = { isLocked = !isLocked },
                onCycleResizeMode = { engine.cycleResizeMode() },
                onOpenSettings = {
                    if (isFullscreen) {
                        activeDrawer = ActivePlayerDrawer.Adjust
                    } else {
                        onOpenPortraitMenu()
                    }
                },
                onOpenEpisodes = { activeDrawer = ActivePlayerDrawer.Episodes },
                onOpenServers = { activeDrawer = ActivePlayerDrawer.Servers },
                onEnterPip = onEnterPip
            )

            // Landscape Drawer Scrim
            AnimatedVisibility(
                visible = isFullscreen && activeDrawer != ActivePlayerDrawer.None,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(160)),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.36f))
                )
            }

            AnimatedVisibility(
                visible = isFullscreen && activeDrawer == ActivePlayerDrawer.Adjust,
                enter = slideInHorizontally(tween(210)) { it } + fadeIn(tween(170)),
                exit = slideOutHorizontally(tween(180)) { it } + fadeOut(tween(140)),
                modifier = Modifier.fillMaxSize()
            ) {
                PlayerLandscapeAdjustDrawer(
                    state = state,
                    glassContainer = glassContainer,
                    onSelectVideoTrack = { engine.selectVideoTrack(it) },
                    onSelectAudioTrack = { engine.selectAudioTrack(it) },
                    onSelectSubtitleTrack = { engine.selectSubtitleTrack(it) },
                    onShiftSubtitleDelay = { engine.shiftSubtitleDelay(it) },
                    onSetSubtitleDelay = { engine.setSubtitleDelayMs(it) },
                    onImportSubtitle = { engine.importExternalSubtitle(it) },
                    onSelectSpeed = { engine.setPlaybackSpeed(it) },
                    onSelectChapter = { engine.selectChapter(it) },
                    onDismiss = { activeDrawer = ActivePlayerDrawer.None }
                )
            }

            AnimatedVisibility(
                visible = isFullscreen && activeDrawer == ActivePlayerDrawer.Episodes,
                enter = slideInHorizontally(tween(210)) { it } + fadeIn(tween(170)),
                exit = slideOutHorizontally(tween(180)) { it } + fadeOut(tween(140)),
                modifier = Modifier.fillMaxSize()
            ) {
                PlayerLandscapeEpisodesDrawer(
                    episodes = episodes,
                    glassContainer = glassContainer,
                    onSelectEpisode = onSelectEpisode,
                    onDismiss = { activeDrawer = ActivePlayerDrawer.None }
                )
            }

            AnimatedVisibility(
                visible = isFullscreen && activeDrawer == ActivePlayerDrawer.Servers,
                enter = slideInHorizontally(tween(210)) { it } + fadeIn(tween(170)),
                exit = slideOutHorizontally(tween(180)) { it } + fadeOut(tween(140)),
                modifier = Modifier.fillMaxSize()
            ) {
                PlayerLandscapeServersDrawer(
                    servers = servers,
                    audioFilter = audioServerFilter,
                    onAudioFilterChange = onAudioServerFilterChange,
                    glassContainer = glassContainer,
                    onSelectServer = onSelectServer,
                    onDismiss = { activeDrawer = ActivePlayerDrawer.None }
                )
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
