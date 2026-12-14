package com.xtsream.app.ui.components

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.app.ui.theme.LocalAppFontFamily
import com.xtsream.provider.controller.ProviderController
import com.xtsream.provider.data.MediaCardItem

enum class GridDisplayMode {
    GRID_NO_TITLE,
    GRID_WITH_TITLE,
    LIST_ROW;

    fun next(allowListAndTitle: Boolean): GridDisplayMode {
        if (!allowListAndTitle) return GRID_NO_TITLE
        return when (this) {
            GRID_NO_TITLE -> GRID_WITH_TITLE
            GRID_WITH_TITLE -> LIST_ROW
            LIST_ROW -> GRID_NO_TITLE
        }
    }
}

fun buildCoilRequest(
    context: Context,
    url: String?,
    headers: Map<String, String> = emptyMap()
): ImageRequest {
    val builder = ImageRequest.Builder(context)
        .data(url)
        .crossfade(220)
    if (headers.isNotEmpty()) {
        val nh = NetworkHeaders.Builder().apply {
            headers.forEach { (k, v) ->
                if (k.isNotBlank() && v.isNotBlank()) set(k, v)
            }
        }.build()
        builder.httpHeaders(nh)
    }
    return builder.build()
}

private enum class FlareCorner {
    TOP_RIGHT_INNER,
    TOP_LEFT_INNER,
    BOTTOM_LEFT_INNER
}

@Composable
private fun ConcaveCornerFlare(
    flareSize: Dp,
    bgColor: Color,
    corner: FlareCorner,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(flareSize)) {
        val s = this.size.minDimension
        val path = Path()
        when (corner) {
            FlareCorner.TOP_RIGHT_INNER -> {
                path.moveTo(0f, 0f)
                path.lineTo(s, 0f)
                path.lineTo(s, s)
                path.quadraticTo(s, 0f, 0f, 0f)
            }
            FlareCorner.TOP_LEFT_INNER -> {
                path.moveTo(0f, 0f)
                path.lineTo(s, 0f)
                path.lineTo(0f, s)
                path.quadraticTo(0f, 0f, s, 0f)
            }
            FlareCorner.BOTTOM_LEFT_INNER -> {
                path.moveTo(0f, 0f)
                path.lineTo(0f, s)
                path.lineTo(s, s)
                path.quadraticTo(0f, s, 0f, 0f)
            }
        }
        path.close()
        drawPath(path = path, color = bgColor)
    }
}

@Composable
fun PosterCard(
    item: MediaCardItem,
    modifier: Modifier = Modifier,
    forceHorizontal: Boolean = false,
    showTitle: Boolean = true,
    topRightBadgeText: String? = null,
    topRightBadgeBgColor: Color = AppColors.Gold,
    topRightBadgeTextColor: Color = AppColors.OnGold,
    hideSubDubBadges: Boolean = false,
    notchBgColor: Color = AppColors.Background,
    onClick: (Rect?) -> Unit
) {
    val context = LocalContext.current
    val horizontal = forceHorizontal || item.isHorizontal
    val aspectRatio = if (horizontal) 16f / 9f else 2f / 3f

    val customTopRight = topRightBadgeText?.takeIf { it.isNotBlank() }
    val ratingText = if (customTopRight == null) item.score?.takeIf { it.isNotBlank() } else null
    val typeText = item.shortType.takeIf { it.isNotBlank() }
        ?: item.type.takeIf { it.isNotBlank() }?.uppercase()?.take(7)
        ?: item.quality?.takeIf { it.isNotBlank() }

    val hasSubOrDub = !hideSubDubBadges && (item.hasSub || item.hasDub)
    val epCount = if (hideSubDubBadges) 0 else (item.episodeCount ?: 0)
    val hasEpOnly = !hideSubDubBadges && !hasSubOrDub && epCount > 0
    val hasTopRow = hasSubOrDub || hasEpOnly
    val hasBottomNotch = hasTopRow || typeText != null

    val cardRadius = 14.dp
    val notchGap = 3.dp
    val flareSize = 10.dp
    val badgeHeight = 17.dp
    val typeHeight = 16.dp
    val innerCutRadius = 11.dp

    var posterBounds by remember { mutableStateOf<Rect?>(null) }

    Column(
        modifier = modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) { onClick(posterBounds) }
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .onGloballyPositioned { coords ->
                    posterBounds = coords.boundsInRoot()
                }
        ) {
            val notchStackWidth = (maxWidth * 0.50f).coerceAtLeast(48.dp)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(cardRadius))
                    .background(AppColors.SurfaceCard),
                contentAlignment = Alignment.Center
            ) {
                if (!item.posterUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = buildCoilRequest(context, item.posterUrl, item.posterHeaders),
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = AppIcons.Movie,
                        contentDescription = null,
                        tint = AppColors.TextMuted,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            if (customTopRight != null || ratingText != null) {
                Column(
                    modifier = Modifier.align(Alignment.TopEnd),
                    horizontalAlignment = Alignment.End
                ) {
                    Row(verticalAlignment = Alignment.Top) {
                        ConcaveCornerFlare(
                            flareSize = flareSize,
                            bgColor = notchBgColor,
                            corner = FlareCorner.TOP_RIGHT_INNER
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(bottomStart = innerCutRadius))
                                .background(notchBgColor)
                                .padding(start = notchGap, bottom = notchGap)
                        ) {
                            Row(
                                modifier = Modifier
                                    .height(badgeHeight)
                                    .clip(RoundedCornerShape(50))
                                    .background(if (customTopRight != null) topRightBadgeBgColor else AppColors.Gold)
                                    .padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                if (ratingText != null) {
                                    Icon(
                                        imageVector = AppIcons.Star,
                                        contentDescription = null,
                                        tint = AppColors.OnGold,
                                        modifier = Modifier.size(9.dp)
                                    )
                                }
                                Text(
                                    text = customTopRight ?: ratingText.orEmpty(),
                                    color = if (customTopRight != null) topRightBadgeTextColor else AppColors.OnGold,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    lineHeight = 9.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    ConcaveCornerFlare(
                        flareSize = flareSize,
                        bgColor = notchBgColor,
                        corner = FlareCorner.TOP_RIGHT_INNER
                    )
                }
            }

            if (hasBottomNotch) {
                val hasTypeBelow = typeText != null
                val bothAudio = item.hasSub && item.hasDub && !hideSubDubBadges

                Column(
                    modifier = Modifier.align(Alignment.BottomStart),
                    horizontalAlignment = Alignment.Start
                ) {
                    ConcaveCornerFlare(
                        flareSize = flareSize,
                        bgColor = notchBgColor,
                        corner = FlareCorner.BOTTOM_LEFT_INNER
                    )
                    Row(verticalAlignment = Alignment.Bottom) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(topEnd = innerCutRadius))
                                .background(notchBgColor)
                                .padding(top = notchGap, end = notchGap)
                        ) {
                            Column(
                                modifier = Modifier.width(notchStackWidth),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                if (hasTopRow) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(if (bothAudio) 2.dp else 3.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (bothAudio) {
                                            val subPairedShape = RoundedCornerShape(
                                                topStart = CornerSize(50),
                                                topEnd = CornerSize(3.dp),
                                                bottomEnd = CornerSize(3.dp),
                                                bottomStart = CornerSize(50)
                                            )
                                            val dubPairedShape = RoundedCornerShape(
                                                topStart = CornerSize(3.dp),
                                                topEnd = CornerSize(50),
                                                bottomEnd = CornerSize(50),
                                                bottomStart = CornerSize(3.dp)
                                            )
                                            AudioBadgeBox(
                                                icon = AppIcons.ClosedCaption,
                                                count = item.subEpisodes,
                                                bgColor = AppColors.SubPill,
                                                shape = subPairedShape,
                                                height = badgeHeight,
                                                modifier = Modifier.weight(1f)
                                            )
                                            AudioBadgeBox(
                                                icon = AppIcons.Mic,
                                                count = item.dubEpisodes,
                                                bgColor = AppColors.DubPill,
                                                shape = dubPairedShape,
                                                height = badgeHeight,
                                                modifier = Modifier.weight(1f)
                                            )
                                        } else if (item.hasSub) {
                                            val shape = if (hasTypeBelow) RoundedCornerShape(6.dp) else RoundedCornerShape(50)
                                            AudioBadgeBox(
                                                icon = AppIcons.ClosedCaption,
                                                count = item.subEpisodes,
                                                bgColor = AppColors.SubPill,
                                                shape = shape,
                                                height = badgeHeight,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        } else if (item.hasDub) {
                                            val shape = if (hasTypeBelow) RoundedCornerShape(6.dp) else RoundedCornerShape(50)
                                            AudioBadgeBox(
                                                icon = AppIcons.Mic,
                                                count = item.dubEpisodes,
                                                bgColor = AppColors.DubPill,
                                                shape = shape,
                                                height = badgeHeight,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        } else if (hasEpOnly && item.episodeCount != null) {
                                            val shape = if (hasTypeBelow) RoundedCornerShape(6.dp) else RoundedCornerShape(50)
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(badgeHeight)
                                                    .clip(shape)
                                                    .background(AppColors.EpisodePill)
                                                    .padding(horizontal = 4.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "EP ${item.episodeCount}",
                                                    color = AppColors.TextPrimary,
                                                    fontSize = 8.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    lineHeight = 8.sp,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }

                                if (typeText != null) {
                                    val typeShape = if (!hasTopRow) RoundedCornerShape(50) else RoundedCornerShape(6.dp)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(typeHeight)
                                            .clip(typeShape)
                                            .background(AppColors.TypePill)
                                            .padding(horizontal = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = typeText,
                                            color = AppColors.TextPrimary,
                                            fontSize = 7.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = 0.4.sp,
                                            lineHeight = 8.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Clip
                                        )
                                    }
                                }
                            }
                        }
                        ConcaveCornerFlare(
                            flareSize = flareSize,
                            bgColor = notchBgColor,
                            corner = FlareCorner.BOTTOM_LEFT_INNER
                        )
                    }
                }
            }
        }

        if (showTitle && item.title.isNotBlank()) {
            Spacer(modifier = Modifier.height(7.dp))
            Text(
                text = item.title,
                color = AppColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp)
            )
        }
    }
}

@Composable
private fun AudioBadgeBox(
    icon: ImageVector,
    count: Int?,
    bgColor: Color,
    shape: RoundedCornerShape,
    height: Dp,
    modifier: Modifier = Modifier
) {
    val ink = AppColors.AudioBadgeInk
    val appFont = LocalAppFontFamily.current
    BoxWithConstraints(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        val boxWidthDp = maxWidth.value
        if (count != null && count > 0) {
            val countText = count.toString()
            val digits = countText.length
            val isTight = boxWidthDp < 36f

            val initialFontSp = when {
                digits >= 4 && isTight -> 5.8f
                digits >= 4 -> 6.8f
                digits == 3 && isTight -> 6.8f
                digits == 3 -> 7.4f
                else -> 8.0f
            }
            val iconDp = when {
                digits >= 4 && isTight -> 6.0.dp
                digits >= 4 -> 7.0.dp
                digits == 3 && isTight -> 7.2.dp
                else -> 8.5.dp
            }
            val gapDp = when {
                digits >= 4 && isTight -> 1.dp
                digits >= 3 -> 1.5.dp
                else -> 2.dp
            }
            val hPadDp = if (digits >= 4 && isTight) 1.dp else 2.dp

            var fittedFontSp by remember(countText, boxWidthDp) { mutableFloatStateOf(initialFontSp) }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = hPadDp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = ink,
                    modifier = Modifier.size(iconDp)
                )
                Spacer(modifier = Modifier.width(gapDp))
                Text(
                    text = countText,
                    color = ink,
                    style = TextStyle(
                        fontFamily = appFont,
                        fontSize = fittedFontSp.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = fittedFontSp.sp,
                        letterSpacing = if (digits >= 4) (-0.3).sp else 0.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = false)
                    ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Visible,
                    onTextLayout = { result ->
                        if (result.didOverflowWidth && fittedFontSp > 4.2f) {
                            fittedFontSp = (fittedFontSp - 0.5f).coerceAtLeast(4.2f)
                        }
                    }
                )
            }
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ink,
                modifier = Modifier.size(11.5.dp)
            )
        }
    }
}

@Composable
fun NotchedEpisodeThumbnail(
    imageUrl: String?,
    headers: Map<String, String>,
    episodeNumber: Int?,
    score: String? = null,
    hasSub: Boolean = false,
    hasDub: Boolean = false,
    isDownloaded: Boolean = false,
    badgeScale: Float = 1f,
    notchBgColor: Color = AppColors.Background,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val flareSize = (8f * badgeScale).dp
    val notchGap = (2.5f * badgeScale).dp
    val badgeH = (17f * badgeScale).dp
    val cornerRadius = (11f * badgeScale).dp
    val innerCutRadius = (9f * badgeScale).dp

    Box(modifier = modifier.aspectRatio(16f / 9f)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(cornerRadius))
                .background(AppColors.SurfaceCard),
            contentAlignment = Alignment.Center
        ) {
            if (!imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = buildCoilRequest(context, imageUrl, headers),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(AppIcons.Movie, null, tint = AppColors.TextMuted, modifier = Modifier.size((22f * badgeScale).dp))
            }
        }

        // Top-Left Downloaded Cutout Notch
        if (isDownloaded) {
            Column(
                modifier = Modifier.align(Alignment.TopStart),
                horizontalAlignment = Alignment.Start
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(bottomEnd = innerCutRadius))
                            .background(notchBgColor)
                            .padding(end = notchGap, bottom = notchGap)
                    ) {
                        Box(
                            modifier = Modifier
                                .height((16f * badgeScale).dp)
                                .clip(RoundedCornerShape(50))
                                .background(AppColors.Success)
                                .padding(horizontal = (6f * badgeScale).dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = AppIcons.Downloaded,
                                contentDescription = "Downloaded",
                                tint = AppColors.OnPrimary,
                                modifier = Modifier.size((10f * badgeScale).dp)
                            )
                        }
                    }
                    ConcaveCornerFlare(
                        flareSize = flareSize,
                        bgColor = notchBgColor,
                        corner = FlareCorner.TOP_LEFT_INNER
                    )
                }
                ConcaveCornerFlare(
                    flareSize = flareSize,
                    bgColor = notchBgColor,
                    corner = FlareCorner.TOP_LEFT_INNER
                )
            }
        }

        if (!score.isNullOrBlank()) {
            Column(
                modifier = Modifier.align(Alignment.TopEnd),
                horizontalAlignment = Alignment.End
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    ConcaveCornerFlare(
                        flareSize = flareSize,
                        bgColor = notchBgColor,
                        corner = FlareCorner.TOP_RIGHT_INNER
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(bottomStart = innerCutRadius))
                            .background(notchBgColor)
                            .padding(start = notchGap, bottom = notchGap)
                    ) {
                        Row(
                            modifier = Modifier
                                .height((16f * badgeScale).dp)
                                .clip(RoundedCornerShape(50))
                                .background(AppColors.Gold)
                                .padding(horizontal = (5f * badgeScale).dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(AppIcons.Star, null, tint = AppColors.OnGold, modifier = Modifier.size((8f * badgeScale).dp))
                            Text(
                                text = score,
                                color = AppColors.OnGold,
                                fontSize = (8.5f * badgeScale).sp,
                                fontWeight = FontWeight.ExtraBold,
                                lineHeight = (9f * badgeScale).sp
                            )
                        }
                    }
                }
                ConcaveCornerFlare(
                    flareSize = flareSize,
                    bgColor = notchBgColor,
                    corner = FlareCorner.TOP_RIGHT_INNER
                )
            }
        }

        if (episodeNumber != null || hasSub || hasDub) {
            val bothAudio = hasSub && hasDub
            Column(
                modifier = Modifier.align(Alignment.BottomStart),
                horizontalAlignment = Alignment.Start
            ) {
                ConcaveCornerFlare(
                    flareSize = flareSize,
                    bgColor = notchBgColor,
                    corner = FlareCorner.BOTTOM_LEFT_INNER
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(topEnd = innerCutRadius))
                            .background(notchBgColor)
                            .padding(top = notchGap, end = notchGap)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(if (bothAudio) 2.5.dp else 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (episodeNumber != null) {
                                Box(
                                    modifier = Modifier
                                        .height(badgeH)
                                        .clip(RoundedCornerShape(50))
                                        .background(AppColors.EpisodePill)
                                        .padding(horizontal = (7f * badgeScale).dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "EP $episodeNumber",
                                        color = AppColors.TextPrimary,
                                        fontSize = (8.5f * badgeScale).sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 0.3.sp,
                                        lineHeight = (9f * badgeScale).sp
                                    )
                                }
                            }
                            if (bothAudio) {
                                Box(
                                    modifier = Modifier
                                        .height(badgeH)
                                        .width((20f * badgeScale).dp)
                                        .clip(
                                            RoundedCornerShape(
                                                topStart = CornerSize(50),
                                                topEnd = CornerSize(3.dp),
                                                bottomEnd = CornerSize(3.dp),
                                                bottomStart = CornerSize(50)
                                            )
                                        )
                                        .background(AppColors.SubPill),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = AppIcons.ClosedCaption,
                                        contentDescription = "Sub",
                                        tint = AppColors.AudioBadgeInk,
                                        modifier = Modifier.size((11f * badgeScale).dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .height(badgeH)
                                        .width((20f * badgeScale).dp)
                                        .clip(
                                            RoundedCornerShape(
                                                topStart = CornerSize(3.dp),
                                                topEnd = CornerSize(50),
                                                bottomEnd = CornerSize(50),
                                                bottomStart = CornerSize(3.dp)
                                            )
                                        )
                                        .background(AppColors.DubPill),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Mic,
                                        contentDescription = "Dub",
                                        tint = AppColors.AudioBadgeInk,
                                        modifier = Modifier.size((11f * badgeScale).dp)
                                    )
                                }
                            } else {
                                if (hasSub) {
                                    Box(
                                        modifier = Modifier
                                            .height(badgeH)
                                            .width((20f * badgeScale).dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(AppColors.SubPill),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.ClosedCaption,
                                            contentDescription = "Sub",
                                            tint = AppColors.AudioBadgeInk,
                                            modifier = Modifier.size((11f * badgeScale).dp)
                                        )
                                    }
                                }
                                if (hasDub) {
                                    Box(
                                        modifier = Modifier
                                            .height(badgeH)
                                            .width((20f * badgeScale).dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(AppColors.DubPill),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.Mic,
                                            contentDescription = "Dub",
                                            tint = AppColors.AudioBadgeInk,
                                            modifier = Modifier.size((11f * badgeScale).dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                    ConcaveCornerFlare(
                        flareSize = flareSize,
                        bgColor = notchBgColor,
                        corner = FlareCorner.BOTTOM_LEFT_INNER
                    )
                }
            }
        }
    }
}

@Composable
fun MediaListRowCard(
    item: MediaCardItem,
    onClick: () -> Unit,
    trailingContent: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(56.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .background(AppColors.SurfaceCard),
            contentAlignment = Alignment.Center
        ) {
            if (!item.posterUrl.isNullOrBlank()) {
                AsyncImage(
                    model = buildCoilRequest(context, item.posterUrl, item.posterHeaders),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(AppIcons.Movie, null, tint = AppColors.TextMuted, modifier = Modifier.size(20.dp))
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = AppColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val scoreText = item.score?.takeIf { it.isNotBlank() }
                if (scoreText != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(AppIcons.Star, null, tint = AppColors.Gold, modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(scoreText, color = AppColors.Gold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                val subline = listOfNotNull(
                    item.type.takeIf { it.isNotBlank() },
                    item.year?.takeIf { it > 0 }?.toString(),
                    if (item.hasSub && item.hasDub) "Sub & Dub"
                    else if (item.hasSub) "Sub"
                    else if (item.hasDub) "Dub"
                    else null,
                    item.apiName.takeIf { it.isNotBlank() }?.let { ProviderController.abbreviateName(it) }
                ).joinToString(" • ")
                if (subline.isNotBlank()) {
                    Text(
                        text = subline,
                        color = AppColors.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (trailingContent != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailingContent()
        }
    }
}
