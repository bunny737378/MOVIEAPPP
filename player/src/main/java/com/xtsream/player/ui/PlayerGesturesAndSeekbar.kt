package com.xtsream.player.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
internal fun SleekSeekBar(
    positionMs: Long,
    bufferedMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    onScrubbingChange: (Boolean) -> Unit,
    onPreviewSeek: (Long, Float, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.secondary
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

    val trackHeight by animateDpAsState(
        targetValue = if (isDragging) 6.5.dp else 3.8.dp,
        animationSpec = tween(durationMillis = 140),
        label = "seekbar_track_height"
    )
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.45f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "seekbar_thumb_scale"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .onSizeChanged { barWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(durationMs) {
                detectTapGestures { offset ->
                    if (durationMs > 0L) {
                        val frac = (offset.x / barWidthPx).coerceIn(0f, 1f)
                        onSeek((frac * safeDuration).toLong())
                    }
                }
            }
            .pointerInput(durationMs) {
                var latestTargetMs = 0L
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        isDragging = true
                        onScrubbingChange(true)
                        val frac = (startOffset.x / barWidthPx).coerceIn(0f, 1f)
                        dragFraction = frac
                        latestTargetMs = (frac * safeDuration).toLong()
                        onPreviewSeek(latestTargetMs, frac, true)
                    },
                    onDragEnd = {
                        isDragging = false
                        onScrubbingChange(false)
                        onPreviewSeek(latestTargetMs, dragFraction, false)
                        if (durationMs > 0L) {
                            onSeek(latestTargetMs)
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                        onScrubbingChange(false)
                        onPreviewSeek(0L, 0f, false)
                    }
                ) { change, _ ->
                    change.consume()
                    val frac = (change.position.x / barWidthPx).coerceIn(0f, 1f)
                    dragFraction = frac
                    latestTargetMs = (frac * safeDuration).toLong()
                    onPreviewSeek(latestTargetMs, frac, true)
                }
            }
            .testTag("player_seek_slider"),
        contentAlignment = Alignment.CenterStart
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
        ) {
            val h = size.height
            val corner = CornerRadius(h / 2f, h / 2f)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.24f),
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = corner
            )
            if (bufferedFraction > 0f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.42f),
                    topLeft = Offset.Zero,
                    size = Size(size.width * bufferedFraction, h),
                    cornerRadius = corner
                )
            }
            if (progressFraction > 0f) {
                drawRoundRect(
                    color = accent,
                    topLeft = Offset.Zero,
                    size = Size(size.width * progressFraction, h),
                    cornerRadius = corner
                )
            }
            val baseThumbRadius = 5.4.dp.toPx() * thumbScale
            val thumbCenterX = (size.width * progressFraction)
                .coerceIn(baseThumbRadius, (size.width - baseThumbRadius).coerceAtLeast(baseThumbRadius))
            if (isDragging) {
                drawCircle(
                    color = accent.copy(alpha = 0.28f),
                    radius = baseThumbRadius * 1.65f,
                    center = Offset(thumbCenterX, h / 2f)
                )
            }
            drawCircle(
                color = Color.White,
                radius = baseThumbRadius,
                center = Offset(thumbCenterX, h / 2f)
            )
            drawCircle(
                color = accent,
                radius = baseThumbRadius * 0.56f,
                center = Offset(thumbCenterX, h / 2f)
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
internal fun VolumeGesturePill(
    fraction: Float,
    isLandscape: Boolean
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val isMute = clamped <= 0.01f
    val accent = if (clamped > 0.5f) Color(0xFFFFB86B) else Color(0xFF64A8FF)
    GestureLevelIndicator(
        fraction = clamped,
        landscape = isLandscape,
        icon = if (isMute) PlayerIcons.VolumeOff else PlayerIcons.VolumeUp,
        tint = accent,
        description = "Volume"
    )
}

@Composable
internal fun BrightnessGesturePill(
    fraction: Float,
    isLandscape: Boolean
) {
    GestureLevelIndicator(
        fraction = fraction.coerceIn(0f, 1f),
        landscape = isLandscape,
        icon = PlayerIcons.Brightness,
        tint = Color.White,
        description = "Brightness"
    )
}

@Composable
private fun GestureLevelIndicator(
    fraction: Float,
    landscape: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    description: String
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(if (landscape) 28.dp else 24.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Canvas(
            modifier = Modifier
                .width(if (landscape) 8.dp else 6.dp)
                .height(if (landscape) 112.dp else 92.dp)
        ) {
            val radius = CornerRadius(size.width / 2f, size.width / 2f)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.24f),
                size = size,
                cornerRadius = radius
            )
            val activeHeight = size.height * fraction
            if (activeHeight > 0f) {
                drawRoundRect(
                    color = Color(0xFF64A8FF),
                    topLeft = Offset(0f, size.height - activeHeight),
                    size = Size(size.width, activeHeight),
                    cornerRadius = radius
                )
            }
        }
    }
}

@Composable
internal fun SnoraLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = Color.White
) {
    val transition = rememberInfiniteTransition(label = "snora_loading")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = tween(900, easing = androidx.compose.animation.core.LinearEasing)
        ),
        label = "snora_loading_rotation"
    )
    Canvas(modifier = modifier) {
        val stroke = size.minDimension * 0.095f
        drawArc(
            color = color.copy(alpha = 0.24f),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                stroke,
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        )
        drawArc(
            color = color,
            startAngle = rotation,
            sweepAngle = 250f,
            useCenter = false,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                stroke,
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        )
    }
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