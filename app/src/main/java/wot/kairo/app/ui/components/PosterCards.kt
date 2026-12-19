package wot.kairo.app.ui.components

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.crossfade
import wot.kairo.app.ui.theme.AppColors
import wot.kairo.app.ui.theme.LocalAppFontFamily
import wot.kairo.provider.controller.ProviderController
import wot.kairo.provider.data.MediaCardItem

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

/**
 * Reusable Joined Pill Cluster segment selector (used for Downloads | Watchlist | Recent and similar segmented bars).
 * Outer ends are pill-rounded while inner joining seams stay crisp (4.dp).
 */
@Composable
fun JoinedPillClusterSelector(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 38.dp
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val lastIndex = labels.lastIndex
        labels.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            val shape = when {
                labels.size == 1 -> RoundedCornerShape(CornerSize(50))
                index == 0 -> RoundedCornerShape(
                    topStart = CornerSize(50),
                    bottomStart = CornerSize(50),
                    topEnd = CornerSize(4.dp),
                    bottomEnd = CornerSize(4.dp)
                )
                index == lastIndex -> RoundedCornerShape(
                    topStart = CornerSize(4.dp),
                    bottomStart = CornerSize(4.dp),
                    topEnd = CornerSize(50),
                    bottomEnd = CornerSize(50)
                )
                else -> RoundedCornerShape(CornerSize(4.dp))
            }
            val bg by animateColorAsState(
                targetValue = if (selected) AppColors.Primary else AppColors.SurfaceCard,
                animationSpec = tween(180),
                label = "joinedClusterBg"
            )
            val fg by animateColorAsState(
                targetValue = if (selected) AppColors.OnPrimary else AppColors.TextSecondary,
                animationSpec = tween(180),
                label = "joinedClusterFg"
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(bg)
                    .clickable { onSelect(index) }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = fg,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun PosterCard(
    item: MediaCardItem,
    modifier: Modifier = Modifier,
    forceHorizontal: Boolean = false,
    forceVertical: Boolean = false,
    showTitle: Boolean = true,
    topRightBadgeText: String? = null,
    topRightBadgeBgColor: Color = AppColors.Gold,
    topRightBadgeTextColor: Color = AppColors.OnGold,
    hideSubDubBadges: Boolean = false,
    @Suppress("UNUSED_PARAMETER") notchBgColor: Color = Color.Transparent,
    onClick: (Rect?) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val horizontal = !forceVertical && (forceHorizontal || item.isHorizontal)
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
    val typeIcon = remember(item.type, item.shortType) {
        AppIcons.mediaTypeIcon(item.type.ifBlank { item.shortType })
    }

    var posterBounds by remember { mutableStateOf<Rect?>(null) }
    var topRightNotchSize by remember { mutableStateOf(IntSize.Zero) }
    var bottomStartNotchSize by remember { mutableStateOf(IntSize.Zero) }
    var imageLoaded by remember(item.posterUrl) { mutableStateOf(false) }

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
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            ) {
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
                            onState = { state ->
                                imageLoaded = state is AsyncImagePainter.State.Success
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (item.posterUrl.isNullOrBlank() || !imageLoaded) {
                        Icon(
                            imageVector = typeIcon,
                            contentDescription = null,
                            tint = AppColors.TextMuted,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                // Transparent curved notch cutouts via DstOut so any background/gradient shows cleanly behind pills
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val f = with(density) { flareSize.toPx() }
                    val r = with(density) { innerCutRadius.toPx() }

                    if ((customTopRight != null || ratingText != null) && topRightNotchSize.width > 0) {
                        val nw = topRightNotchSize.width.toFloat()
                        val nh = topRightNotchSize.height.toFloat()
                        val path = Path().apply {
                            addRoundRect(
                                RoundRect(
                                    rect = Rect(size.width - nw, 0f, size.width, nh),
                                    bottomLeft = CornerRadius(r, r)
                                )
                            )
                            // Top-left concave flare
                            moveTo(size.width - nw - f, 0f)
                            lineTo(size.width - nw, 0f)
                            lineTo(size.width - nw, f)
                            quadraticTo(size.width - nw, 0f, size.width - nw - f, 0f)
                            close()
                            // Bottom-right concave flare
                            moveTo(size.width - f, nh)
                            lineTo(size.width, nh)
                            lineTo(size.width, nh + f)
                            quadraticTo(size.width, nh, size.width - f, nh)
                            close()
                        }
                        drawPath(path = path, color = Color.Black, blendMode = BlendMode.DstOut)
                    }

                    if (hasBottomNotch && bottomStartNotchSize.width > 0) {
                        val nw = bottomStartNotchSize.width.toFloat()
                        val nh = bottomStartNotchSize.height.toFloat()
                        val topY = size.height - nh
                        val path = Path().apply {
                            addRoundRect(
                                RoundRect(
                                    rect = Rect(0f, topY, nw, size.height),
                                    topRight = CornerRadius(r, r)
                                )
                            )
                            // Upper concave flare on left edge
                            moveTo(0f, topY - f)
                            lineTo(0f, topY)
                            lineTo(f, topY)
                            quadraticTo(0f, topY, 0f, topY - f)
                            close()
                            // Right concave flare on bottom edge
                            moveTo(nw, size.height - f)
                            lineTo(nw, size.height)
                            lineTo(nw + f, size.height)
                            quadraticTo(nw, size.height, nw, size.height - f)
                            close()
                        }
                        drawPath(path = path, color = Color.Black, blendMode = BlendMode.DstOut)
                    }
                }
            }

            if (customTopRight != null || ratingText != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .onSizeChanged { topRightNotchSize = it }
                        .padding(start = notchGap, bottom = notchGap)
                ) {
                    Row(
                        modifier = Modifier
                            .height(badgeHeight)
                            .clip(RoundedCornerShape(CornerSize(50)))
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

            if (hasBottomNotch) {
                val hasTypeBelow = typeText != null
                val bothAudio = item.hasSub && item.hasDub && !hideSubDubBadges

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .onSizeChanged { bottomStartNotchSize = it }
                        .padding(top = notchGap, end = notchGap)
                ) {
                    Column(
                        modifier = Modifier.width(notchStackWidth),
                        verticalArrangement = Arrangement.spacedBy(2.5.dp)
                    ) {
                        if (hasTopRow) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val outerCorner = CornerSize(50)
                                val innerSeam = CornerSize(3.dp)
                                if (bothAudio) {
                                    val subPairedShape = RoundedCornerShape(
                                        topStart = outerCorner,
                                        topEnd = innerSeam,
                                        bottomEnd = innerSeam,
                                        bottomStart = if (hasTypeBelow) innerSeam else outerCorner
                                    )
                                    val dubPairedShape = RoundedCornerShape(
                                        topStart = innerSeam,
                                        topEnd = outerCorner,
                                        bottomEnd = if (hasTypeBelow) innerSeam else outerCorner,
                                        bottomStart = innerSeam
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
                                    val shape = if (hasTypeBelow) {
                                        RoundedCornerShape(
                                            topStart = outerCorner,
                                            topEnd = outerCorner,
                                            bottomStart = innerSeam,
                                            bottomEnd = innerSeam
                                        )
                                    } else {
                                        RoundedCornerShape(outerCorner)
                                    }
                                    AudioBadgeBox(
                                        icon = AppIcons.ClosedCaption,
                                        count = item.subEpisodes,
                                        bgColor = AppColors.SubPill,
                                        shape = shape,
                                        height = badgeHeight,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else if (item.hasDub) {
                                    val shape = if (hasTypeBelow) {
                                        RoundedCornerShape(
                                            topStart = outerCorner,
                                            topEnd = outerCorner,
                                            bottomStart = innerSeam,
                                            bottomEnd = innerSeam
                                        )
                                    } else {
                                        RoundedCornerShape(outerCorner)
                                    }
                                    AudioBadgeBox(
                                        icon = AppIcons.Mic,
                                        count = item.dubEpisodes,
                                        bgColor = AppColors.DubPill,
                                        shape = shape,
                                        height = badgeHeight,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else if (hasEpOnly && item.episodeCount != null) {
                                    val shape = if (hasTypeBelow) {
                                        RoundedCornerShape(
                                            topStart = outerCorner,
                                            topEnd = outerCorner,
                                            bottomStart = innerSeam,
                                            bottomEnd = innerSeam
                                        )
                                    } else {
                                        RoundedCornerShape(outerCorner)
                                    }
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
                            val typeShape = if (hasTopRow) {
                                RoundedCornerShape(
                                    topStart = CornerSize(3.dp),
                                    topEnd = CornerSize(3.dp),
                                    bottomStart = CornerSize(50),
                                    bottomEnd = CornerSize(50)
                                )
                            } else {
                                RoundedCornerShape(CornerSize(50))
                            }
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
    progressFraction: Float = 0f,
    badgeScale: Float = 1f,
    @Suppress("UNUSED_PARAMETER") notchBgColor: Color = Color.Transparent,
    mediaType: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val flareSize = (8f * badgeScale).dp
    val notchGap = (2.5f * badgeScale).dp
    val badgeH = (17f * badgeScale).dp
    val cornerRadius = (11f * badgeScale).dp
    val innerCutRadius = (9f * badgeScale).dp
    val fallbackIcon = remember(mediaType) { AppIcons.mediaTypeIcon(mediaType) }

    var topStartNotchSize by remember { mutableStateOf(IntSize.Zero) }
    var topEndNotchSize by remember { mutableStateOf(IntSize.Zero) }
    var bottomStartNotchSize by remember { mutableStateOf(IntSize.Zero) }
    var imageLoaded by remember(imageUrl) { mutableStateOf(false) }

    Box(modifier = modifier.aspectRatio(16f / 9f)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        ) {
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
                        onState = { state ->
                            imageLoaded = state is AsyncImagePainter.State.Success
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (imageUrl.isNullOrBlank() || !imageLoaded) {
                    Icon(
                        imageVector = fallbackIcon,
                        contentDescription = null,
                        tint = AppColors.TextMuted,
                        modifier = Modifier.size((22f * badgeScale).dp)
                    )
                }

                val clampedProgress = progressFraction.coerceIn(0f, 1f)
                if (clampedProgress > 0.01f) {
                    val hasBottomNotch = episodeNumber != null || hasSub || hasDub
                    val notchW = with(density) { bottomStartNotchSize.width.toDp() }
                    val startPad = if (hasBottomNotch && notchW > 0.dp) notchW + (4f * badgeScale).dp else (7f * badgeScale).dp
                    val endPad = (7f * badgeScale).dp
                    val bottomPad = (5f * badgeScale).dp
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(start = startPad, end = endPad, bottom = bottomPad)
                            .height((3f * badgeScale).dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.Black.copy(alpha = 0.55f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(clampedProgress)
                                .clip(RoundedCornerShape(50))
                                .background(AppColors.Accent)
                        )
                    }
                }
            }

            // Transparent curved cutouts via DstOut
            Canvas(modifier = Modifier.fillMaxSize()) {
                val f = with(density) { flareSize.toPx() }
                val r = with(density) { innerCutRadius.toPx() }

                if (isDownloaded && topStartNotchSize.width > 0) {
                    val nw = topStartNotchSize.width.toFloat()
                    val nh = topStartNotchSize.height.toFloat()
                    val path = Path().apply {
                        addRoundRect(
                            RoundRect(
                                rect = Rect(0f, 0f, nw, nh),
                                bottomRight = CornerRadius(r, r)
                            )
                        )
                        moveTo(nw, 0f)
                        lineTo(nw + f, 0f)
                        lineTo(nw, f)
                        quadraticTo(nw, 0f, nw + f, 0f)
                        close()
                        moveTo(0f, nh)
                        lineTo(f, nh)
                        lineTo(0f, nh + f)
                        quadraticTo(0f, nh, f, nh)
                        close()
                    }
                    drawPath(path = path, color = Color.Black, blendMode = BlendMode.DstOut)
                }

                if (!score.isNullOrBlank() && topEndNotchSize.width > 0) {
                    val nw = topEndNotchSize.width.toFloat()
                    val nh = topEndNotchSize.height.toFloat()
                    val path = Path().apply {
                        addRoundRect(
                            RoundRect(
                                rect = Rect(size.width - nw, 0f, size.width, nh),
                                bottomLeft = CornerRadius(r, r)
                            )
                        )
                        moveTo(size.width - nw - f, 0f)
                        lineTo(size.width - nw, 0f)
                        lineTo(size.width - nw, f)
                        quadraticTo(size.width - nw, 0f, size.width - nw - f, 0f)
                        close()
                        moveTo(size.width - f, nh)
                        lineTo(size.width, nh)
                        lineTo(size.width, nh + f)
                        quadraticTo(size.width, nh, size.width - f, nh)
                        close()
                    }
                    drawPath(path = path, color = Color.Black, blendMode = BlendMode.DstOut)
                }

                if ((episodeNumber != null || hasSub || hasDub) && bottomStartNotchSize.width > 0) {
                    val nw = bottomStartNotchSize.width.toFloat()
                    val nh = bottomStartNotchSize.height.toFloat()
                    val topY = size.height - nh
                    val path = Path().apply {
                        addRoundRect(
                            RoundRect(
                                rect = Rect(0f, topY, nw, size.height),
                                topRight = CornerRadius(r, r)
                            )
                        )
                        moveTo(0f, topY - f)
                        lineTo(0f, topY)
                        lineTo(f, topY)
                        quadraticTo(0f, topY, 0f, topY - f)
                        close()
                        moveTo(nw, size.height - f)
                        lineTo(nw, size.height)
                        lineTo(nw + f, size.height)
                        quadraticTo(nw, size.height, nw, size.height - f)
                        close()
                    }
                    drawPath(path = path, color = Color.Black, blendMode = BlendMode.DstOut)
                }
            }
        }

        // Top-Left Downloaded Cutout Notch
        if (isDownloaded) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .onSizeChanged { topStartNotchSize = it }
                    .padding(end = notchGap, bottom = notchGap)
            ) {
                Box(
                    modifier = Modifier
                        .height((16f * badgeScale).dp)
                        .clip(RoundedCornerShape(CornerSize(50)))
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
        }

        if (!score.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .onSizeChanged { topEndNotchSize = it }
                    .padding(start = notchGap, bottom = notchGap)
            ) {
                Row(
                    modifier = Modifier
                        .height((16f * badgeScale).dp)
                        .clip(RoundedCornerShape(CornerSize(50)))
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

        if (episodeNumber != null || hasSub || hasDub) {
            val bothAudio = hasSub && hasDub
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .onSizeChanged { bottomStartNotchSize = it }
                    .padding(top = notchGap, end = notchGap)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (episodeNumber != null) {
                        val epShape = if (hasSub || hasDub) {
                            RoundedCornerShape(
                                topStart = CornerSize(50),
                                bottomStart = CornerSize(50),
                                topEnd = CornerSize(3.dp),
                                bottomEnd = CornerSize(3.dp)
                            )
                        } else {
                            RoundedCornerShape(CornerSize(50))
                        }
                        Box(
                            modifier = Modifier
                                .height(badgeH)
                                .clip(epShape)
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
                        val leftInner = if (episodeNumber != null) CornerSize(3.dp) else CornerSize(50)
                        Box(
                            modifier = Modifier
                                .height(badgeH)
                                .width((20f * badgeScale).dp)
                                .clip(
                                    RoundedCornerShape(
                                        topStart = leftInner,
                                        topEnd = CornerSize(3.dp),
                                        bottomEnd = CornerSize(3.dp),
                                        bottomStart = leftInner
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
                        val singleStart = if (episodeNumber != null) CornerSize(3.dp) else CornerSize(50)
                        val singleShape = RoundedCornerShape(
                            topStart = singleStart,
                            bottomStart = singleStart,
                            topEnd = CornerSize(50),
                            bottomEnd = CornerSize(50)
                        )
                        if (hasSub) {
                            Box(
                                modifier = Modifier
                                    .height(badgeH)
                                    .width((20f * badgeScale).dp)
                                    .clip(singleShape)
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
                                    .clip(singleShape)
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
    val typeIcon = remember(item.type, item.shortType) {
        AppIcons.mediaTypeIcon(item.type.ifBlank { item.shortType })
    }
    var imageLoaded by remember(item.posterUrl) { mutableStateOf(false) }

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
                    onState = { state ->
                        imageLoaded = state is AsyncImagePainter.State.Success
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (item.posterUrl.isNullOrBlank() || !imageLoaded) {
                Icon(typeIcon, null, tint = AppColors.TextMuted, modifier = Modifier.size(20.dp))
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
