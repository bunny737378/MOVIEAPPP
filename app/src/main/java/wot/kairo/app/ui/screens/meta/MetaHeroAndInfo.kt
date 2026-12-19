package wot.kairo.app.ui.screens.meta

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import wot.kairo.app.data.WatchProgressEntry
import wot.kairo.app.ui.components.AppIcons
import wot.kairo.app.ui.components.GlassBackdropBox
import wot.kairo.app.ui.components.buildCoilRequest
import wot.kairo.app.ui.components.glassBlurSource
import wot.kairo.app.ui.components.horizontalScrollEdgeFade
import wot.kairo.app.ui.components.rememberGlassBlurState
import wot.kairo.app.ui.theme.AppColors
import wot.kairo.provider.data.MetaEpisodeItem
import wot.kairo.provider.data.MetaUiData

private val PureWhiteCtaInk = Color(0xFF101114)

@Composable
internal fun MetaTopBanner(
    meta: MetaUiData,
    fallbackPoster: String?,
    bannerHeight: Dp,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val heroImg = meta.backgroundUrl ?: meta.posterUrl ?: fallbackPoster

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(bannerHeight)
            .background(AppColors.Surface)
            .testTag("meta_top_banner")
    ) {
        if (!heroImg.isNullOrBlank()) {
            AsyncImage(
                model = buildCoilRequest(context, heroImg, meta.posterHeaders),
                contentDescription = meta.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to AppColors.Background.copy(alpha = 0.68f),
                            0.36f to Color.Transparent,
                            0.74f to AppColors.Background.copy(alpha = 0.30f),
                            1.0f to AppColors.Background
                        )
                    )
                )
        )

        Box(
            modifier = Modifier
                .statusBarsPadding()
                .padding(horizontal = 6.dp, vertical = 6.dp)
                .size(48.dp)
                .clip(CircleShape)
                .clickable { onBack() }
                .testTag("meta_banner_back_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = AppIcons.ChevronBack,
                contentDescription = "Back",
                tint = Color.White,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

/**
 * Full-bleed frosted blur overlay over Hero Banner when 0 stream servers are found.
 */
@Composable
internal fun MetaUnavailableBannerOverlay(
    meta: MetaUiData,
    episode: MetaEpisodeItem?,
    fallbackPoster: String?,
    bannerHeight: Dp,
    blurRadiusDp: Float,
    errorText: String? = null,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val bannerGlassState = rememberGlassBlurState()
    val heroImg = meta.backgroundUrl ?: meta.posterUrl ?: fallbackPoster
    val cardThumb = episode?.posterUrl ?: meta.posterUrl ?: heroImg

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(bannerHeight)
            .background(AppColors.Background)
            .testTag("meta_unavailable_banner_overlay")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .glassBlurSource(bannerGlassState)
                .background(AppColors.Background)
        ) {
            if (!heroImg.isNullOrBlank()) {
                AsyncImage(
                    model = buildCoilRequest(context, heroImg, meta.posterHeaders),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(AppColors.Background.copy(alpha = 0.25f))
            )
        }

        GlassBackdropBox(
            glassState = bannerGlassState,
            blurRadiusDp = blurRadiusDp,
            tintColor = AppColors.NavBarBg.copy(alpha = 0.62f),
            borderColor = null,
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { onBack() }
                        .testTag("meta_unavailable_back_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.ChevronBack,
                        contentDescription = "Close unavailable overlay",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(if (episode?.posterUrl != null) 118.dp else 72.dp)
                            .aspectRatio(if (episode?.posterUrl != null) 16f / 9f else 2f / 3f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(AppColors.SurfaceCard),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!cardThumb.isNullOrBlank()) {
                            AsyncImage(
                                model = buildCoilRequest(context, cardThumb, meta.posterHeaders),
                                contentDescription = meta.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = AppIcons.mediaTypeIcon(meta.typeLabel),
                                contentDescription = null,
                                tint = AppColors.TextMuted,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val displayTitle = episode?.let { ep ->
                            if (ep.number != null && !ep.title.startsWith("Episode", ignoreCase = true)) {
                                "${ep.number}. ${ep.title}"
                            } else ep.title
                        } ?: meta.title
                        Text(
                            text = displayTitle,
                            color = AppColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 19.sp
                        )

                        val epInfo = if (episode != null) {
                            val s = episode.season?.takeIf { it > 0 }?.let { "S${it.toString().padStart(2, '0')}" }
                            val e = episode.number?.takeIf { it >= 0 }?.let { "E${it.toString().padStart(2, '0')}" }
                            val se = listOfNotNull(s, e).joinToString("").takeIf { it.isNotBlank() }
                            val rt = episode.runTime?.takeIf { it > 0 }?.let { "${it}m" }
                            listOfNotNull(se, rt).joinToString(" · ")
                        } else {
                            listOfNotNull(
                                meta.year?.takeIf { it > 0 }?.toString(),
                                meta.durationMinutes?.takeIf { it > 0 }?.let { "${it}m" }
                            ).joinToString(" · ")
                        }
                        if (epInfo.isNotBlank()) {
                            Text(
                                text = epInfo,
                                color = AppColors.TextSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.height(2.dp))

                        Text(
                            text = errorText?.takeIf { it.isNotBlank() }
                                ?: if (episode != null) "This episode is not available" else "No servers available",
                            color = AppColors.Danger,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun MetaTitleAndActions(
    meta: MetaUiData,
    isSaved: Boolean,
    hasEpisodes: Boolean,
    activeStreamLabel: String? = null,
    isStreamExpanded: Boolean = false,
    continueProgress: WatchProgressEntry? = null,
    movieProgressFraction: Float = 0f,
    hasRecommendations: Boolean = false,
    isRecommendationsOpen: Boolean = false,
    onContinueClick: (() -> Unit)? = null,
    onToggleRecommendations: () -> Unit = {},
    onExpandStreams: () -> Unit = {},
    onToggleWatchlist: () -> Unit,
    onOpenDescription: () -> Unit,
    onSeeDownloads: () -> Unit,
    onMoviePlayClick: () -> Unit,
    onMovieServersClick: () -> Unit,
    onDownloadMovie: (() -> Unit)? = null
) {
    val isMovieLike = !hasEpisodes && (meta.isMovieLike || !meta.movieDataUrl.isNullOrBlank())

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
    ) {
        val clearLogoUrl = meta.logoUrl?.trim()?.takeIf { it.isNotBlank() }
        var logoFailed by remember(clearLogoUrl) { mutableStateOf(false) }

        if (clearLogoUrl != null && !logoFailed) {
            AsyncImage(
                model = buildCoilRequest(LocalContext.current, clearLogoUrl, meta.posterHeaders),
                contentDescription = meta.title,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                onError = { logoFailed = true },
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .widthIn(max = 260.dp)
                    .heightIn(min = 38.dp, max = 72.dp)
                    .testTag("meta_title_logo")
            )
        } else {
            Text(
                text = meta.title,
                color = AppColors.Primary,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 28.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .testTag("meta_title_text")
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Provider pill shown for series/catalog entries (removed on Movie Meta per clean layout)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            if (!isMovieLike && meta.sourceDisplayName.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(AppColors.SurfaceCard)
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                        .testTag("meta_provider_pill")
                ) {
                    Text(
                        text = meta.sourceDisplayName,
                        color = AppColors.TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            val metaDetails = listOfNotNull(
                meta.typeLabel.takeIf { it.isNotBlank() },
                meta.score?.takeIf { it.isNotBlank() }?.let { "★ $it" },
                meta.year?.takeIf { it > 0 }?.toString(),
                meta.durationMinutes?.takeIf { it > 0 && isMovieLike }?.let { "${it}m" }
            ).joinToString("  •  ")

            if (metaDetails.isNotBlank()) {
                Text(
                    text = metaDetails,
                    color = AppColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Edge-faded horizontal scrollable action pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScrollEdgeFade(fadeWidthFraction = 0.05f)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isMovieLike && onDownloadMovie != null) {
                MetaCurvedActionButton(
                    icon = AppIcons.Download,
                    label = "Download",
                    filled = false,
                    tag = "meta_action_download_movie_button",
                    onClick = onDownloadMovie
                )
            }

            MetaCurvedActionButton(
                icon = if (isSaved) AppIcons.Bookmark else AppIcons.BookmarkBorder,
                label = if (isSaved) "Saved" else "Save",
                filled = isSaved,
                tag = "meta_action_save_button",
                onClick = onToggleWatchlist
            )

            MetaCurvedActionButton(
                icon = AppIcons.Description,
                label = "Description",
                filled = false,
                tag = "meta_action_description_button",
                onClick = onOpenDescription
            )

            MetaCurvedActionButton(
                icon = AppIcons.SeeDownloads,
                label = "See Downloads",
                filled = false,
                tag = "meta_action_see_downloads_button",
                onClick = onSeeDownloads
            )

            if (isMovieLike) {
                // Reveal "Server" selector pill once a movie playback session has started (no duplicate Movie (N) pill)
                if (activeStreamLabel != null) {
                    MetaCurvedActionButton(
                        icon = AppIcons.Dns,
                        label = "Server",
                        filled = isStreamExpanded,
                        tag = "meta_action_active_stream_button",
                        onClick = onMovieServersClick
                    )
                }
            } else if (activeStreamLabel != null) {
                MetaCurvedActionButton(
                    icon = AppIcons.Play,
                    label = activeStreamLabel,
                    filled = isStreamExpanded,
                    tag = "meta_action_active_stream_button",
                    onClick = onExpandStreams
                )
            }

            if (hasRecommendations) {
                MetaCurvedActionButton(
                    icon = AppIcons.ViewList,
                    label = "Recommendations",
                    filled = isRecommendationsOpen,
                    tag = "meta_action_recommendations_button",
                    onClick = onToggleRecommendations
                )
            }
        }

        // Pure-white filled "Play" pill cleanly BELOW Save / Downloads for Movies
        if (isMovieLike) {
            Spacer(modifier = Modifier.height(12.dp))
            val playLabel = if (movieProgressFraction in 0.02f..0.94f && activeStreamLabel == null) {
                "Resume Movie"
            } else {
                "Play"
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
                    .clickable { onMoviePlayClick() }
                    .testTag("meta_movie_play_button"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Play,
                        contentDescription = playLabel,
                        tint = PureWhiteCtaInk,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = playLabel,
                        color = PureWhiteCtaInk,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
                if (movieProgressFraction in 0.02f..0.94f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Color.Black.copy(alpha = 0.14f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(movieProgressFraction)
                                .background(AppColors.Accent)
                        )
                    }
                }
            }
        } else if (continueProgress != null && onContinueClick != null) {
            Spacer(modifier = Modifier.height(12.dp))
            val epNum = continueProgress.episodeNumber
            val continueLabel = if (epNum != null) "Continue from EP $epNum" else "Continue Watching"
            val progFrac = continueProgress.fraction.coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White)
                    .clickable { onContinueClick() }
                    .testTag("meta_continue_episode_button"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 16.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.Play,
                        contentDescription = continueLabel,
                        tint = PureWhiteCtaInk,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = continueLabel,
                        color = PureWhiteCtaInk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (progFrac in 0.02f..0.94f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Color.Black.copy(alpha = 0.14f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progFrac)
                                .background(AppColors.Accent)
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun MetaCurvedActionButton(
    icon: ImageVector,
    label: String,
    filled: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgColor = if (filled) AppColors.Primary else AppColors.SurfaceCard
    val contentColor = if (filled) AppColors.OnPrimary else AppColors.TextPrimary

    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 34.dp)
            .clip(RoundedCornerShape(50))
            .background(bgColor)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            color = contentColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}
