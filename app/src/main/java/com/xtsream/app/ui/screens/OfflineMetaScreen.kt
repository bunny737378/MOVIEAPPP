package com.xtsream.app.ui.screens

import androidx.activity.compose.BackHandler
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
import coil3.compose.AsyncImage
import com.xtsream.app.data.BlurSettingsStore
import com.xtsream.app.download.DownloadItem
import com.xtsream.app.download.DownloadManagerController
import com.xtsream.app.download.DownloadStatus
import com.xtsream.app.download.DownloadStore
import com.xtsream.app.download.formatBytesCompact
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.components.AppToastManager
import com.xtsream.app.ui.components.GlassBackdropBox
import com.xtsream.app.ui.components.M3InlineSpinner
import com.xtsream.app.ui.components.NotchedEpisodeThumbnail
import com.xtsream.app.ui.components.buildCoilRequest
import com.xtsream.app.ui.components.glassBlurSource
import com.xtsream.app.ui.components.rememberGlassBlurState
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.provider.controller.ProviderController
import com.xtsream.provider.data.MediaCardItem
import com.xtsream.provider.data.MetaUiData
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

@Composable
fun OfflineMetaScreen(
    group: OfflineMetaGroup,
    onBack: () -> Unit,
    onPlayDownload: (DownloadItem) -> Unit,
    onOpenOnlineMeta: (MediaCardItem) -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val blurRadius by BlurSettingsStore.blurRadius.collectAsState()
    val allDownloads by DownloadStore.downloads.collectAsState()
    val listState = rememberLazyListState()
    val offlineGlassState = rememberGlassBlurState()

    // Live completed items belonging to this offline title/series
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

    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 140 }
    }
    val stickyBarAlpha by animateFloatAsState(
        targetValue = if (isScrolled) 1f else 0f,
        animationSpec = tween(200),
        label = "offlineStickyAlpha"
    )

    val displayTitle = onlineMeta?.title?.takeIf { it.isNotBlank() } ?: group.title
    val heroBannerUrl = onlineMeta?.backgroundUrl ?: onlineMeta?.posterUrl ?: group.posterUrl ?: primaryItem.posterUrl
    val resolvedType = onlineMeta?.typeLabel?.takeIf { it.isNotBlank() }
        ?: group.mediaType?.takeIf { it.isNotBlank() }
        ?: if (isMovieLike) "Movie" else "Series"
    val typeIcon = remember(resolvedType) { AppIcons.mediaTypeIcon(resolvedType) }

    fun openFullOnlinePage() {
        if (!canSyncOnline) return
        onOpenOnlineMeta(
            MediaCardItem(
                title = displayTitle,
                url = resolvedMetaUrl,
                apiName = onlineMeta?.apiName ?: resolvedApiName,
                apiKey = onlineMeta?.apiKey ?: resolvedApiKey,
                posterUrl = onlineMeta?.posterUrl ?: group.posterUrl,
                posterHeaders = onlineMeta?.posterHeaders ?: group.headers,
                type = resolvedType
            )
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .glassBlurSource(offlineGlassState)
                .background(AppColors.Background)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 36.dp)
            ) {
                item(key = "offline_hero") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(340.dp)
                            .background(AppColors.Surface)
                    ) {
                        if (!heroBannerUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = buildCoilRequest(context, heroBannerUrl, onlineMeta?.posterHeaders ?: group.headers),
                                contentDescription = displayTitle,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = typeIcon,
                                contentDescription = null,
                                tint = AppColors.TextMuted,
                                modifier = Modifier
                                    .size(56.dp)
                                    .align(Alignment.Center)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to AppColors.Background.copy(alpha = 0.50f),
                                            0.35f to Color.Transparent,
                                            0.72f to AppColors.Background.copy(alpha = 0.72f),
                                            1.0f to AppColors.Background
                                        )
                                    )
                                )
                        )

                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(AppColors.Accent.copy(alpha = 0.22f))
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Downloaded,
                                        contentDescription = null,
                                        tint = AppColors.Accent,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Offline Ready",
                                        color = AppColors.Accent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(AppColors.SurfaceCard.copy(alpha = 0.85f))
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = typeIcon,
                                        contentDescription = null,
                                        tint = AppColors.TextSecondary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = resolvedType,
                                        color = AppColors.TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                if (isSyncingOnline) {
                                    M3InlineSpinner(size = 14.dp)
                                }
                            }

                            Text(
                                text = displayTitle,
                                color = AppColors.TextPrimary,
                                fontSize = 23.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 28.sp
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
                                    color = AppColors.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                // Action buttons row (Play + Download More / Online Details + Delete Movie)
                item(key = "offline_actions") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { onPlayDownload(primaryItem) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AppColors.Primary,
                                contentColor = AppColors.OnPrimary
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .testTag("offline_meta_play_button")
                        ) {
                            Icon(AppIcons.Play, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            val playText = if (isMovieLike) "Play Offline"
                            else if (primaryItem.episodeNumber != null) "Play EP ${primaryItem.episodeNumber}"
                            else "Play First"
                            Text(playText, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, maxLines = 1)
                        }

                        if (canSyncOnline) {
                            Button(
                                onClick = { openFullOnlinePage() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AppColors.SurfaceCard,
                                    contentColor = AppColors.TextPrimary
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp),
                                modifier = Modifier
                                    .height(42.dp)
                                    .testTag("offline_meta_download_more_button")
                            ) {
                                Icon(AppIcons.Download, null, tint = AppColors.Accent, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Download More", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp, maxLines = 1)
                            }
                        } else if (isMovieLike) {
                            Button(
                                onClick = {
                                    DownloadManagerController.delete(context, primaryItem.id)
                                    AppToastManager.showSuccess("Offline file deleted")
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AppColors.SurfaceCard,
                                    contentColor = AppColors.TextSecondary
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp),
                                modifier = Modifier.height(42.dp)
                            ) {
                                Icon(AppIcons.Delete, null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Delete", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                            }
                        }
                    }
                }

                // Online-enriched plot & genres when synced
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
                        if (isMovieLike && canSyncOnline) {
                            Text(
                                text = "Delete file",
                                color = AppColors.TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clickable {
                                        DownloadManagerController.delete(context, primaryItem.id)
                                        AppToastManager.showSuccess("Offline file deleted")
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                items(liveItems, key = { "offline_ep_${it.id}" }) { item ->
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
                        OfflineFileRowCard(
                            item = item,
                            onPlay = { onPlayDownload(item) },
                            onDelete = {
                                DownloadManagerController.delete(context, item.id)
                                AppToastManager.showSuccess("Offline file deleted")
                            }
                        )
                    }
                }
            }
        }

        // Top Bar (transparent over hero -> frosted blur on scroll)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
        ) {
            GlassBackdropBox(
                glassState = offlineGlassState,
                blurRadiusDp = blurRadius,
                tintColor = AppColors.NavBarBg.copy(alpha = 0.72f),
                borderColor = null,
                modifier = Modifier.matchParentSize()
            ) {}

            // Fade glass out smoothly when at hero top
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        AppColors.Background.copy(alpha = (1f - stickyBarAlpha) * 0.15f)
                    )
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("offline_meta_back_button")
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
}

@Composable
private fun OfflineFileRowCard(
    item: DownloadItem,
    onPlay: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AppColors.SurfaceCard)
            .clickable { onPlay() }
            .padding(10.dp)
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
            mediaType = item.mediaType,
            notchBgColor = AppColors.SurfaceCard,
            modifier = Modifier.width(136.dp)
        )

        Spacer(modifier = Modifier.width(12.dp))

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
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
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

        IconButton(
            onClick = onDelete,
            modifier = Modifier.size(40.dp)
        ) {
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
