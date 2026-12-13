package com.xtsream.player.ui

import android.graphics.Color as AndroidColor
import android.graphics.Typeface
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.xtsream.player.R
import com.xtsream.player.model.PlayerBackendMode
import com.xtsream.player.model.PlayerResizeMode
import com.xtsream.player.model.PlayerSubtitleStyle
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
@Composable
internal fun PlayerSurface(
    exoPlayer: ExoPlayer,
    backendMode: PlayerBackendMode,
    resizeMode: PlayerResizeMode,
    subtitleStyle: PlayerSubtitleStyle,
    subtitlesEnabled: Boolean,
    ffmpegSubtitleText: String,
    isPlaying: Boolean,
    onAttachFfmpegSurface: (Surface) -> Unit,
    onFfmpegSurfaceChanged: (Int, Int) -> Unit,
    onDetachFfmpegSurface: (Surface) -> Unit,
    modifier: Modifier = Modifier
) {
    val media3Resize = when (resizeMode) {
        PlayerResizeMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        PlayerResizeMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        PlayerResizeMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    }

    val textArgb = subtitleStyle.textColorArgb.toInt()
    val bgAlphaInt = (subtitleStyle.backgroundAlpha.coerceIn(0f, 0.90f) * 255f).roundToInt()
    val rawBgRgb = subtitleStyle.backgroundColorArgb.toInt() and 0x00FFFFFF
    val bgArgb = if (bgAlphaInt <= 2) AndroidColor.TRANSPARENT else (bgAlphaInt shl 24) or rawBgRgb
    val edgeType = if (subtitleStyle.edgeShadow) CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW else CaptionStyleCompat.EDGE_TYPE_NONE
    val typeface = if (subtitleStyle.bold) Typeface.DEFAULT_BOLD else Typeface.SANS_SERIF

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        if (backendMode == PlayerBackendMode.MEDIA3_EXO) {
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
                    view.subtitleView?.apply {
                        setApplyEmbeddedStyles(!subtitleStyle.bold)
                        setApplyEmbeddedFontSizes(false)
                        setStyle(
                            CaptionStyleCompat(
                                textArgb,
                                bgArgb,
                                AndroidColor.TRANSPARENT,
                                edgeType,
                                AndroidColor.BLACK,
                                typeface
                            )
                        )
                        setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, subtitleStyle.fontSizeSp)
                        setBottomPaddingFraction((subtitleStyle.bottomPaddingDp / 240f).coerceIn(0.03f, 0.25f))
                    }
                    view.keepScreenOn = isPlaying
                },
                onRelease = { view ->
                    view.keepScreenOn = false
                    view.player = null
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                onAttachFfmpegSurface(holder.surface)
                            }

                            override fun surfaceChanged(
                                holder: SurfaceHolder,
                                format: Int,
                                width: Int,
                                height: Int
                            ) {
                                onFfmpegSurfaceChanged(width, height)
                            }

                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                onDetachFfmpegSurface(holder.surface)
                            }
                        })
                    }
                },
                update = { view ->
                    view.keepScreenOn = isPlaying
                },
                modifier = Modifier.fillMaxSize()
            )

            if (subtitlesEnabled && ffmpegSubtitleText.isNotBlank()) {
                val composeBg = Color(rawBgRgb).copy(alpha = subtitleStyle.backgroundAlpha.coerceIn(0f, 0.90f))
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 24.dp, vertical = subtitleStyle.bottomPaddingDp.dp)
                        .then(
                            if (subtitleStyle.backgroundAlpha > 0.02f) {
                                Modifier
                                    .background(composeBg, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
                            } else Modifier
                        )
                ) {
                    Text(
                        text = ffmpegSubtitleText,
                        style = TextStyle(
                            color = Color(textArgb),
                            fontSize = subtitleStyle.fontSizeSp.sp,
                            fontWeight = if (subtitleStyle.bold) FontWeight.Bold else FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            shadow = if (subtitleStyle.edgeShadow) {
                                Shadow(color = Color.Black, blurRadius = 5f)
                            } else null
                        )
                    )
                }
            }
        }
    }
}
