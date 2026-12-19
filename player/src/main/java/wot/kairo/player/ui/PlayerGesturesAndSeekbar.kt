package wot.kairo.player.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt

import androidx.compose.runtime.rememberUpdatedState

import wot.kairo.player.model.PlayerChapterEntry
import wot.kairo.player.model.PlayerSkipSegment

@Composable
internal fun SleekSeekBar(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    onScrubbingChange: (Boolean) -> Unit,
    onPreviewSeek: (Long, Float, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    flushBottom: Boolean = false,
    skipSegments: List<PlayerSkipSegment> = emptyList(),
    chapters: List<PlayerChapterEntry> = emptyList()
) {
    val accent = MaterialTheme.colorScheme.secondary
    val latestDurationMs by rememberUpdatedState(durationMs)
    val latestOnSeek by rememberUpdatedState(onSeek)
    val latestOnScrubbingChange by rememberUpdatedState(onScrubbingChange)
    val latestOnPreviewSeek by rememberUpdatedState(onPreviewSeek)

    val safeDuration = durationMs.coerceAtLeast(1L)
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var barWidthPx by remember { mutableFloatStateOf(1f) }

    val progressFraction = if (isDragging) {
        dragFraction
    } else {
        (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    }
    val bufferedFraction = (bufferedMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    val trackHeight = if (flushBottom) 2.5.dp else 3.4.dp
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.32f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "seekbar_thumb_scale"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(if (flushBottom) 24.dp else 28.dp)
            .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val dur = latestDurationMs
                    if (dur > 0L) {
                        val frac = (offset.x / barWidthPx).coerceIn(0f, 1f)
                        latestOnSeek((frac * dur).toLong())
                    }
                }
            }
            .pointerInput(Unit) {
                var latestTargetMs = 0L
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        val dur = latestDurationMs.coerceAtLeast(1L)
                        isDragging = true
                        latestOnScrubbingChange(true)
                        val frac = (startOffset.x / barWidthPx).coerceIn(0f, 1f)
                        dragFraction = frac
                        latestTargetMs = (frac * dur).toLong()
                        latestOnPreviewSeek(latestTargetMs, frac, true)
                    },
                    onDragEnd = {
                        val dur = latestDurationMs
                        isDragging = false
                        latestOnScrubbingChange(false)
                        latestOnPreviewSeek(latestTargetMs, dragFraction, false)
                        if (dur > 0L) {
                            latestOnSeek(latestTargetMs)
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                        latestOnScrubbingChange(false)
                        latestOnPreviewSeek(0L, 0f, false)
                    }
                ) { change, _ ->
                    change.consume()
                    val dur = latestDurationMs.coerceAtLeast(1L)
                    val frac = (change.position.x / barWidthPx).coerceIn(0f, 1f)
                    dragFraction = frac
                    latestTargetMs = (frac * dur).toLong()
                    latestOnPreviewSeek(latestTargetMs, frac, true)
                }
            }
            .testTag("player_seek_slider"),
        contentAlignment = if (flushBottom) Alignment.BottomStart else Alignment.CenterStart
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (flushBottom) 24.dp else 28.dp)
        ) {
            val th = trackHeight.toPx()
            val baseThumbRadius = (if (flushBottom) 5.8.dp else 6.2.dp).toPx() * thumbScale
            val thumbY = if (flushBottom) size.height else size.height / 2f
            val topY = if (flushBottom) (size.height - th).coerceAtLeast(0f) else (size.height - th) / 2f
            val corner = if (flushBottom) CornerRadius.Zero else CornerRadius(th / 2f, th / 2f)

            drawRoundRect(
                color = Color.White.copy(alpha = 0.24f),
                topLeft = Offset(0f, topY),
                size = Size(size.width, th),
                cornerRadius = corner
            )
            if (bufferedFraction > 0f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.42f),
                    topLeft = Offset(0f, topY),
                    size = Size(size.width * bufferedFraction, th),
                    cornerRadius = corner
                )
            }
            if (durationMs > 0L && skipSegments.isNotEmpty()) {
                val durF = safeDuration.toFloat()
                skipSegments.forEach { seg ->
                    val sFrac = (seg.startMs.toFloat() / durF).coerceIn(0f, 1f)
                    val eFrac = (seg.endMs.toFloat() / durF).coerceIn(sFrac, 1f)
                    if (eFrac > sFrac) {
                        drawRoundRect(
                            color = Color(0xFFFFD54F).copy(alpha = 0.78f),
                            topLeft = Offset(size.width * sFrac, topY),
                            size = Size(size.width * (eFrac - sFrac), th),
                            cornerRadius = corner
                        )
                    }
                }
            }
            if (progressFraction > 0f) {
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(0f, topY),
                    size = Size(size.width * progressFraction, th),
                    cornerRadius = corner
                )
            }
            if (durationMs > 0L && chapters.size > 1) {
                val durF = safeDuration.toFloat()
                val tickW = 2.dp.toPx()
                chapters.drop(1).forEach { ch ->
                    val cFrac = (ch.startMs.toFloat() / durF).coerceIn(0f, 1f)
                    val x = (size.width * cFrac - tickW / 2f).coerceIn(0f, size.width - tickW)
                    drawRect(
                        color = Color.Black.copy(alpha = 0.72f),
                        topLeft = Offset(x, topY - 0.5.dp.toPx()),
                        size = Size(tickW, th + 1.dp.toPx())
                    )
                }
            }
            val thumbCenterX = (size.width * progressFraction)
                .coerceIn(baseThumbRadius, (size.width - baseThumbRadius).coerceAtLeast(baseThumbRadius))
            if (isDragging) {
                drawCircle(
                    color = accent.copy(alpha = 0.28f),
                    radius = baseThumbRadius * 1.48f,
                    center = Offset(thumbCenterX, thumbY)
                )
            }
            drawCircle(
                color = accent,
                radius = baseThumbRadius,
                center = Offset(thumbCenterX, thumbY)
            )
        }
    }
}

@Composable
internal fun PortraitEdgeProgressBar(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.secondary
    val safeDuration = durationMs.coerceAtLeast(1L)
    val progressFraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val bufferedFraction = (bufferedMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(2.2.dp)
            .testTag("player_portrait_edge_progress")
    ) {
        drawRect(
            color = Color.White.copy(alpha = 0.22f),
            topLeft = Offset.Zero,
            size = size
        )
        if (bufferedFraction > 0f) {
            drawRect(
                color = Color.White.copy(alpha = 0.42f),
                topLeft = Offset.Zero,
                size = Size(size.width * bufferedFraction, size.height)
            )
        }
        if (progressFraction > 0f) {
            drawRect(
                color = accent,
                topLeft = Offset.Zero,
                size = Size(size.width * progressFraction, size.height)
            )
        }
    }
}

@Composable
internal fun YouTubeSeekRippleOverlay(
    seekSeconds: Int,
    modifier: Modifier = Modifier
) {
    if (seekSeconds == 0) return
    val isForward = seekSeconds > 0
    val seconds = kotlin.math.abs(seekSeconds)
    val pulse by rememberInfiniteTransition(label = "snora_seek_pulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(durationMillis = 700)),
        label = "snora_seek_pulse_value"
    )
    val chevron = if (isForward) PlayerIcons.Forward10 else PlayerIcons.Replay10

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = if (isForward) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        val iconSize = (minOf(maxWidth, maxHeight) * 0.12f).coerceIn(32.dp, 48.dp)
        Column(
            modifier = Modifier
                .padding(horizontal = 42.dp)
                .size(112.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(82.dp)) {
                    val radius = 31.dp.toPx()
                    drawCircle(Color.Black.copy(alpha = 0.28f), radius = radius)
                    drawCircle(
                        color = Color(0xFF64A8FF).copy(alpha = (1f - pulse) * 0.82f),
                        radius = radius + 10.dp.toPx() * pulse,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                    )
                }
                Icon(
                    imageVector = chevron,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .size(iconSize)
                        .graphicsLayer {
                            val wave = kotlin.math.sin(pulse * Math.PI).toFloat()
                            val scale = 1f + 0.12f * wave
                            scaleX = scale
                            scaleY = scale
                            rotationZ = (if (isForward) 1f else -1f) * 18f * wave
                        }
                )
            }
            Text(
                text = if (isForward) "+${seconds}s" else "−${seconds}s",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
internal fun SlideSeekFloatingOverlay(
    targetMs: Long,
    deltaMs: Long,
    durationMs: Long,
    modifier: Modifier = Modifier
) {
    val sign = if (deltaMs >= 0L) "+" else "-"
    val preview = "${formatDurationMs(targetMs)}  [$sign${formatDurationMs(kotlin.math.abs(deltaMs))}]"
    Text(
        text = preview,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .testTag("slide_seek_time_text"),
        color = Color.White,
        fontSize = 30.sp,
        fontWeight = FontWeight.Normal,
        textAlign = TextAlign.Center,
        style = androidx.compose.ui.text.TextStyle(
            shadow = androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 10f)
        )
    )
}

@Composable
internal fun TopCenterVolumeHud(
    fraction: Float,
    glassContainer: PlayerGlassContainer,
    modifier: Modifier = Modifier
) {
    val totalFrac = fraction.coerceIn(0f, 2f)
    val baseFrac = totalFrac.coerceIn(0f, 1f)
    val boostFrac = (totalFrac - 1f).coerceIn(0f, 1f)
    val isMute = totalFrac <= 0.01f
    val isBoost = totalFrac > 1.01f
    val pct = (totalFrac * 100f).roundToInt()

    TopCenterGestureHudPill(
        icon = when {
            isMute -> PlayerIcons.VolumeOff
            isBoost -> PlayerIcons.VolumeBoost
            else -> PlayerIcons.VolumeUp
        },
        iconTint = if (isBoost) Color(0xFFFFB86B) else Color.White,
        baseFraction = baseFrac,
        boostFraction = boostFrac,
        label = if (isBoost) "Boost $pct%" else "$pct%",
        glassContainer = glassContainer,
        modifier = modifier
    )
}

@Composable
internal fun TopCenterBrightnessHud(
    fraction: Float,
    glassContainer: PlayerGlassContainer,
    modifier: Modifier = Modifier
) {
    val clamped = fraction.coerceIn(0.05f, 1f)
    val pct = (clamped * 100f).roundToInt()

    TopCenterGestureHudPill(
        icon = PlayerIcons.Brightness,
        iconTint = Color.White,
        baseFraction = clamped,
        boostFraction = 0f,
        label = "$pct%",
        glassContainer = glassContainer,
        modifier = modifier
    )
}

@Composable
private fun TopCenterGestureHudPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    baseFraction: Float,
    boostFraction: Float,
    label: String,
    glassContainer: PlayerGlassContainer,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.secondary
    val boostAccent = Color(0xFFFFB86B)
    val pillShape = RoundedCornerShape(12.dp)

    glassContainer(
        modifier
            .clip(pillShape)
            .testTag("player_top_gesture_hud"),
        pillShape
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(19.dp)
            )
            Canvas(
                modifier = Modifier
                    .width(96.dp)
                    .height(5.dp)
            ) {
                val r = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.24f),
                    size = size,
                    cornerRadius = r
                )
                if (baseFraction > 0f) {
                    drawRoundRect(
                        color = accent,
                        size = Size(size.width * baseFraction.coerceIn(0f, 1f), size.height),
                        cornerRadius = r
                    )
                }
                if (boostFraction > 0f) {
                    drawRoundRect(
                        color = boostAccent,
                        size = Size(size.width * boostFraction.coerceIn(0f, 1f), size.height),
                        cornerRadius = r
                    )
                }
            }
            Text(
                text = label,
                color = if (boostFraction > 0.01f) boostAccent else Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SnoraLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = Color.White
) {
    LoadingIndicator(
        modifier = modifier,
        color = color
    )
}

internal fun formatDurationMs(ms: Long): String {
    val totalSeconds = ms.coerceAtLeast(0L) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}