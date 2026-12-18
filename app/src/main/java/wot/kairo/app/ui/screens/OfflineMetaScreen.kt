package wot.kairo.app.ui.screens

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import wot.kairo.app.data.WatchProgressStore
import wot.kairo.app.data.WatchlistStore
import wot.kairo.app.download.DownloadItem
import wot.kairo.app.download.DownloadManagerController
import wot.kairo.app.download.DownloadStatus
import wot.kairo.app.download.DownloadStore
import wot.kairo.app.download.formatBytesCompact
import wot.kairo.app.ui.components.AppIcons
import wot.kairo.app.ui.components.AppToastManager
import wot.kairo.app.ui.components.M3InlineSpinner
import wot.kairo.app.ui.components.NotchedEpisodeThumbnail
import wot.kairo.app.ui.components.buildCoilRequest
import wot.kairo.app.ui.components.horizontalScrollEdgeFade
import wot.kairo.app.ui.theme.AppColors
import wot.kairo.provider.controller.ProviderController
import wot.kairo.provider.data.MediaCardItem
import wot.kairo.provider.data.MetaUiData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@Immutable
data class OfflineMetaGroup(
    val groupKey: String,
    val title: String,
    val posterUrl: String?,
    val headers: Map<String, String>,
    val mediaType: String?,
    val apiKey: String,
    val apiName: String,
    val metaUrl: String,
    val episodes: List<DownloadItem>
)

private fun extractDesaturatedDarkColors(bitmap: Bitmap): Pair<Color, Color> {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return Color(0xFF232732) to Color(0xFF14161C)

    var sumR = 0L
    var sumG = 0L
    var sumB = 0L
    var count = 0
    val stepX = (w / 10).coerceAtLeast(1)
    val stepY = (h / 10).coerceAtLeast(1)
    var y = 0
    while (y < h) {
        var x = 0
        while (x < w) {
            val px = bitmap.getPixel(x, y)
            val a = AndroidColor.alpha(px)
            if (a > 64) {
                sumR += AndroidColor.red(px)
                sumG += AndroidColor.green(px)
                sumB += AndroidColor.blue(px)
                count++
            }
            x += stepX
        }
        y += stepY
    }
    if (count == 0) return Color(0xFF232732) to Color(0xFF14161C)

    val avgRgb = AndroidColor.rgb(
        (sumR / count).toInt().coerceIn(0, 255),
        (sumG / count).toInt().coerceIn(0, 255),
        (sumB / count).toInt().coerceIn(0, 255)
    )
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(avgRgb, hsv)
    hsv[1] = (hsv[1] * 0.42f).coerceIn(0.08f, 0.34f)
    hsv[2] = hsv[2].coerceIn(0.16f, 0.28f)
    val startDark = Color(AndroidColor.HSVToColor(hsv))
    hsv[2] = (hsv[2] * 0.56f).coerceIn(0.08f, 0.16f)
    val endDark = Color(AndroidColor.HSVToColor(hsv))
    return startDark to endDark
}

@Composable
fun OfflineMetaScreen(
    group: OfflineMetaGroup,
    onBack: () -> Unit,
    onPlayDownload: (DownloadItem, OfflineMetaGroup) -> Unit,
    onOpenOnlineMeta: (MediaCardItem) -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val allDownloads by DownloadStore.downloads.collectAsState()
    val progressMap by WatchProgressStore.progressByMediaKey.collectAsState()
    val seriesLastWatched by WatchProgressStore.seriesLastWatched.collectAsState()
    val listState = rememberLazyListState()

    val groupItemIds = remember(group) { group.episodes.map { it.id }.toSet() }
    val liveItems = remember(allDownloads, group, groupItemIds) {
        allDownloads.filter { dl ->
            dl.status == DownloadStatus.COMPLETED && (
                dl.id in groupItemIds ||
                    (!dl.seriesKey.isNullOrBlank() && dl.seriesKey == group.groupKey) ||
                    dl.mediaKey == group.groupKey
                )
        }.sortedWith(
            compareBy<DownloadItem> { it.episodeNumber ?: Int.MAX_VALUE }
                .thenByDescending { it.createdAtMs }
        )
    }

    LaunchedEffect(liveItems.size) {
        if (liveItems.isEmpty()) {
            onBack()
        }
    }

    if (liveItems.isEmpty()) return

    val liveGroup = remember(group, liveItems) {
        group.copy(episodes = liveItems)
    }

    val primaryItem = liveItems.first()
    val isMovieLike = liveItems.size == 1 && primaryItem.episodeNumber == null
    val totalBytes = remember(liveItems) {
        liveItems.sumOf { (it.totalBytes.takeIf { b -> b > 0L } ?: it.downloadedBytes).coerceAtLeast(0L) }
    }

    val resolvedApiKey = group.apiKey.ifBlank { primaryItem.apiKey }
    val resolvedApiName = group.apiName.ifBlank { primaryItem.apiName }
    val resolvedMetaUrl = remember(group.metaUrl, primaryItem) {
        group.metaUrl.ifBlank {
            primaryItem.seriesKey?.takeIf { it.isNotBlank() }
                ?: when {
                    primaryItem.mediaKey.startsWith("movie::") -> primaryItem.mediaKey.removePrefix("movie::")
                    primaryItem.mediaKey.startsWith("ep::") -> primaryItem.mediaKey.removePrefix("ep::").substringBefore("::")
                    else -> ""
                }
        }
    }
    val canSyncOnline = resolvedMetaUrl.isNotBlank() && (resolvedApiKey.isNotBlank() || resolvedApiName.isNotBlank())

    var onlineMeta by remember(resolvedMetaUrl) { mutableStateOf<MetaUiData?>(null) }
    var isSyncingOnline by remember(resolvedMetaUrl) { mutableStateOf(false) }

    LaunchedEffect(resolvedMetaUrl, resolvedApiKey, resolvedApiName) {
        if (!canSyncOnline) return@LaunchedEffect
        isSyncingOnline = true
        val fetched = withContext(Dispatchers.IO) {
            runCatching {
                ProviderController.loadMeta(
                    MediaCardItem(
                        title = group.title,
                        url = resolvedMetaUrl,
                        apiName = resolvedApiName,
                        apiKey = resolvedApiKey,
                        posterUrl = group.posterUrl,
                        posterHeaders = group.headers,
                        type = group.mediaType.orEmpty()
                    )
                )
            }.getOrNull()
        }
        onlineMeta = fetched
        isSyncingOnline = false
    }

    val displayTitle = onlineMeta?.title?.takeIf { it.isNotBlank() } ?: group.title
    val heroPosterUrl = onlineMeta?.posterUrl ?: group.posterUrl ?: primaryItem.posterUrl
    val resolvedHeaders = onlineMeta?.posterHeaders?.takeIf { it.isNotEmpty() } ?: group.headers
    val resolvedType = onlineMeta?.typeLabel?.takeIf { it.isNotBlank() }
        ?: group.mediaType?.takeIf { it.isNotBlank() }
        ?: if (isMovieLike) "Movie" else "Series"
    val typeIcon = remember(resolvedType) { AppIcons.mediaTypeIcon(resolvedType) }

    // Sample Coil Bitmap on IO to build desaturated dark horizontal gradient (0 blur)
    var sampledStartColor by remember { mutableStateOf(Color(0xFF222630)) }
    var sampledEndColor by remember { mutableStateOf(Color(0xFF13151B)) }
    LaunchedEffect(heroPosterUrl, resolvedHeaders) {
        if (heroPosterUrl.isNullOrBlank()) return@LaunchedEffect
        val colors = withContext(Dispatchers.IO) {
            runCatching {
                val builder = ImageRequest.Builder(context)
                    .data(heroPosterUrl)
                    .allowHardware(false)
                    .size(96, 96)
                if (resolvedHeaders.isNotEmpty()) {
                    val nh = NetworkHeaders.Builder().apply {
                        resolvedHeaders.forEach { (k, v) ->
                            if (k.isNotBlank() && v.isNotBlank()) set(k, v)
                        }
                    }.build()
                    builder.httpHeaders(nh)
                }
                val result = SingletonImageLoader.get(context).execute(builder.build())
                if (result is SuccessResult) {
                    val bmp = result.image.toBitmap(width = 64, height = 64)
                    extractDesaturatedDarkColors(bmp)
                } else {
                    null
                }
            }.getOrNull()
        }
        if (colors != null) {
            sampledStartColor = colors.first
            sampledEndColor = colors.second
        }
    }

    val animGradStart by animateColorAsState(sampledStartColor, tween(350), label = "offGradStart")
    val animGradEnd by animateColorAsState(sampledEndColor, tween(350), label = "offGradEnd")

    val normSeriesUrl = remember(resolvedMetaUrl) { WatchlistStore.normalizeUrl(resolvedMetaUrl) }
    val continueEntry = if (normSeriesUrl.isNotBlank()) seriesLastWatched[normSeriesUrl] else null
    val playTargetItem = remember(liveItems, continueEntry) {
        if (continueEntry != null) {
            liveItems.firstOrNull { dl ->
                (continueEntry.episodeNumber != null && dl.episodeNumber == continueEntry.episodeNumber) ||
                    dl.mediaKey == continueEntry.mediaKey
            } ?: liveItems.first()
        } else {
            liveItems.first()
        }
    }

    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 120 }
    }
    val stickyBarAlpha by animateFloatAsState(
        targetValue = if (isScrolled) 1f else 0f,
        animationSpec = tween(200),
        label = "offlineStickyAlpha"
    )

    fun openFullOnlinePage() {
        if (!canSyncOnline) return
        onOpenOnlineMeta(
            MediaCardItem(
                title = displayTitle,
                url = resolvedMetaUrl,
                apiName = onlineMeta?.apiName ?: resolvedApiName,
                apiKey = onlineMeta?.apiKey ?: resolvedApiKey,
                posterUrl = onlineMeta?.posterUrl ?: group.posterUrl,
                posterHeaders = resolvedHeaders,
                type = resolvedType
            )
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 36.dp)
        ) {
            // Desaturated Bitmap-sampled dark horizontal gradient Hero (ZERO blur)
            item(key = "offline_hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(animGradStart, animGradEnd, AppColors.Background)
                            )
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Black.copy(alpha = 0.25f),
                                        0.68f to Color.Transparent,
                                        1.0f to AppColors.Background
                                    )
                                )
                            )
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(start = 16.dp, end = 16.dp, top = 56.dp, bottom = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Box(
                            modifier = Modifier
                                .width(104.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(AppColors.SurfaceCard),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!heroPosterUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = buildCoilRequest(context, heroPosterUrl, resolvedHeaders),
                                    contentDescription = displayTitle,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = typeIcon,
                                    contentDescription = null,
                                    tint = AppColors.TextMuted,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(AppColors.Accent.copy(alpha = 0.22f))
                                        .padding(horizontal = 9.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Downloaded,
                                        contentDescription = null,
                                        tint = AppColors.Accent,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "Offline Ready",
                                        color = AppColors.Accent,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.White.copy(alpha = 0.12f))
                                        .padding(horizontal = 9.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = resolvedType,
                                        color = Color.White.copy(alpha = 0.90f),
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                if (isSyncingOnline) {
                                    M3InlineSpinner(size = 13.dp)
                                }
                            }

                            Text(
                                text = displayTitle,
                                color = Color.White,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 26.sp
                            )

                            val metaSummary = buildList {
                                onlineMeta?.year?.takeIf { it > 0 }?.let { add(it.toString()) }
                                onlineMeta?.score?.takeIf { it.isNotBlank() }?.let { add("★ $it") }
                                if (!isMovieLike) add("${liveItems.size} Episodes")
                                add(formatBytesCompact(totalBytes))
                                primaryItem.qualityLabel.takeIf { it.isNotBlank() }?.let { add(it) }
                            }.joinToString(" · ")

                            if (metaSummary.isNotBlank()) {
                                Text(
                                    text = metaSummary,
                                    color = Color.White.copy(alpha = 0.72f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            // Prominent Play CTA row (Download More moved cleanly to bottom below episodes)
            item(key = "offline_actions") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { onPlayDownload(playTargetItem, liveGroup) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xFF101114)
                        ),
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("offline_meta_play_button")
                    ) {
                        Icon(AppIcons.Play, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(7.dp))
                        val playText = when {
                            isMovieLike -> "Play Offline"
                            continueEntry != null && playTargetItem.episodeNumber != null ->
                                "Continue EP ${playTargetItem.episodeNumber}"
                            playTargetItem.episodeNumber != null -> "Play EP ${playTargetItem.episodeNumber}"
                            else -> "Play First"
                        }
                        Text(playText, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1)
                    }

                    if (isMovieLike) {
                        Button(
                            onClick = {
                                DownloadManagerController.delete(context, primaryItem.id)
                                AppToastManager.showSuccess("Offline file deleted")
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AppColors.SurfaceCard,
                                contentColor = AppColors.TextSecondary
                            ),
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(AppIcons.Delete, null, modifier = Modifier.size(17.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Delete", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                        }
                    }
                }
            }

            val plotText = onlineMeta?.plot?.trim().orEmpty()
            if (plotText.isNotBlank()) {
                item(key = "offline_plot") {
                    Text(
                        text = plotText,
                        color = AppColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }

            val tags = onlineMeta?.tags.orEmpty()
            if (tags.isNotEmpty()) {
                item(key = "offline_tags") {
                    LazyRow(
                        modifier = Modifier.horizontalScrollEdgeFade(0.05f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(tags, key = { "off_tag_$it" }) { tag ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(AppColors.SurfaceCard)
                                    .padding(horizontal = 11.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = tag,
                                    color = AppColors.TextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }

            item(key = "offline_items_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isMovieLike) "DOWNLOADED FILE" else "DOWNLOADED EPISODES (${liveItems.size})",
                        color = AppColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                }
            }

            items(liveItems, key = { "offline_ep_${it.id}" }) { item ->
                val epProgress = remember(progressMap, item, resolvedMetaUrl) {
                    progressMap[item.mediaKey]?.fraction
                        ?: (if (resolvedMetaUrl.isNotBlank()) {
                            progressMap[WatchProgressStore.episodeMediaKey(resolvedMetaUrl, item.id)]?.fraction
                        } else null)
                        ?: 0f
                }
                OfflineFileRowCard(
                    item = item,
                    progressFraction = epProgress,
                    onPlay = { onPlayDownload(item, liveGroup) },
                    onDelete = {
                        DownloadManagerController.delete(context, item.id)
                        AppToastManager.showSuccess("Offline file deleted")
                    }
                )
            }

            // "Download More" CTA moved cleanly to the bottom below episodes
            if (canSyncOnline) {
                item(key = "offline_bottom_download_more") {
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = { openFullOnlinePage() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AppColors.SurfaceCard,
                            contentColor = AppColors.TextPrimary
                        ),
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .height(48.dp)
                            .testTag("offline_meta_download_more_button")
                    ) {
                        Icon(AppIcons.Download, null, tint = AppColors.Accent, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Download More Episodes",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Clean top bar (0 blur, smooth solid fade on scroll)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(AppColors.Surface.copy(alpha = stickyBarAlpha * 0.96f))
                .statusBarsPadding()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("offline_meta_back_button")
            ) {
                Icon(
                    imageVector = AppIcons.ChevronBack,
                    contentDescription = "Back",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            if (stickyBarAlpha > 0.25f) {
                Text(
                    text = displayTitle,
                    color = AppColors.TextPrimary.copy(alpha = stickyBarAlpha),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun OfflineFileRowCard(
    item: DownloadItem,
    progressFraction: Float = 0f,
    onPlay: () -> Unit,
    onDelete: () -> Unit
) {
    // No outer card container box — clean borderless row sitting directly on Background
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onPlay() }
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("offline_file_card_${item.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NotchedEpisodeThumbnail(
            imageUrl = item.posterUrl,
            headers = item.headers,
            episodeNumber = item.episodeNumber,
            score = item.episodeScore,
            hasSub = item.hasSub,
            hasDub = item.hasDub,
            isDownloaded = true,
            progressFraction = progressFraction,
            mediaType = item.mediaType,
            notchBgColor = AppColors.Background,
            modifier = Modifier.width(136.dp)
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val displayTitle = when {
                item.episodeNumber != null && !item.title.startsWith("Episode", ignoreCase = true) ->
                    "${item.episodeNumber}. ${item.title}"
                else -> item.title
            }
            Text(
                text = displayTitle,
                color = AppColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 18.sp
            )

            val exactBytes = item.totalBytes.takeIf { it > 0L } ?: item.downloadedBytes
            val infoLine1 = listOfNotNull(
                item.runtimeMinutes?.takeIf { it > 0 }?.let { "${it}m" },
                item.releaseDate?.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (infoLine1.isNotBlank()) {
                Text(
                    text = infoLine1,
                    color = AppColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val infoLine2 = listOfNotNull(
                if (item.durationMs > 0L) formatDurationOffline(item.durationMs) else null,
                formatBytesCompact(exactBytes),
                item.qualityLabel.takeIf { it.isNotBlank() },
                item.audioLabel?.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            if (infoLine2.isNotBlank()) {
                Text(
                    text = infoLine2,
                    color = AppColors.TextMuted,
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        IconButton(onClick = onDelete) {
            Icon(
                imageVector = AppIcons.Delete,
                contentDescription = "Delete offline download",
                tint = AppColors.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun formatDurationOffline(durationMs: Long): String {
    if (durationMs <= 0L) return ""
    val totalSec = durationMs / 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}
