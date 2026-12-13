package com.xtsream.app.ui.screens.meta

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.xtsream.app.ui.components.AppIcons
import com.xtsream.app.ui.components.buildCoilRequest
import com.xtsream.app.ui.theme.AppColors
import com.xtsream.provider.data.MetaUiData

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

        // Top & bottom scrims so status bar / back icon stay legible over bright posters and blend smoothly into background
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
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .size(48.dp)
                .clip(CircleShape)
                .clickable { onBack() }
                .testTag("meta_banner_back_button"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.44f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.ChevronBack,
                    contentDescription = "Back",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
internal fun MetaTitleAndActions(
    meta: MetaUiData,
    isSaved: Boolean,
    hasEpisodes: Boolean,
    onToggleWatchlist: () -> Unit,
    onOpenDescription: () -> Unit,
    onSeeDownloads: () -> Unit,
    onMovieServersClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        // Title placed cleanly BELOW the 16:9 banner
        Text(
            text = meta.title,
            color = AppColors.Primary,
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold,
            lineHeight = 28.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("meta_title_text")
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Provider half-circle pill + small plain writing for Type, Rating & Release Year
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (meta.sourceDisplayName.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(AppColors.SurfaceCard)
                        .border(
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.20f)),
                            shape = RoundedCornerShape(50)
                        )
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
                meta.year?.takeIf { it > 0 }?.toString()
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

        // Half-circle curved action pills: Save, Description, See Downloads (+ Servers for movies)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!hasEpisodes && (meta.isMovieLike || !meta.movieDataUrl.isNullOrBlank())) {
                MetaCurvedActionButton(
                    icon = AppIcons.Play,
                    label = "Servers",
                    filled = true,
                    tag = "meta_action_servers_button",
                    onClick = onMovieServersClick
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
                icon = AppIcons.Download,
                label = "See Downloads",
                filled = false,
                tag = "meta_action_see_downloads_button",
                onClick = onSeeDownloads
            )
        }
    }
}

@Composable
private fun MetaCurvedActionButton(
    icon: ImageVector,
    label: String,
    filled: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    val bgColor = if (filled) AppColors.Primary else AppColors.SurfaceCard
    val contentColor = if (filled) AppColors.OnPrimary else AppColors.TextPrimary
    val borderStroke = if (filled) {
        BorderStroke(0.dp, Color.Transparent)
    } else {
        BorderStroke(0.8.dp, Color.White.copy(alpha = 0.22f))
    }

    Row(
        modifier = Modifier
            .heightIn(min = 32.dp)
            .clip(RoundedCornerShape(50))
            .background(bgColor)
            .border(border = borderStroke, shape = RoundedCornerShape(50))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp)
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
