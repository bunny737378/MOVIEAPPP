package com.xtsream.app.ui.components

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.xtsream.app.ui.theme.AppColors

@Stable
class GlassBlurState(
    val sourceLayer: GraphicsLayer
) {
    var sourceCoordinates: LayoutCoordinates? by mutableStateOf(null)
    var sourceSize: IntSize by mutableStateOf(IntSize.Zero)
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
 * IMPORTANT: The [GlassBackdropBox] MUST NOT be a descendant of this modifier; it must
 * be a sibling overlaid on top in a parent [Box].
 */
fun Modifier.glassBlurSource(state: GlassBlurState): Modifier =
    this
        .onGloballyPositioned { coords ->
            state.sourceCoordinates = coords
            state.sourceSize = coords.size
        }
        .drawWithContent {
            state.sourceLayer.record {
                this@drawWithContent.drawContent()
            }
            drawLayer(state.sourceLayer)
        }

/**
 * Real-time Glassmorphism (Frosted Backdrop Blur) surface:
 * - Samples the exact region behind itself from [glassState.sourceLayer]
 * - Applies GPU RenderEffect [Modifier.blur] (API 31+) with [BlurredEdgeTreatment.Rectangle]
 * - Adds a refined frosted tint and hairline specular edge
 * - Gracefully degrades on Android < 12 (API < 31) with rich translucent backdrop tint
 */
@Composable
fun GlassBackdropBox(
    glassState: GlassBlurState,
    blurRadiusDp: Float,
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    tintColor: Color = AppColors.NavBarBg.copy(alpha = 0.62f),
    topSpecularColor: Color = Color.White.copy(alpha = 0.14f),
    borderColor: Color? = null,
    borderWidth: Dp = 0.6.dp,
    content: @Composable BoxScope.() -> Unit
) {
    var overlayCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val safeBlur = blurRadiusDp.coerceIn(0f, 35f)
    val supportsGpuBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val baseMod = modifier
        .clip(shape)
        .onGloballyPositioned { overlayCoords = it }

    val styledMod = if (borderColor != null) {
        baseMod.border(borderWidth, borderColor, shape)
    } else {
        baseMod
    }

    Box(modifier = styledMod) {
        if (supportsGpuBlur && safeBlur > 0.5f && glassState.sourceSize != IntSize.Zero) {
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .blur(safeBlur.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
            ) {
                val srcCoords = glassState.sourceCoordinates
                val ovCoords = overlayCoords
                if (srcCoords != null && ovCoords != null && srcCoords.isAttached && ovCoords.isAttached) {
                    val srcPos = srcCoords.positionInRoot()
                    val ovPos = ovCoords.positionInRoot()
                    val dx = srcPos.x - ovPos.x
                    val dy = srcPos.y - ovPos.y
                    runCatching {
                        translate(left = dx, top = dy) {
                            drawLayer(glassState.sourceLayer)
                        }
                    }
                }
            }
        }

        // Frosted dark tint + subtle top specular reflection
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    if (supportsGpuBlur) tintColor
                    else tintColor.copy(alpha = (tintColor.alpha + 0.24f).coerceAtMost(0.92f))
                )
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to topSpecularColor,
                            0.18f to Color.White.copy(alpha = 0.03f),
                            1.0f to Color.Transparent
                        )
                    )
                )
        )

        Box(modifier = Modifier.fillMaxSize()) {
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

            var stackStart = stackPointer - r + div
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
