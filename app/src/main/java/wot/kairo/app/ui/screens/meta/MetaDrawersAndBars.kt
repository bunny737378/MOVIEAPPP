package wot.kairo.app.ui.screens.meta

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import wot.kairo.app.ui.components.AppIcons
import wot.kairo.app.ui.components.GlassBackdropBox
import wot.kairo.app.ui.components.GlassBlurState
import wot.kairo.app.ui.components.buildCoilRequest
import wot.kairo.app.ui.components.horizontalScrollEdgeFade
import wot.kairo.app.ui.theme.AppColors
import wot.kairo.provider.controller.ProviderController
import wot.kairo.provider.data.MediaCardItem
import wot.kairo.provider.data.MetaSeasonGroup

@Composable
internal fun MetaScrollMorphRow(
    seasons: List<MetaSeasonGroup>,
    selectedSeasonIndex: Int,
    hasMultipleChunks: Boolean,
    rangeLabel: String,
    isSaved: Boolean,
    hasEpisodes: Boolean,
    isMovieLike: Boolean,
    activeStreamLabel: String?,
    isStreamExpanded: Boolean,
    hasRecommendations: Boolean,
    isRecommendationsOpen: Boolean,
    onSelectSeason: (Int) -> Unit,
    onOpenRangePicker: () -> Unit,
    onExpandStreams: () -> Unit,
    onMoviePlayClick: () -> Unit,
    onMovieServersClick: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onOpenDescription: () -> Unit,
    onSeeDownloads: () -> Unit,
    onToggleRecommendations: () -> Unit
) {
    val hasMultiSeason = seasons.size > 1
    val hasPinnedRight = if (hasMultiSeason) {
        hasMultipleChunks || activeStreamLabel != null
    } else {
        hasMultipleChunks
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val scrollMod = Modifier
            .weight(1f)
            .horizontalScrollEdgeFade(fadeWidthFraction = if (hasPinnedRight) 0.08f else 0.04f)
            .horizontalScroll(rememberScrollState())
            .padding(start = 16.dp, end = if (hasPinnedRight) 18.dp else 16.dp)

        Row(
            modifier = scrollMod,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (hasMultiSeason) {
                seasons.forEachIndexed { idx, season ->
                    val selected = idx == selectedSeasonIndex
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 32.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) AppColors.Primary else AppColors.SurfaceCard)
                            .clickable { onSelectSeason(idx) }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                            .testTag("meta_morph_season_$idx"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = season.displayName,
                            color = if (selected) AppColors.OnPrimary else AppColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            } else {
                if (!hasEpisodes && isMovieLike) {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .heightIn(min = 34.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color.White)
                            .clickable { onMoviePlayClick() }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                            .testTag("meta_morph_play_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.Play,
                            contentDescription = "Play",
                            tint = Color(0xFF101114),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Play",
                            color = Color(0xFF101114),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    if (activeStreamLabel != null) {
                        MetaCurvedActionButton(
                            icon = AppIcons.Dns,
                            label = "Server",
                            filled = isStreamExpanded,
                            tag = "meta_morph_active_stream_button",
                            onClick = onMovieServersClick
                        )
                    }
                } else if (activeStreamLabel != null) {
                    MetaCurvedActionButton(
                        icon = AppIcons.Play,
                        label = activeStreamLabel,
                        filled = isStreamExpanded,
                        tag = "meta_morph_active_stream_button",
                        onClick = onExpandStreams
                    )
                }
                MetaCurvedActionButton(
                    icon = if (isSaved) AppIcons.Bookmark else AppIcons.BookmarkBorder,
                    label = if (isSaved) "Saved" else "Save",
                    filled = isSaved,
                    tag = "meta_morph_save_button",
                    onClick = onToggleWatchlist
                )
                MetaCurvedActionButton(
                    icon = AppIcons.Description,
                    label = "Description",
                    filled = false,
                    tag = "meta_morph_description_button",
                    onClick = onOpenDescription
                )
                MetaCurvedActionButton(
                    icon = AppIcons.SeeDownloads,
                    label = "See Downloads",
                    filled = false,
                    tag = "meta_morph_see_downloads_button",
                    onClick = onSeeDownloads
                )
                if (hasRecommendations) {
                    MetaCurvedActionButton(
                        icon = AppIcons.ViewList,
                        label = "Recommendations",
                        filled = isRecommendationsOpen,
                        tag = "meta_morph_recommendations_button",
                        onClick = onToggleRecommendations
                    )
                }
            }
        }

        if (hasPinnedRight) {
            Row(
                modifier = Modifier.padding(start = 6.dp, end = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasMultipleChunks) {
                    MetaRangeChipButton(
                        label = rangeLabel,
                        onClick = onOpenRangePicker
                    )
                }
                if (hasMultiSeason && activeStreamLabel != null) {
                    MetaCurvedActionButton(
                        icon = AppIcons.Play,
                        label = activeStreamLabel,
                        filled = isStreamExpanded,
                        tag = "meta_morph_pinned_stream_button",
                        onClick = onExpandStreams
                    )
                }
            }
        }
    }
}

@Composable
internal fun MetaScrollMorphStickyBar(
    seasons: List<MetaSeasonGroup>,
    selectedSeasonIndex: Int,
    hasMultipleChunks: Boolean,
    rangeLabel: String,
    isSaved: Boolean,
    hasEpisodes: Boolean,
    isMovieLike: Boolean,
    activeStreamLabel: String?,
    isStreamExpanded: Boolean,
    hasRecommendations: Boolean,
    isRecommendationsOpen: Boolean,
    glassState: GlassBlurState,
    blurRadiusDp: Float,
    onSelectSeason: (Int) -> Unit,
    onOpenRangePicker: () -> Unit,
    onExpandStreams: () -> Unit,
    onMoviePlayClick: () -> Unit,
    onMovieServersClick: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onOpenDescription: () -> Unit,
    onSeeDownloads: () -> Unit,
    onToggleRecommendations: () -> Unit
) {
    GlassBackdropBox(
        glassState = glassState,
        blurRadiusDp = blurRadiusDp,
        tintColor = AppColors.NavBarBg.copy(alpha = 0.68f),
        borderColor = null,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("meta_scroll_morph_bar")
    ) {
        MetaScrollMorphRow(
            seasons = seasons,
            selectedSeasonIndex = selectedSeasonIndex,
            hasMultipleChunks = hasMultipleChunks,
            rangeLabel = rangeLabel,
            isSaved = isSaved,
            hasEpisodes = hasEpisodes,
            isMovieLike = isMovieLike,
            activeStreamLabel = activeStreamLabel,
            isStreamExpanded = isStreamExpanded,
            hasRecommendations = hasRecommendations,
            isRecommendationsOpen = isRecommendationsOpen,
            onSelectSeason = onSelectSeason,
            onOpenRangePicker = onOpenRangePicker,
            onExpandStreams = onExpandStreams,
            onMoviePlayClick = onMoviePlayClick,
            onMovieServersClick = onMovieServersClick,
            onToggleWatchlist = onToggleWatchlist,
            onOpenDescription = onOpenDescription,
            onSeeDownloads = onSeeDownloads,
            onToggleRecommendations = onToggleRecommendations
        )
    }
}

@Composable
internal fun MetaStickyTopBar(
    title: String,
    isSaved: Boolean,
    revealProgress: Float,
    glassState: GlassBlurState,
    blurRadiusDp: Float,
    onBack: () -> Unit,
    onToggleWatchlist: () -> Unit,
    modifier: Modifier = Modifier,
    morphBarContent: (@Composable () -> Unit)? = null
) {
    val effectiveReveal = if (morphBarContent != null) maxOf(revealProgress, 1f) else revealProgress
    val barAlpha = ((effectiveReveal - 0.04f) / 0.56f).coerceIn(0f, 1f)
    val isInteractive = barAlpha > 0.25f

    GlassBackdropBox(
        glassState = glassState,
        blurRadiusDp = blurRadiusDp,
        tintColor = AppColors.NavBarBg.copy(alpha = 0.62f),
        borderColor = null,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = barAlpha
                translationY = if (barAlpha <= 0.01f) -180f else 0f
            }
            .testTag("meta_sticky_glass_top_bar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(52.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { if (isInteractive) onBack() },
                    enabled = isInteractive,
                    modifier = Modifier.testTag("meta_sticky_back_button")
                ) {
                    Icon(
                        imageVector = AppIcons.ChevronBack,
                        contentDescription = "Back",
                        tint = AppColors.TextPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Text(
                    text = title,
                    color = AppColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                IconButton(
                    onClick = { if (isInteractive) onToggleWatchlist() },
                    enabled = isInteractive,
                    modifier = Modifier.testTag("meta_sticky_save_button")
                ) {
                    Icon(
                        imageVector = if (isSaved) AppIcons.Bookmark else AppIcons.BookmarkBorder,
                        contentDescription = "Save to Library",
                        tint = AppColors.TextPrimary,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
            if (morphBarContent != null) {
                morphBarContent()
            }
        }
    }
}

private enum class RecommendationsDrawerTab(val label: String) {
    MoreLikeThis("More Like This"),
    Recommendations("Recommendations")
}

/**
 * DeepSeek-style split left slide drawer displaying More Like This / Recommendations tabs cleanly.
 */
@Composable
internal fun MetaRecommendationsSplitDrawer(
    recommendations: List<MediaCardItem>,
    onClose: () -> Unit,
    onSelectMedia: (MediaCardItem, Rect?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var activeTab by remember { mutableStateOf(RecommendationsDrawerTab.MoreLikeThis) }
    val displayedItems = remember(recommendations, activeTab) {
        when (activeTab) {
            RecommendationsDrawerTab.MoreLikeThis -> recommendations
            RecommendationsDrawerTab.Recommendations -> recommendations.sortedByDescending {
                it.score?.toDoubleOrNull() ?: 0.0
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(AppColors.Surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("meta_recommendations_drawer")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 6.dp, top = 10.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeTab.label,
                    color = AppColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${displayedItems.size} similar titles",
                    color = AppColors.TextMuted,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier.testTag("meta_recommendations_drawer_close")
            ) {
                Icon(
                    imageVector = AppIcons.Close,
                    contentDescription = "Close recommendations",
                    tint = AppColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RecommendationsDrawerTab.entries.forEach { tab ->
                val selected = tab == activeTab
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 34.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) AppColors.Primary else AppColors.SurfaceCard)
                        .clickable { activeTab = tab }
                        .padding(horizontal = 13.dp, vertical = 7.dp)
                        .testTag("meta_drawer_tab_${tab.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tab.label,
                        color = if (selected) AppColors.OnPrimary else AppColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(
                items = displayedItems,
                key = { idx, item -> "drawer_rec_${activeTab.name}_${idx}_${item.url}" }
            ) { idx, rec ->
                var itemBounds by remember { mutableStateOf<Rect?>(null) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .onGloballyPositioned { itemBounds = it.boundsInRoot() }
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectMedia(rec, itemBounds) }
                        .padding(horizontal = 8.dp, vertical = 7.dp)
                        .testTag("meta_drawer_rec_item_$idx"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(7.dp))
                            .background(AppColors.SurfaceCard),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!rec.posterUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = buildCoilRequest(context, rec.posterUrl, rec.posterHeaders),
                                contentDescription = rec.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = AppIcons.mediaTypeIcon(rec.type),
                                contentDescription = null,
                                tint = AppColors.TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = rec.title,
                            color = AppColors.TextPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 17.sp
                        )
                        val metaLine = listOfNotNull(
                            rec.score?.takeIf { it.isNotBlank() }?.let { "★ $it" },
                            rec.year?.takeIf { it > 0 }?.toString(),
                            rec.type.takeIf { it.isNotBlank() },
                            rec.apiName.takeIf { it.isNotBlank() }?.let { ProviderController.abbreviateName(it) }
                        ).joinToString(" · ")
                        if (metaLine.isNotBlank()) {
                            Text(
                                text = metaLine,
                                color = AppColors.TextMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    Icon(
                        imageVector = AppIcons.ChevronRight,
                        contentDescription = null,
                        tint = AppColors.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
