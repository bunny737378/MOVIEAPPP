package com.xtsream.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xtsream.app.R
import com.xtsream.app.data.SubtitlePrefsStore
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.player.model.PlayerSubtitleStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

internal enum class ExpressiveBadgeShape {
    Clover,
    Scallop,
    Pebble,
    SoftDiamond
}

internal fun connectedGroupShape(index: Int, count: Int): RoundedCornerShape {
    if (count <= 1) return RoundedCornerShape(20.dp)
    return when (index) {
        0 -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 5.dp, bottomEnd = 5.dp)
        count - 1 -> RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
        else -> RoundedCornerShape(5.dp)
    }
}

@Composable
internal fun ExpressiveIconBadge(
    icon: ImageVector,
    shape: ExpressiveBadgeShape,
    containerColor: Color,
    iconTint: Color = Color.White,
    size: Dp = 46.dp,
    iconSize: Dp = 21.dp
) {
    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val baseR = minOf(cx, cy) * 0.94f
            val path = Path()
            val steps = 72
            for (i in 0 until steps) {
                val t = (i.toDouble() / steps.toDouble()) * 2.0 * PI
                val r = when (shape) {
                    ExpressiveBadgeShape.Clover -> {
                        val wave = cos(4.0 * t)
                        baseR * (0.86f + 0.14f * wave.toFloat())
                    }
                    ExpressiveBadgeShape.Scallop -> {
                        val wave = cos(10.0 * t)
                        baseR * (0.90f + 0.10f * wave.toFloat())
                    }
                    ExpressiveBadgeShape.Pebble -> {
                        val asym = 0.08f * cos(2.0 * (t - 0.55)).toFloat() +
                            0.05f * sin(3.0 * t).toFloat()
                        baseR * (0.88f + asym)
                    }
                    ExpressiveBadgeShape.SoftDiamond -> {
                        val sq = cos(4.0 * (t - PI / 4.0)).toFloat()
                        baseR * (0.87f + 0.11f * sq)
                    }
                }
                val x = cx + r * cos(t).toFloat()
                val y = cy + r * sin(t).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path = path, color = containerColor)
        }

        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
internal fun SettingsSectionHeader(
    title: String,
    trailingAction: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 4.dp, top = 4.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            color = AppColors.TextMuted,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.05.sp
        )
        if (trailingAction != null) {
            trailingAction()
        }
    }
}

@Composable
internal fun SettingsSubPageTopBar(
    title: String,
    onBack: () -> Unit,
    trailingAction: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("settings_subpage_back_button")
        ) {
            Icon(
                imageVector = AppIcons.ChevronBack,
                contentDescription = "Back",
                tint = AppColors.Primary,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = title,
            color = AppColors.TextPrimary,
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailingAction != null) {
            trailingAction()
        }
    }
}

@Composable
internal fun ExpressiveSettingsRow(
    icon: ImageVector,
    badgeShape: ExpressiveBadgeShape,
    badgeColor: Color,
    title: String,
    subtitle: String,
    shape: RoundedCornerShape,
    modifier: Modifier = Modifier,
    trailingIcon: ImageVector? = AppIcons.ChevronRight,
    trailingPill: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AppColors.SurfaceCard)
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ExpressiveIconBadge(
            icon = icon,
            shape = badgeShape,
            containerColor = badgeColor
        )
        Spacer(modifier = Modifier.width(15.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = AppColors.TextPrimary,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = AppColors.TextMuted,
                fontSize = 12.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        if (trailingPill != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (enabled) AppColors.SurfaceElevated else AppColors.Surface)
                    .padding(horizontal = 11.dp, vertical = 5.dp)
            ) {
                Text(
                    text = trailingPill,
                    color = if (enabled) AppColors.Primary else AppColors.TextMuted,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        } else if (trailingIcon != null) {
            Icon(
                imageVector = trailingIcon,
                contentDescription = null,
                tint = AppColors.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private val SUBTITLE_TEXT_COLOR_OPTIONS = listOf(
    0xFFFFFFFFL to "White",
    0xFFFFD54FL to "Amber",
    0xFF4DD0E1L to "Cyan",
    0xFF69F0AEL to "Mint"
)

@Composable
internal fun DualSubtitlePreviewCard(style: PlayerSubtitleStyle) {
    val context = LocalContext.current
    val dm = context.resources.displayMetrics
    val longestPx = maxOf(dm.widthPixels, dm.heightPixels).toFloat().coerceAtLeast(1f)
    val shortestPx = minOf(dm.widthPixels, dm.heightPixels).toFloat().coerceAtLeast(1f)
    val density = dm.density.coerceAtLeast(1f)

    val landscapeAspect = (longestPx / shortestPx).coerceIn(1.33f, 2.45f)
    val portraitAspect = (shortestPx / longestPx).coerceIn(0.38f, 0.85f)
    val landscapeScreenWidthDp = (longestPx / density).coerceAtLeast(360f)
    val portraitScreenWidthDp = (shortestPx / density).coerceAtLeast(240f)

    var positionEditMode by remember { mutableIntStateOf(0) } // 0 = Landscape, 1 = Portrait

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(AppColors.SurfaceCard)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Landscape Preview on top (real phone landscape aspect ratio + artwork background)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Landscape Screen Preview",
                    color = AppColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${longestPx.toInt()}×${shortestPx.toInt()}",
                    color = AppColors.TextMuted,
                    fontSize = 11.sp
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(landscapeAspect)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black)
                    .clipToBounds()
                    .testTag("subtitle_preview_landscape")
            ) {
                val scale = (maxWidth.value / landscapeScreenWidthDp).coerceIn(0.30f, 1.0f)
                SubtitlePreviewBackdrop()
                SubtitlePreviewCaption(
                    style = style,
                    scale = scale,
                    bottomOffsetDp = style.landscapeBottomDp,
                    horizontalOffsetDp = style.landscapeHorizontalOffsetDp,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }

        // 2. Portrait Preview below (real phone portrait aspect ratio + artwork background)
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Portrait Screen Preview",
                    color = AppColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${shortestPx.toInt()}×${longestPx.toInt()}",
                    color = AppColors.TextMuted,
                    fontSize = 11.sp
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .widthIn(max = 172.dp)
                    .fillMaxWidth(0.52f)
                    .aspectRatio(portraitAspect)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black)
                    .clipToBounds()
                    .testTag("subtitle_preview_portrait")
            ) {
                val pScale = (maxWidth.value / portraitScreenWidthDp).coerceIn(0.28f, 1.0f)
                SubtitlePreviewBackdrop()
                SubtitlePreviewCaption(
                    style = style,
                    scale = pScale,
                    bottomOffsetDp = style.portraitBottomDp,
                    horizontalOffsetDp = style.portraitHorizontalOffsetDp,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }

        // 3. Separate Up/Down & Left/Right Offset Controls per orientation
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(AppColors.SurfaceElevated.copy(alpha = 0.65f))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Position Offsets",
                    color = AppColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(AppColors.SurfaceCard)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("Landscape", "Portrait").forEachIndexed { idx, label ->
                        val active = positionEditMode == idx
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (active) AppColors.Primary else Color.Transparent)
                                .clickable { positionEditMode = idx }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag("subtitle_pos_mode_${label.lowercase()}")
                        ) {
                            Text(
                                text = label,
                                color = if (active) AppColors.OnPrimary else AppColors.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            val currentVertical = if (positionEditMode == 0) style.landscapeBottomDp else style.portraitBottomDp
            val currentHorizontal = if (positionEditMode == 0) {
                style.landscapeHorizontalOffsetDp
            } else {
                style.portraitHorizontalOffsetDp
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (positionEditMode == 0) "Landscape Up / Down" else "Portrait Up / Down",
                        color = AppColors.TextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${currentVertical.roundToInt()} dp",
                        color = AppColors.Accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Slider(
                    value = currentVertical,
                    onValueChange = { next ->
                        SubtitlePrefsStore.update {
                            if (positionEditMode == 0) it.copy(landscapeBottomDp = next)
                            else it.copy(portraitBottomDp = next)
                        }
                    },
                    valueRange = 4f..64f,
                    colors = SliderDefaults.colors(
                        thumbColor = AppColors.Accent,
                        activeTrackColor = AppColors.Accent,
                        inactiveTrackColor = AppColors.BorderStrong
                    )
                )
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (positionEditMode == 0) "Landscape Left / Right" else "Portrait Left / Right",
                        color = AppColors.TextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    val dirText = when {
                        currentHorizontal.roundToInt() == 0 -> "Center"
                        currentHorizontal > 0f -> "+${currentHorizontal.roundToInt()} dp Right"
                        else -> "${currentHorizontal.roundToInt()} dp Left"
                    }
                    Text(
                        text = dirText,
                        color = AppColors.Accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Slider(
                    value = currentHorizontal,
                    onValueChange = { next ->
                        SubtitlePrefsStore.update {
                            if (positionEditMode == 0) it.copy(landscapeHorizontalOffsetDp = next)
                            else it.copy(portraitHorizontalOffsetDp = next)
                        }
                    },
                    valueRange = -48f..48f,
                    colors = SliderDefaults.colors(
                        thumbColor = AppColors.Accent,
                        activeTrackColor = AppColors.Accent,
                        inactiveTrackColor = AppColors.BorderStrong
                    )
                )
            }
        }

        // 4. Shared Subtitle Appearance Controls
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Font Size", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("${style.fontSizeSp.roundToInt()} sp", color = AppColors.Accent, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = style.fontSizeSp,
                onValueChange = { next -> SubtitlePrefsStore.update { it.copy(fontSizeSp = next) } },
                valueRange = 12f..28f,
                colors = SliderDefaults.colors(
                    thumbColor = AppColors.Accent,
                    activeTrackColor = AppColors.Accent,
                    inactiveTrackColor = AppColors.BorderStrong
                )
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Text Color", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SUBTITLE_TEXT_COLOR_OPTIONS.forEach { (argb, label) ->
                    val isSelected = style.textColorArgb == argb
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(argb.toInt()))
                            .clickable {
                                SubtitlePrefsStore.update { it.copy(textColorArgb = argb) }
                            }
                            .testTag("subtitle_color_${label.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = AppIcons.Check,
                                contentDescription = "$label selected",
                                tint = Color(0xFF101114),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }

        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Background Opacity", color = AppColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text("${(style.backgroundAlpha * 100f).roundToInt()}%", color = AppColors.Accent, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = style.backgroundAlpha,
                onValueChange = { next -> SubtitlePrefsStore.update { it.copy(backgroundAlpha = next) } },
                valueRange = 0f..0.90f,
                colors = SliderDefaults.colors(
                    thumbColor = AppColors.Accent,
                    activeTrackColor = AppColors.Accent,
                    inactiveTrackColor = AppColors.BorderStrong
                )
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SubtitleTogglePill(
                label = "Bold Text",
                checked = style.bold,
                modifier = Modifier.weight(1f),
                onToggle = { SubtitlePrefsStore.update { it.copy(bold = !it.bold) } }
            )
            SubtitleTogglePill(
                label = "Drop Shadow",
                checked = style.edgeShadow,
                modifier = Modifier.weight(1f),
                onToggle = { SubtitlePrefsStore.update { it.copy(edgeShadow = !it.edgeShadow) } }
            )
        }
    }
}

@Composable
private fun SubtitlePreviewBackdrop() {
    Box(modifier = Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(id = R.drawable.img_subtitle_preview_1797273758096),
            contentDescription = "Subtitle scene preview",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Black.copy(alpha = 0.14f),
                            0.55f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.42f)
                        )
                    )
                )
        )
    }
}

@Composable
private fun SubtitlePreviewCaption(
    style: PlayerSubtitleStyle,
    scale: Float,
    bottomOffsetDp: Float,
    horizontalOffsetDp: Float,
    modifier: Modifier = Modifier
) {
    val bgRgb = (style.backgroundColorArgb.toInt() and 0x00FFFFFF)
    val boxBg = Color(bgRgb).copy(alpha = style.backgroundAlpha.coerceIn(0f, 0.90f))
    val scaledBottom = (bottomOffsetDp * scale).coerceAtLeast(3f)
    val scaledHoriz = horizontalOffsetDp * scale
    val scaledFont = (style.fontSizeSp * scale).coerceIn(7f, 24f)

    Box(
        modifier = modifier
            .padding(start = 10.dp, end = 10.dp, bottom = scaledBottom.dp)
            .offset(x = scaledHoriz.dp)
            .then(
                if (style.backgroundAlpha > 0.02f) {
                    Modifier
                        .background(boxBg, RoundedCornerShape((5f * scale).coerceAtLeast(3f).dp))
                        .padding(
                            horizontal = (10f * scale).coerceAtLeast(5f).dp,
                            vertical = (4f * scale).coerceAtLeast(2f).dp
                        )
                } else Modifier
            )
    ) {
        Text(
            text = "This is how subtitles look on screen",
            style = TextStyle(
                color = Color(style.textColorArgb.toInt()),
                fontSize = scaledFont.sp,
                fontWeight = if (style.bold) FontWeight.Bold else FontWeight.Medium,
                textAlign = TextAlign.Center,
                shadow = if (style.edgeShadow) {
                    Shadow(color = Color.Black, blurRadius = (5f * scale).coerceAtLeast(2f))
                } else null
            ),
            maxLines = 2
        )
    }
}

@Composable
private fun SubtitleTogglePill(
    label: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    onToggle: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (checked) AppColors.Accent.copy(alpha = 0.16f) else AppColors.SurfaceElevated)
            .clickable { onToggle() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = if (checked) AppColors.TextPrimary else AppColors.TextSecondary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold
        )
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(if (checked) AppColors.Accent else AppColors.BorderStrong),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    imageVector = AppIcons.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(11.dp)
                )
            }
        }
    }
}
