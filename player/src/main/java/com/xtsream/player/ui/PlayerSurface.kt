package com.xtsream.player.ui

import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import android.util.TypedValue
import android.view.LayoutInflater
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.xtsream.player.R
import com.xtsream.player.model.PlayerResizeMode

@OptIn(UnstableApi::class)
@Composable
internal fun PlayerSurface(
    exoPlayer: ExoPlayer,
    resizeMode: PlayerResizeMode,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val targetRatio: Float? = when (resizeMode) {
        PlayerResizeMode.RATIO_16_9 -> 16f / 9f
        PlayerResizeMode.RATIO_1_1 -> 1f
        PlayerResizeMode.RATIO_4_3 -> 4f / 3f
        else -> null
    }

    val media3Resize = when (resizeMode) {
        PlayerResizeMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        PlayerResizeMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        PlayerResizeMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        PlayerResizeMode.RATIO_16_9,
        PlayerResizeMode.RATIO_1_1,
        PlayerResizeMode.RATIO_4_3 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        val surfaceModifier = if (targetRatio != null && maxWidth > 0.dp && maxHeight > 0.dp) {
            val containerRatio = maxWidth.value / maxHeight.value
            if (containerRatio > targetRatio) {
                Modifier.size(width = maxHeight * targetRatio, height = maxHeight)
            } else {
                Modifier.size(width = maxWidth, height = maxWidth / targetRatio)
            }
        } else {
            Modifier.fillMaxSize()
        }

        Box(modifier = surfaceModifier) {
            AndroidView(
                factory = { ctx ->
                    val view = LayoutInflater.from(ctx).inflate(
                        R.layout.xtream_player_view,
                        null,
                        false
                    ) as PlayerView
                    view.apply {
                        useController = false
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        setShutterBackgroundColor(AndroidColor.BLACK)
                        subtitleView?.apply {
                            setApplyEmbeddedStyles(true)
                            setApplyEmbeddedFontSizes(true)
                            setStyle(
                                CaptionStyleCompat(
                                    AndroidColor.WHITE,
                                    AndroidColor.argb(120, 12, 12, 16),
                                    AndroidColor.TRANSPARENT,
                                    CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
                                    AndroidColor.BLACK,
                                    Typeface.SANS_SERIF
                                )
                            )
                            setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                        }
                        player = exoPlayer
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) {
                        view.player = exoPlayer
                    }
                    if (view.resizeMode != media3Resize) {
                        view.resizeMode = media3Resize
                    }
                    view.keepScreenOn = isPlaying
                },
                onRelease = { view ->
                    view.keepScreenOn = false
                    view.player = null
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
