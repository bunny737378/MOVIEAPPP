package com.xtsream.player.ui

import android.graphics.Color as AndroidColor
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.Surface
import android.view.TextureView
import android.view.View
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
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
    isFullscreen: Boolean = false,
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
    val activeBottomDp = if (isFullscreen) subtitleStyle.landscapeBottomDp else subtitleStyle.portraitBottomDp
    val activeHorizontalOffsetDp = if (isFullscreen) {
        subtitleStyle.landscapeHorizontalOffsetDp
    } else {
        subtitleStyle.portraitHorizontalOffsetDp
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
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
                        clipChildren = true
                        clipToPadding = true
                        clipToOutline = true
                        findViewById<View>(androidx.media3.ui.R.id.exo_content_frame)?.let { frame ->
                            if (frame is android.view.ViewGroup) {
                                frame.clipChildren = true
                                frame.clipToPadding = true
                            }
                            frame.clipToOutline = true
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
                    view.clipToOutline = true
                    view.clipChildren = true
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
                        setBottomPaddingFraction((activeBottomDp / 240f).coerceIn(0.02f, 0.30f))
                        translationX = activeHorizontalOffsetDp * resources.displayMetrics.density
                    }
                    view.keepScreenOn = isPlaying
                },
                onRelease = { view ->
                    view.keepScreenOn = false
                    view.player = null
                },
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
            )
        } else {
            AndroidView(
                factory = { ctx ->
                    var currentSurface: Surface? = null
                    TextureView(ctx).apply {
                        isOpaque = true
                        clipToOutline = true
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(
                                surfaceTexture: SurfaceTexture,
                                width: Int,
                                height: Int
                            ) {
                                val s = Surface(surfaceTexture)
                                currentSurface = s
                                onAttachFfmpegSurface(s)
                                onFfmpegSurfaceChanged(width, height)
                            }

                            override fun onSurfaceTextureSizeChanged(
                                surfaceTexture: SurfaceTexture,
                                width: Int,
                                height: Int
                            ) {
                                onFfmpegSurfaceChanged(width, height)
                            }

                            override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                                currentSurface?.let {
                                    onDetachFfmpegSurface(it)
                                    runCatching { it.release() }
                                }
                                currentSurface = null
                                return true
                            }

                            override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
                        }
                    }
                },
                update = { view ->
                    view.keepScreenOn = isPlaying
                },
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
            )

            if (subtitlesEnabled && ffmpegSubtitleText.isNotBlank()) {
                val composeBg = Color(rawBgRgb).copy(alpha = subtitleStyle.backgroundAlpha.coerceIn(0f, 0.90f))
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 24.dp, end = 24.dp, bottom = activeBottomDp.dp)
                        .offset(x = activeHorizontalOffsetDp.dp)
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
