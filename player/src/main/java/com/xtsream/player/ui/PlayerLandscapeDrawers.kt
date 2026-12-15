package com.xtsream.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.xtsream.player.model.PlayerEpisodeEntry
import com.xtsream.player.model.PlayerServerEntry
import com.xtsream.player.model.PlayerSubtitleCue
import com.xtsream.player.model.PlayerUiState
import java.util.Locale

typealias PlayerGlassContainer = @Composable (
    modifier: Modifier,
    shape: Shape,
    content: @Composable BoxScope.() -> Unit
) -> Unit

internal val PLAYER_SPEED_PRESETS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

private enum class AdjustSubmenu(val title: String) {
    Root("Adjust"),
    Quality("Quality"),
    Audio("Audio"),
    Caption("Captions"),
    Speed("Speed")
}

private val DrawerDockedShape = RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp)

@Composable
internal fun PlayerLandscapeAdjustDrawer(
    state: PlayerUiState,
    glassContainer: PlayerGlassContainer,
    onSelectVideoTrack: (String?) -> Unit,
    onSelectAudioTrack: (String) -> Unit,
    onSelectSubtitleTrack: (String?) -> Unit,
    onShiftSubtitleDelay: (Long) -> Unit,
    onSetSubtitleDelay: (Long) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.secondary
    var submenu by remember { mutableStateOf(AdjustSubmenu.Root) }

    val hasMultiQuality = state.videoTracks.size > 1
    val hasMultiAudio = state.audioTracks.size > 1
    val hasSubtitles = state.subtitleTracks.isNotEmpty()
    val hasMultiSubtitles = state.subtitleTracks.size > 1

    val currentQualityLabel = remember(
        state.selectedVideoTrackId,
        state.videoTracks,
        state.activeSource?.qualityLabel,
        state.videoHeight
    ) {
        when {
            state.selectedVideoTrackId != null ->
                state.videoTracks.firstOrNull { it.id == state.selectedVideoTrackId }?.label ?: "Original"
            hasMultiQuality -> "Auto"
            state.videoTracks.size == 1 -> state.videoTracks.first().label
            !state.activeSource?.qualityLabel.isNullOrBlank() -> state.activeSource!!.qualityLabel
            state.videoHeight > 0 -> "${state.videoHeight}p"
            else -> "Original"
        }
    }
    val currentAudioLabel = remember(state.selectedAudioTrackId, state.audioTracks, state.activeSource?.audioTag) {
        state.audioTracks.firstOrNull { it.id == state.selectedAudioTrackId }?.label
            ?: state.audioTracks.firstOrNull()?.label
            ?: state.activeSource?.audioTag?.takeIf { it.isNotBlank() }
            ?: "Default"
    }
    val currentCaptionLabel = remember(state.subtitlesEnabled, state.selectedSubtitleTrackId, state.subtitleTracks) {
        if (!state.subtitlesEnabled || state.selectedSubtitleTrackId == null) "Off"
        else state.subtitleTracks.firstOrNull { it.id == state.selectedSubtitleTrackId }?.label ?: "On"
    }
    val currentSpeedLabel = "${formatSpeedLabel(state.playbackSpeed)}x"

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() },
        contentAlignment = Alignment.CenterEnd
    ) {
        val drawerWidth = (maxWidth * 0.36f).coerceIn(270.dp, 340.dp)
        val maxContentHeight = (maxHeight * 0.78f).coerceAtLeast(180.dp)

        glassContainer(
            Modifier
                .width(drawerWidth)
                .wrapContentHeight()
                .animateContentSize(animationSpec = tween(180))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
                .testTag("player_landscape_adjust_drawer"),
            DrawerDockedShape
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                DrawerHeader(
                    title = submenu.title,
                    showBack = submenu != AdjustSubmenu.Root,
                    onBack = { submenu = AdjustSubmenu.Root },
                    onClose = onDismiss
                )

                AnimatedContent(
                    targetState = submenu,
                    transitionSpec = {
                        val toRoot = targetState == AdjustSubmenu.Root
                        (slideInHorizontally(animationSpec = tween(180)) { width ->
                            if (toRoot) -width / 3 else width / 3
                        } + fadeIn(tween(160))) togetherWith (slideOutHorizontally(animationSpec = tween(150)) { width ->
                            if (toRoot) width / 3 else -width / 3
                        } + fadeOut(tween(120)))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight(),
                    label = "adjust_drawer_submenu"
                ) { page ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxContentHeight)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        when (page) {
                            AdjustSubmenu.Root -> {
                                AdjustRootRow(
                                    icon = PlayerIcons.Quality,
                                    label = "Quality",
                                    value = currentQualityLabel,
                                    showChevron = hasMultiQuality,
                                    enabled = hasMultiQuality,
                                    onClick = { submenu = AdjustSubmenu.Quality }
                                )
                                AdjustRootRow(
                                    icon = PlayerIcons.Audio,
                                    label = "Audio",
                                    value = currentAudioLabel,
                                    showChevron = hasMultiAudio,
                                    enabled = hasMultiAudio,
                                    onClick = { submenu = AdjustSubmenu.Audio }
                                )
                                if (hasSubtitles) {
                                    AdjustRootRow(
                                        icon = PlayerIcons.SubtitlesOn,
                                        label = "Caption",
                                        value = currentCaptionLabel,
                                        showChevron = true,
                                        enabled = true,
                                        onClick = { submenu = AdjustSubmenu.Caption }
                                    )
                                }
                                AdjustRootRow(
                                    icon = PlayerIcons.Speed,
                                    label = "Speed",
                                    value = currentSpeedLabel,
                                    showChevron = true,
                                    enabled = true,
                                    onClick = { submenu = AdjustSubmenu.Speed }
                                )
                                Text(
                                    text = "Decoder: ${state.backendMode.label}",
                                    color = Color.White.copy(alpha = 0.56f),
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }

                            AdjustSubmenu.Quality -> {
                                AdjustOptionRow(
                                    title = "Auto",
                                    subtitle = "Adaptive resolution",
                                    selected = state.selectedVideoTrackId == null,
                                    accent = accent,
                                    onClick = {
                                        onSelectVideoTrack(null)
                                        onDismiss()
                                    }
                                )
                                state.videoTracks.forEach { track ->
                                    AdjustOptionRow(
                                        title = track.label,
                                        subtitle = track.detail,
                                        selected = track.id == state.selectedVideoTrackId,
                                        accent = accent,
                                        onClick = {
                                            onSelectVideoTrack(track.id)
                                            onDismiss()
                                        }
                                    )
                                }
                            }

                            AdjustSubmenu.Audio -> {
                                state.audioTracks.forEach { track ->
                                    AdjustOptionRow(
                                        title = track.label,
                                        subtitle = track.detail,
                                        selected = track.id == state.selectedAudioTrackId,
                                        accent = accent,
                                        onClick = {
                                            onSelectAudioTrack(track.id)
                                            onDismiss()
                                        }
                                    )
                                }
                            }

                            AdjustSubmenu.Caption -> {
                                SubtitleSyncPanel(
                                    delayMs = state.subtitleDelayMs,
                                    currentPositionMs = state.currentPositionMs,
                                    cues = state.subtitleCues,
                                    onShiftDelay = onShiftSubtitleDelay,
                                    onSetDelay = onSetSubtitleDelay,
                                    textPrimary = Color.White,
                                    textSecondary = Color.White.copy(alpha = 0.72f),
                                    accent = accent,
                                    surfaceTint = Color.White.copy(alpha = 0.11f)
                                )
                                AdjustOptionRow(
                                    title = "Off",
                                    subtitle = "Hide subtitles",
                                    selected = !state.subtitlesEnabled || state.selectedSubtitleTrackId == null,
                                    accent = accent,
                                    onClick = {
                                        onSelectSubtitleTrack(null)
                                        onDismiss()
                                    }
                                )
                                state.subtitleTracks.forEach { track ->
                                    AdjustOptionRow(
                                        title = track.label,
                                        subtitle = track.detail,
                                        selected = state.subtitlesEnabled && track.id == state.selectedSubtitleTrackId,
                                        accent = accent,
                                        onClick = {
                                            onSelectSubtitleTrack(track.id)
                                            onDismiss()
                                        }
                                    )
                                }
                            }

                            AdjustSubmenu.Speed -> {
                                PLAYER_SPEED_PRESETS.forEach { spd ->
                                    val selected = kotlin.math.abs(state.playbackSpeed - spd) < 0.02f
                                    val title = if (spd == 1.0f) "Normal (1.0x)" else "${formatSpeedLabel(spd)}x"
                                    AdjustOptionRow(
                                        title = title,
                                        subtitle = null,
                                        selected = selected,
                                        accent = accent,
                                        onClick = {
                                            onSelectSpeed(spd)
                                            onDismiss()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlayerLandscapeEpisodesDrawer(
    episodes: List<PlayerEpisodeEntry>,
    glassContainer: PlayerGlassContainer,
    onSelectEpisode: (PlayerEpisodeEntry) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.secondary
    val context = LocalContext.current

    val distinctSeasons = remember(episodes) {
        episodes.mapNotNull { it.season }.distinct()
    }
    val initialSeason = remember(episodes, distinctSeasons) {
        episodes.firstOrNull { it.isPlaying }?.season ?: distinctSeasons.firstOrNull()
    }
    var selectedSeason by remember(initialSeason) { mutableStateOf(initialSeason) }

    val filteredEpisodes = remember(episodes, selectedSeason, distinctSeasons) {
        if (distinctSeasons.size <= 1 || selectedSeason == null) episodes
        else episodes.filter { it.season == selectedSeason }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() },
        contentAlignment = Alignment.CenterEnd
    ) {
        val drawerWidth = (maxWidth * 0.42f).coerceIn(310.dp, 400.dp)
        glassContainer(
            Modifier
                .width(drawerWidth)
                .fillMaxHeight()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
                .testTag("player_landscape_episodes_drawer"),
            DrawerDockedShape
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                DrawerHeader(
                    title = "Episodes (${filteredEpisodes.size})",
                    onClose = onDismiss
                )

                if (distinctSeasons.size > 1) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(distinctSeasons, key = { "player_season_$it" }) { sNum ->
                            val isActive = sNum == selectedSeason
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isActive) Color.White
                                        else Color.White.copy(alpha = 0.12f)
                                    )
                                    .clickable { selectedSeason = sNum }
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Season $sNum",
                                    color = if (isActive) Color(0xFF121215) else Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredEpisodes, key = { it.key }) { ep ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (ep.isPlaying) Color.White.copy(alpha = 0.12f)
                                    else Color.Transparent
                                )
                                .clickable {
                                    onSelectEpisode(ep)
                                    onDismiss()
                                }
                                .padding(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Large Meta-style Notched Episode Thumbnail
                            PlayerNotchedEpisodeThumb(
                                thumbnailUrl = ep.thumbnailUrl,
                                headers = ep.thumbnailHeaders,
                                episodeNumber = ep.number,
                                score = ep.score,
                                hasSub = ep.hasSub,
                                hasDub = ep.hasDub,
                                contentDescription = ep.title,
                                context = context
                            )

                            Spacer(modifier = Modifier.width(10.dp))

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val display = if (ep.number != null && !ep.title.startsWith("Episode", ignoreCase = true)) {
                                    "${ep.number}. ${ep.title}"
                                } else {
                                    ep.title
                                }
                                Text(
                                    text = display,
                                    color = if (ep.isPlaying) accent else Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (ep.isPlaying) FontWeight.Bold else FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    lineHeight = 16.sp
                                )
                                if (ep.isPlaying) {
                                    Text(
                                        text = "Playing",
                                        color = accent,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else if (!ep.subtitle.isNullOrBlank()) {
                                    Text(
                                        text = ep.subtitle,
                                        color = Color.White.copy(alpha = 0.64f),
                                        fontSize = 10.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val PlayerStarIcon: ImageVector by lazy {
    ImageVector.Builder("ep_star", 24.dp, 24.dp, 24f, 24f).apply {
        addPath(
            pathData = PathParser()
                .parsePathString("M21.95 10.605a1.75 1.75 0 0 1-.5.86l-3.3 3.22a.4.4 0 0 0-.08.12a.3.3 0 0 0 0 .14l.78 4.56c.065.336.03.684-.1 1a1.65 1.65 0 0 1-.61.77a1.83 1.83 0 0 1-.92.35h-.13a1.8 1.8 0 0 1-.84-.21l-4.1-2.14a.28.28 0 0 0-.28 0l-4.1 2.15a1.9 1.9 0 0 1-1 .21a1.83 1.83 0 0 1-.93-.35a1.75 1.75 0 0 1-.61-.78a1.8 1.8 0 0 1-.1-1l.78-4.55a.23.23 0 0 0 0-.14a.4.4 0 0 0-.07-.12l-3.3-3.24a1.8 1.8 0 0 1-.49-.85a1.75 1.75 0 0 1 0-1a1.81 1.81 0 0 1 1.49-1.21l4.5-.66a.18.18 0 0 0 .12-.05a.3.3 0 0 0 .09-.11l2.1-4.18c.143-.3.369-.553.65-.73a1.79 1.79 0 0 1 2.57.74l2.08 4.16a.4.4 0 0 0 .1.12a.2.2 0 0 0 .13.05l4.57.66c.332.05.644.192.9.41c.251.217.441.496.55.81c.106.32.124.662.05.99")
                .toNodes(),
            fill = SolidColor(Color(0xFF161209))
        )
    }.build()
}

@Composable
private fun PlayerNotchedEpisodeThumb(
    thumbnailUrl: String?,
    headers: Map<String, String>,
    episodeNumber: Int?,
    score: String?,
    hasSub: Boolean,
    hasDub: Boolean,
    contentDescription: String,
    context: android.content.Context
) {
    val shape = RoundedCornerShape(10.dp)
    val pairedSubDub = hasSub && hasDub
    val subShape = if (pairedSubDub) {
        RoundedCornerShape(
            topStart = CornerSize(50),
            topEnd = CornerSize(3.dp),
            bottomEnd = CornerSize(3.dp),
            bottomStart = CornerSize(50)
        )
    } else RoundedCornerShape(50)
    val dubShape = if (pairedSubDub) {
        RoundedCornerShape(
            topStart = CornerSize(3.dp),
            topEnd = CornerSize(50),
            bottomEnd = CornerSize(50),
            bottomStart = CornerSize(3.dp)
        )
    } else RoundedCornerShape(50)

    val hasRating = !score.isNullOrBlank()
    val hasEp = episodeNumber != null
    val hasSubDub = hasSub || hasDub

    Box(
        modifier = Modifier
            .width(138.dp)
            .height(78.dp)
    ) {
        // Offscreen image box with genuine transparent DstOut corner cutouts so glass drawer shows through
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val rOuter = 9.dp.toPx()
                    if (hasRating) {
                        val cw = 44.dp.toPx()
                        val ch = 22.dp.toPx()
                        drawRoundRect(
                            color = Color.Black,
                            topLeft = androidx.compose.ui.geometry.Offset(size.width - cw, -rOuter),
                            size = androidx.compose.ui.geometry.Size(cw + rOuter, ch + rOuter),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(rOuter, rOuter),
                            blendMode = BlendMode.DstOut
                        )
                    }
                    if (hasEp) {
                        val cw = 44.dp.toPx()
                        val ch = 21.dp.toPx()
                        drawRoundRect(
                            color = Color.Black,
                            topLeft = androidx.compose.ui.geometry.Offset(-rOuter, size.height - ch),
                            size = androidx.compose.ui.geometry.Size(cw + rOuter, ch + rOuter),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(rOuter, rOuter),
                            blendMode = BlendMode.DstOut
                        )
                    }
                    if (hasSubDub) {
                        val cw = if (pairedSubDub) 60.dp.toPx() else 34.dp.toPx()
                        val ch = 21.dp.toPx()
                        drawRoundRect(
                            color = Color.Black,
                            topLeft = androidx.compose.ui.geometry.Offset(size.width - cw, size.height - ch),
                            size = androidx.compose.ui.geometry.Size(cw + rOuter, ch + rOuter),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(rOuter, rOuter),
                            blendMode = BlendMode.DstOut
                        )
                    }
                }
                .background(Color(0xFF23252C)),
            contentAlignment = Alignment.Center
        ) {
            if (!thumbnailUrl.isNullOrBlank()) {
                val req = remember(thumbnailUrl, headers) {
                    ImageRequest.Builder(context)
                        .data(thumbnailUrl)
                        .crossfade(true)
                        .apply {
                            if (headers.isNotEmpty()) {
                                val nh = NetworkHeaders.Builder().apply {
                                    headers.forEach { (k, v) ->
                                        if (k.isNotBlank() && v.isNotBlank()) set(k, v)
                                    }
                                }.build()
                                httpHeaders(nh)
                            }
                        }
                        .build()
                }
                AsyncImage(
                    model = req,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Top-right rating pill sitting inside transparent corner cutout
        if (hasRating) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 2.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFFF5BE18))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    imageVector = PlayerStarIcon,
                    contentDescription = null,
                    tint = Color(0xFF161209),
                    modifier = Modifier.size(8.dp)
                )
                Text(
                    text = score!!,
                    color = Color(0xFF161209),
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }
        }

        // Bottom-left EP pill inside transparent corner cutout
        if (hasEp) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 2.dp, start = 2.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF2B2D36))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "EP $episodeNumber",
                    color = Color.White,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }

        // Bottom-right Sub/Dub Joined Pill Cluster inside transparent corner cutout
        if (hasSubDub) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 2.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (hasSub) {
                    Box(
                        modifier = Modifier
                            .clip(subShape)
                            .background(Color.White.copy(alpha = 0.92f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "SUB",
                            color = Color(0xFF121215),
                            fontSize = 8.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
                if (hasDub) {
                    Box(
                        modifier = Modifier
                            .clip(dubShape)
                            .background(Color.White.copy(alpha = 0.92f))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "DUB",
                            color = Color(0xFF121215),
                            fontSize = 8.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlayerLandscapeServersDrawer(
    servers: List<PlayerServerEntry>,
    audioFilter: String?,
    onAudioFilterChange: (String?) -> Unit,
    glassContainer: PlayerGlassContainer,
    onSelectServer: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.secondary

    val hasSub = remember(servers) { servers.any { it.audioTag.equals("SUB", ignoreCase = true) } }
    val hasDub = remember(servers) { servers.any { it.audioTag.equals("DUB", ignoreCase = true) } }
    val hasBothAudio = hasSub && hasDub

    val filteredServers = remember(servers, audioFilter, hasBothAudio) {
        if (!hasBothAudio || audioFilter.isNullOrBlank()) {
            servers
        } else {
            servers.filter { it.audioTag.equals(audioFilter, ignoreCase = true) }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() },
        contentAlignment = Alignment.CenterEnd
    ) {
        val drawerWidth = (maxWidth * 0.39f).coerceIn(290.dp, 370.dp)
        glassContainer(
            Modifier
                .width(drawerWidth)
                .fillMaxHeight()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
                .testTag("player_landscape_servers_drawer"),
            DrawerDockedShape
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Scrolling server list with soft top alpha-feather under the pinned header (no colored gradient)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 52.dp)
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.06f to Color.Black,
                                    1.0f to Color.Black
                                ),
                                blendMode = BlendMode.DstIn
                            )
                        },
                    contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filteredServers, key = { it.id }) { srv ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (srv.isSelected) Color.White.copy(alpha = 0.13f)
                                    else Color.Transparent
                                )
                                .clickable {
                                    onSelectServer(srv.id)
                                    onDismiss()
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = srv.name,
                                    color = if (srv.isSelected) accent else Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (srv.isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (srv.isSelected) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Icon(
                                        imageVector = PlayerIcons.Check,
                                        contentDescription = "Active server",
                                        tint = accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (srv.qualityLabel.isNotBlank()) {
                                    DrawerBadgePill(
                                        text = srv.qualityLabel,
                                        bg = Color.White,
                                        fg = Color(0xFF121215)
                                    )
                                }
                                if (srv.typeBadge.isNotBlank()) {
                                    DrawerBadgePill(
                                        text = srv.typeBadge,
                                        bg = Color.White.copy(alpha = 0.14f),
                                        fg = Color.White.copy(alpha = 0.86f)
                                    )
                                }
                                if (srv.subtitleCount > 0) {
                                    DrawerBadgePill(
                                        text = "CC ${srv.subtitleCount}",
                                        bg = Color.White.copy(alpha = 0.14f),
                                        fg = Color.White.copy(alpha = 0.86f)
                                    )
                                }
                                if (!srv.audioTag.isNullOrBlank()) {
                                    DrawerBadgePill(
                                        text = srv.audioTag,
                                        bg = Color.White.copy(alpha = 0.86f),
                                        fg = Color(0xFF121215)
                                    )
                                }
                            }
                        }
                    }
                }

                // Pinned frosted header row with Sub / Dub filter pills on top right
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .padding(start = 14.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Servers (${filteredServers.size})",
                        color = Color.White,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (hasBothAudio) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(end = 4.dp)
                        ) {
                            listOf("SUB" to "Sub", "DUB" to "Dub").forEach { (key, label) ->
                                val selected = audioFilter.equals(key, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (selected) Color.White else Color.White.copy(alpha = 0.14f)
                                        )
                                        .clickable {
                                            onAudioFilterChange(if (selected) null else key)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = label,
                                        color = if (selected) Color(0xFF121215) else Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = PlayerIcons.Close,
                            contentDescription = "Close drawer",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerHeader(
    title: String,
    showBack: Boolean = false,
    onBack: () -> Unit = {},
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (showBack) 4.dp else 14.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showBack) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = PlayerIcons.ChevronBack,
                    contentDescription = "Back",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Text(
            text = title,
            color = Color.White,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(
            onClick = onClose,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = PlayerIcons.Close,
                contentDescription = "Close drawer",
                tint = Color.White,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun AdjustRootRow(
    icon: ImageVector,
    label: String,
    value: String,
    showChevron: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 10.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White.copy(alpha = 0.86f),
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            color = Color.White.copy(alpha = 0.72f),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 110.dp)
        )
        if (showChevron) {
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = PlayerIcons.ChevronRight,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.64f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun AdjustOptionRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (selected) accent else Color.White.copy(alpha = 0.90f),
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = Color.White.copy(alpha = 0.58f),
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (selected) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = PlayerIcons.Check,
                contentDescription = "Selected",
                tint = accent,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun DrawerBadgePill(
    text: String,
    bg: Color,
    fg: Color
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            color = fg,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

@Composable
internal fun SubtitleSyncPanel(
    delayMs: Long,
    currentPositionMs: Long,
    cues: List<PlayerSubtitleCue>,
    onShiftDelay: (Long) -> Unit,
    onSetDelay: (Long) -> Unit,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    surfaceTint: Color
) {
    var showAdvanceCues by remember { mutableStateOf(false) }

    val formattedDelay = remember(delayMs) {
        when {
            delayMs == 0L -> "0 ms"
            delayMs > 0L -> String.format(Locale.US, "+%.1fs", delayMs / 1000f)
            else -> String.format(Locale.US, "%.1fs", delayMs / 1000f)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(surfaceTint)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = PlayerIcons.SyncClock,
                contentDescription = null,
                tint = textPrimary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Subtitle Sync",
                color = textPrimary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = formattedDelay,
                color = if (delayMs == 0L) textSecondary else accent,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SyncControlChip(
                label = "-0.5s",
                active = false,
                textPrimary = textPrimary,
                accent = accent,
                onClick = { onShiftDelay(-500L) },
                modifier = Modifier.weight(1f)
            )
            SyncControlChip(
                label = "Reset",
                active = delayMs == 0L,
                textPrimary = textPrimary,
                accent = accent,
                onClick = { onSetDelay(0L) },
                modifier = Modifier.weight(1f)
            )
            SyncControlChip(
                label = "+0.5s",
                active = false,
                textPrimary = textPrimary,
                accent = accent,
                onClick = { onShiftDelay(500L) },
                modifier = Modifier.weight(1f)
            )
            SyncControlChip(
                label = if (showAdvanceCues) "Hide" else "Advance",
                active = showAdvanceCues,
                textPrimary = textPrimary,
                accent = accent,
                onClick = { showAdvanceCues = !showAdvanceCues },
                modifier = Modifier.weight(1.15f)
            )
        }

        if (showAdvanceCues) {
            if (cues.isEmpty()) {
                Text(
                    text = "Play captions or load an external subtitle to pick a spoken line to sync.",
                    color = textSecondary,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            } else {
                val nearbyCues = remember(cues, currentPositionMs) {
                    val nearestIdx = cues.indexOfFirst { it.endMs >= currentPositionMs - 15_000L }
                        .takeIf { it >= 0 } ?: 0
                    cues.drop((nearestIdx - 2).coerceAtLeast(0)).take(18)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 170.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    nearbyCues.forEach { cue ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(textPrimary.copy(alpha = 0.06f))
                                .clickable {
                                    onSetDelay(currentPositionMs - cue.startMs)
                                    showAdvanceCues = false
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = formatDurationMs(cue.startMs),
                                color = accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = cue.text.replace('\n', ' '),
                                color = textPrimary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncControlChip(
    label: String,
    active: Boolean,
    textPrimary: Color,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) accent.copy(alpha = 0.22f) else textPrimary.copy(alpha = 0.09f))
            .clickable { onClick() }
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) accent else textPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

internal fun formatSpeedLabel(speed: Float): String {
    val rounded = kotlin.math.round(speed * 100f) / 100f
    return if (rounded == rounded.toInt().toFloat()) {
        "${rounded.toInt()}.0"
    } else {
        rounded.toString().trimEnd('0').let { if (it.endsWith('.')) "${it}0" else it }
    }
}
