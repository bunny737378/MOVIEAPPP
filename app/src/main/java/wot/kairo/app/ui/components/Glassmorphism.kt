package wot.kairo.app.ui.components

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import wot.kairo.app.ui.theme.AppColors

@Stable
data class RootGlassContext(
    val glassState: GlassBlurState,
    val blurRadiusDp: Float
)

val LocalRootGlassContext = staticCompositionLocalOf<RootGlassContext?> { null }

@Stable
class GlassBlurState(
    val sourceLayer: GraphicsLayer
) {
    var sourceRootPos: Offset by mutableStateOf(Offset.Zero)
    var sourceSize: IntSize by mutableStateOf(IntSize.Zero)
    internal var isRecording: Boolean = false
}

@Composable
fun rememberGlassBlurState(): GlassBlurState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBlurState(layer) }
}

/**
 * Records the live rendered content of a scrollable screen into [state.sourceLayer]
 * so sibling [GlassBackdropBox] surfaces can sample, crop, and genuinely blur
 * the exact pixels passing behind them in real time.
 *
 * IMPORTANT: Put opaque backgrounds INSIDE this modifier so empty spaces don't
 * record as alpha=0 transparent gaps.
 */
fun Modifier.glassBlurSource(state: GlassBlurState): Modifier =
    this
        .onGloballyPositioned { coords ->
            if (coords.isAttached) {
                state.sourceRootPos = coords.positionInRoot()
                state.sourceSize = coords.size
            }
        }
        .drawWithContent {
            state.isRecording = true
            try {
                state.sourceLayer.record {
                    this@drawWithContent.drawContent()
                }
            } finally {
                state.isRecording = false
            }
            drawLayer(state.sourceLayer)
        }

/**
 * Real-time Glassmorphism (Frosted Backdrop Blur) surface:
 * - Samples the exact region behind itself from [glassState.sourceLayer]
 * - Applies GPU RenderEffect [BlurEffect] (API 31+) with [TileMode.Clamp] directly
 *   on the sampling Canvas graphicsLayer so RenderEffect persists reliably across animations.
 * - Minimum blur clamped at 7dp.
 */
@Composable
fun GlassBackdropBox(
    glassState: GlassBlurState,
    blurRadiusDp: Float,
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    tintColor: Color = Color.Unspecified,
    borderColor: Color? = null,
    borderWidth: Dp = 0.6.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    var overlayRootPos by remember { mutableStateOf(Offset.Zero) }
    var hasOverlayPos by remember { mutableStateOf(false) }

    val safeBlur = blurRadiusDp.coerceIn(7f, 35f)
    val blurPx = remember(safeBlur, density) { with(density) { safeBlur.dp.toPx() } }
    val supportsGpuBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val resolvedTint = if (tintColor == Color.Unspecified) {
        AppColors.NavBarBg.copy(alpha = 0.62f)
    } else {
        tintColor
    }

    val baseMod = modifier
        .clip(shape)
        .onGloballyPositioned { coords ->
            if (coords.isAttached) {
                overlayRootPos = coords.positionInRoot()
                hasOverlayPos = true
            }
        }

    val styledMod = if (borderColor != null) {
        baseMod.drawWithContent {
            drawContent()
            val strokePx = borderWidth.toPx()
            val outline = shape.createOutline(size, layoutDirection, this)
            drawOutline(outline = outline, color = borderColor, style = Stroke(width = strokePx))
        }
    } else {
        baseMod
    }

    Box(modifier = styledMod) {
        if (supportsGpuBlur &&
            !glassState.isRecording &&
            glassState.sourceSize.width > 0 &&
            glassState.sourceSize.height > 0
        ) {
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        clip = true
                        if (blurPx > 0.5f) {
                            renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
                        }
                    }
            ) {
                if (glassState.isRecording || !hasOverlayPos) return@Canvas
                val srcPos = glassState.sourceRootPos
                val dx = srcPos.x - overlayRootPos.x
                val dy = srcPos.y - overlayRootPos.y
                runCatching {
                    translate(left = dx, top = dy) {
                        drawLayer(glassState.sourceLayer)
                    }
                }
            }
        }

        // Frosted tint (clean translucent fill, no milky white wash)
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    if (supportsGpuBlur) resolvedTint
                    else resolvedTint.copy(alpha = (resolvedTint.alpha + 0.24f).coerceAtMost(0.92f))
                )
        )

        Box {
            content()
        }
    }
}

/**
 * Software StackBlur for static Bitmap previews (e.g. Blur Settings preview box on API < 31).
 */
fun fastStackBlurBitmap(source: Bitmap, radius: Int): Bitmap {
    val r = radius.coerceIn(1, 35)
    val w = source.width
    val h = source.height
    if (w <= 0 || h <= 0) return source
    val bitmap = source.copy(Bitmap.Config.ARGB_8888, true)
    val pix = IntArray(w * h)
    bitmap.getPixels(pix, 0, w, 0, 0, w, h)

    val wm = w - 1
    val hm = h - 1
    val wh = w * h
    val div = r + r + 1

    val rArr = IntArray(wh)
    val gArr = IntArray(wh)
    val bArr = IntArray(wh)
    val vmin = IntArray(maxOf(w, h))

    var divSum = (div + 1) shr 1
    divSum *= divSum
    val dv = IntArray(256 * divSum)
    for (i in dv.indices) dv[i] = i / divSum

    var yw = 0
    var yi = 0
    val stack = Array(div) { IntArray(3) }
    val r1 = r + 1

    for (y in 0 until h) {
        var rInSum = 0
        var gInSum = 0
        var bInSum = 0
        var rOutSum = 0
        var gOutSum = 0
        var bOutSum = 0
        var rSum = 0
        var gSum = 0
        var bSum = 0

        for (i in -r..r) {
            val p = pix[yi + minOf(wm, maxOf(i, 0))]
            val sir = stack[i + r]
            sir[0] = (p and 0xff0000) shr 16
            sir[1] = (p and 0x00ff00) shr 8
            sir[2] = p and 0x0000ff
            val rbs = r1 - kotlin.math.abs(i)
            rSum += sir[0] * rbs
            gSum += sir[1] * rbs
            bSum += sir[2] * rbs
            if (i > 0) {
                rInSum += sir[0]
                gInSum += sir[1]
                bInSum += sir[2]
            } else {
                rOutSum += sir[0]
                gOutSum += sir[1]
                bOutSum += sir[2]
            }
        }
        var stackPointer = r
        for (x in 0 until w) {
            rArr[yi] = dv[rSum]
            gArr[yi] = dv[gSum]
            bArr[yi] = dv[bSum]

            rSum -= rOutSum
            gSum -= gOutSum
            bSum -= bOutSum

            val stackStart = stackPointer - r + div
            var sir = stack[stackStart % div]

            rOutSum -= sir[0]
            gOutSum -= sir[1]
            bOutSum -= sir[2]

            if (y == 0) {
                vmin[x] = minOf(x + r + 1, wm)
            }
            val p = pix[yw + vmin[x]]
            sir[0] = (p and 0xff0000) shr 16
            sir[1] = (p and 0x00ff00) shr 8
            sir[2] = p and 0x0000ff

            rInSum += sir[0]
            gInSum += sir[1]
            bInSum += sir[2]

            rSum += rInSum
            gSum += gInSum
            bSum += bInSum

            stackPointer = (stackPointer + 1) % div
            sir = stack[stackPointer % div]

            rOutSum += sir[0]
            gOutSum += sir[1]
            bOutSum += sir[2]

            rInSum -= sir[0]
            gInSum -= sir[1]
            bInSum -= sir[2]

            yi++
        }
        yw += w
    }

    for (x in 0 until w) {
        var rInSum = 0
        var gInSum = 0
        var bInSum = 0
        var rOutSum = 0
        var gOutSum = 0
        var bOutSum = 0
        var rSum = 0
        var gSum = 0
        var bSum = 0
        var yp = -r * w

        for (i in -r..r) {
            yi = maxOf(0, yp) + x
            val sir = stack[i + r]
            sir[0] = rArr[yi]
            sir[1] = gArr[yi]
            sir[2] = bArr[yi]
            val rbs = r1 - kotlin.math.abs(i)
            rSum += rArr[yi] * rbs
            gSum += gArr[yi] * rbs
            bSum += bArr[yi] * rbs
            if (i > 0) {
                rInSum += sir[0]
                gInSum += sir[1]
                bInSum += sir[2]
            } else {
                rOutSum += sir[0]
                gOutSum += sir[1]
                bOutSum += sir[2]
            }
            if (i < hm) {
                yp += w
            }
        }
        yi = x
        var stackPointer = r
        for (y in 0 until h) {
            pix[yi] = (0xff shl 24) or (dv[rSum] shl 16) or (dv[gSum] shl 8) or dv[bSum]

            rSum -= rOutSum
            gSum -= gOutSum
            bSum -= bOutSum

            val stackStart = stackPointer - r + div
            var sir = stack[stackStart % div]

            rOutSum -= sir[0]
            gOutSum -= sir[1]
            bOutSum -= sir[2]

            if (x == 0) {
                vmin[y] = minOf(y + r1, hm) * w
            }
            val p = x + vmin[y]
            sir[0] = rArr[p]
            sir[1] = gArr[p]
            sir[2] = bArr[p]

            rInSum += sir[0]
            gInSum += sir[1]
            bInSum += sir[2]

            rSum += rInSum
            gSum += gInSum
            bSum += bInSum

            stackPointer = (stackPointer + 1) % div
            sir = stack[stackPointer]

            rOutSum += sir[0]
            gOutSum += sir[1]
            bOutSum += sir[2]

            rInSum -= sir[0]
            gInSum -= sir[1]
            bInSum -= sir[2]

            yi += w
        }
    }

    bitmap.setPixels(pix, 0, w, 0, 0, w, h)
    return bitmap
}

/**
 * Applies a subtle left/right alpha edge fade for horizontal scroll rows and pill clusters.
 */
fun Modifier.horizontalScrollEdgeFade(
    fadeWidthFraction: Float = 0.08f,
    fadeStart: Boolean = true,
    fadeEnd: Boolean = true
): Modifier {
    if (!fadeStart && !fadeEnd) return this
    val stop = fadeWidthFraction.coerceIn(0.02f, 0.25f)
    return this
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            if (size.width > 0f) {
                val startColor = if (fadeStart) Color.Transparent else Color.Black
                val endColor = if (fadeEnd) Color.Transparent else Color.Black
                drawRect(
                    brush = Brush.horizontalGradient(
                        0.0f to startColor,
                        stop to Color.Black,
                        (1f - stop) to Color.Black,
                        1.0f to endColor,
                        startX = 0f,
                        endX = size.width
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
        }
}
