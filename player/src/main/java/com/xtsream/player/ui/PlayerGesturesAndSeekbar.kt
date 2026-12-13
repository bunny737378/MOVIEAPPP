package com.xtsream.player.ui

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.mutableLongStateOf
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

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(26.dp)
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
                .height(if (isDragging) 6.dp else 4.dp)
        ) {
            val h = size.height
            val corner = CornerRadius(h / 2f, h / 2f)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.25f),
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = corner
            )
            if (bufferedFraction > 0f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.45f),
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
            val thumbCenterX = (size.width * progressFraction).coerceIn(6.dp.toPx(), size.width - 6.dp.toPx())
            drawCircle(
                color = Color.White,
                radius = if (isDragging) 7.5.dp.toPx() else 5.5.dp.toPx(),
                center = Offset(thumbCenterX, h / 2f)
            )
            drawCircle(
                color = accent,
                radius = if (isDragging) 4.5.dp.toPx() else 3.2.dp.toPx(),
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

    val infiniteTransition = rememberInfiniteTransition(label = "yt_ripple")
    val a1 by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 650
                0.25f at 0
                1f at 220
                0.25f at 440
            }
        ),
        label = "a1"
    )
    val a2 by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 650
                0.25f at 110
                1f at 330
                0.25f at 550
            }
        ),
        label = "a2"
    )
    val a3 by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 650
                0.25f at 220
                1f at 440
                0.25f at 650
            }
        ),
        label = "a3"
    )

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = if (isForward) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.38f)
                .background(
                    Brush.horizontalGradient(
                        if (isForward) listOf(Color.Transparent, Color(0x38FFFFFF))
                        else listOf(Color(0x38FFFFFF), Color.Transparent)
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
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (isForward) {
                        Text("▶", color = Color.White.copy(alpha = a1), fontSize = 17.sp)
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("▶", color = Color.White.copy(alpha = a2), fontSize = 17.sp)
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("▶", color = Color.White.copy(alpha = a3), fontSize = 17.sp)
                    } else {
                        Text("◀", color = Color.White.copy(alpha = a3), fontSize = 17.sp)
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("◀", color = Color.White.copy(alpha = a2), fontSize = 17.sp)
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("◀", color = Color.White.copy(alpha = a1), fontSize = 17.sp)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (isForward) "+$absSec seconds" else "-$absSec seconds",
                    color = Color.White,
                    fontSize = 12.5.sp,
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
            .background(Color(0xDD0D0E12), RoundedCornerShape(14.dp))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 8.dp),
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
                text = "$sign$absDeltaStr • ${formatDurationMs(durationMs)}",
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
    val pct = (fraction.coerceIn(0f, 1f) * 100f).toInt()
    val isMute = pct <= 1
    val accent = MaterialTheme.colorScheme.secondary

    if (!isLandscape) {
        Box(
            modifier = Modifier
                .background(Color(0xDD0D0E12), RoundedCornerShape(20.dp))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(20.dp))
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
                        .background(Color(0x44FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction.coerceIn(0f, 1f))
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
                .background(Color(0xDD0D0E12), RoundedCornerShape(12.dp))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp))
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
                        .height(85.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0x44FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(fraction.coerceIn(0f, 1f))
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
    val pct = (fraction.coerceIn(0f, 1f) * 100f).toInt()
    val sunGold = Color(0xFFFFD54F)

    if (!isLandscape) {
        Box(
            modifier = Modifier
                .background(Color(0xDD0D0E12), RoundedCornerShape(20.dp))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(20.dp))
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
                        .background(Color(0x44FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction.coerceIn(0f, 1f))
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
                .background(Color(0xDD0D0E12), RoundedCornerShape(12.dp))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(12.dp))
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
                        .height(85.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0x44FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(fraction.coerceIn(0f, 1f))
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
