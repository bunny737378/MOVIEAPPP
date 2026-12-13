package com.xtsream.player.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.view.WindowManager
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.xtsream.player.engine.XtreamPlayerEngine
import com.xtsream.player.model.PlayerEpisodeEntry
import com.xtsream.player.model.PlayerServerEntry
import com.xtsream.player.model.PlayerSubtitleStyle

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
    surfaceModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
    onFullscreenChange: (Boolean) -> Unit,
    onPortraitBack: () -> Unit,
    onOpenPortraitMenu: () -> Unit = {},
    onSelectEpisode: (PlayerEpisodeEntry) -> Unit,
    onSelectServer: (String) -> Unit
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

    LaunchedEffect(isFullscreen) {
        if (!isFullscreen) {
            isLocked = false
            activeDrawer = ActivePlayerDrawer.None
        }
    }

    // Apply landscape orientation & transient immersive bars cleanly when entering/exiting fullscreen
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

    // Always restore orientation, system bars, and default screen brightness if player leaves screen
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
    val initialVolume = remember(audioManager) {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        (curVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f)
    }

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
            subtitlesEnabled = state.subtitlesEnabled,
            ffmpegSubtitleText = state.activeFfmpegSubText,
            isPlaying = state.isPlaying,
            onAttachFfmpegSurface = engine::attachFfmpegSurface,
            onFfmpegSurfaceChanged = engine::onFfmpegSurfaceChanged,
            onDetachFfmpegSurface = engine::detachFfmpegSurface,
            modifier = surfaceModifier.fillMaxSize()
        )

        PlayerInteractiveLayer(
            state = state,
            isFullscreen = isFullscreen,
            isLocked = isLocked,
            hasMenuOpen = activeDrawer != ActivePlayerDrawer.None,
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
            onVolumeChange = { frac ->
                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val target = kotlin.math.round(frac.coerceIn(0f, 1f) * maxVol).toInt().coerceIn(0, maxVol)
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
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
            onOpenServers = { activeDrawer = ActivePlayerDrawer.Servers }
        )

        if (isFullscreen) {
            when (activeDrawer) {
                ActivePlayerDrawer.Adjust -> {
                    PlayerLandscapeAdjustDrawer(
                        state = state,
                        glassContainer = glassContainer,
                        onSelectVideoTrack = { engine.selectVideoTrack(it) },
                        onSelectAudioTrack = { engine.selectAudioTrack(it) },
                        onSelectSubtitleTrack = { engine.selectSubtitleTrack(it) },
                        onSelectSpeed = { engine.setPlaybackSpeed(it) },
                        onDismiss = { activeDrawer = ActivePlayerDrawer.None }
                    )
                }

                ActivePlayerDrawer.Episodes -> {
                    PlayerLandscapeEpisodesDrawer(
                        episodes = episodes,
                        glassContainer = glassContainer,
                        onSelectEpisode = onSelectEpisode,
                        onDismiss = { activeDrawer = ActivePlayerDrawer.None }
                    )
                }

                ActivePlayerDrawer.Servers -> {
                    PlayerLandscapeServersDrawer(
                        servers = servers,
                        glassContainer = glassContainer,
                        onSelectServer = onSelectServer,
                        onDismiss = { activeDrawer = ActivePlayerDrawer.None }
                    )
                }

                ActivePlayerDrawer.None -> Unit
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
