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
    val absSec = kotlin.math.abs(seekSeconds)

    val infiniteTransition = rememberInfiniteTransition(label = "snora_seek_ripple")
    val a1 by infiniteTransition.animateFloat(
        initialValue = 0.22f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 650
                0.22f at 0
                1f at 220
                0.22f at 440
            }
        ),
        label = "a1"
    )
    val a2 by infiniteTransition.animateFloat(
        initialValue = 0.22f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 650
                0.22f at 110
                1f at 330
                0.22f at 550
            }
        ),
        label = "a2"
    )
    val a3 by infiniteTransition.animateFloat(
        initialValue = 0.22f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 650
                0.22f at 220
                1f at 440
                0.22f at 650
            }
        ),
        label = "a3"
    )

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = if (isForward) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        val chevronSize = (minOf(maxWidth, maxHeight) * 0.085f).coerceIn(18.dp, 28.dp)
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.38f)
                .background(
                    Brush.horizontalGradient(
                        if (isForward) listOf(Color.Transparent, Color(0x36FFFFFF))
                        else listOf(Color(0x36FFFFFF), Color.Transparent)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy((-6).dp)
                ) {
                    val alphas = if (isForward) listOf(a1, a2, a3) else listOf(a3, a2, a1)
                    val icon = if (isForward) PlayerIcons.ChevronRight else PlayerIcons.ChevronBack
                    alphas.forEach { alpha ->
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = alpha),
                            modifier = Modifier.size(chevronSize)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (isForward) "+${absSec}s" else "-${absSec}s",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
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
    val absDeltaStr = formatDurationMs(kotlin.math.abs(deltaMs))
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xDC0D0E12))
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = formatDurationMs(targetMs),
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "$sign$absDeltaStr  /  ${formatDurationMs(durationMs)}",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
internal fun VolumeGesturePill(
    fraction: Float,
    isLandscape: Boolean
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val animatedFrac by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(durationMillis = 80),
        label = "volume_gesture_frac"
    )
    val pct = (clamped * 100f).toInt()
    val isMute = pct <= 1
    val accent = MaterialTheme.colorScheme.secondary

    if (!isLandscape) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xDC0D0E12))
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isMute) PlayerIcons.VolumeOff else PlayerIcons.VolumeUp,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .width(88.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0x40FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedFrac)
                            .background(accent)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "$pct%",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(34.dp),
                    textAlign = TextAlign.End
                )
            }
        }
    } else {
        Box(
            modifier = Modifier
                .width(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xDC0D0E12))
                .padding(vertical = 12.dp, horizontal = 4.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = if (isMute) PlayerIcons.VolumeOff else PlayerIcons.VolumeUp,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .width(5.dp)
                        .height(86.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0x40FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(animatedFrac)
                            .align(Alignment.BottomCenter)
                            .background(accent)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "$pct%",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(36.dp),
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
internal fun BrightnessGesturePill(
    fraction: Float,
    isLandscape: Boolean
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val animatedFrac by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(durationMillis = 80),
        label = "brightness_gesture_frac"
    )
    val pct = (clamped * 100f).toInt()
    val sunGold = Color(0xFFFFD54F)

    if (!isLandscape) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xDC0D0E12))
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = PlayerIcons.Brightness,
                    contentDescription = null,
                    tint = sunGold,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .width(88.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0x40FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedFrac)
                            .background(sunGold)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "$pct%",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(34.dp),
                    textAlign = TextAlign.End
                )
            }
        }
    } else {
        Box(
            modifier = Modifier
                .width(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xDC0D0E12))
                .padding(vertical = 12.dp, horizontal = 4.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = PlayerIcons.Brightness,
                    contentDescription = null,
                    tint = sunGold,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .width(5.dp)
                        .height(86.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0x40FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(animatedFrac)
                            .align(Alignment.BottomCenter)
                            .background(sunGold)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "$pct%",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(36.dp),
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}

internal fun formatDurationMs(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
