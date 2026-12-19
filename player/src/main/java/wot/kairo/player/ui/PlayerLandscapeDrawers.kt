package wot.kairo.player.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.crossfade
import wot.kairo.player.model.PlayerChapterEntry
import wot.kairo.player.model.PlayerEpisodeEntry
import wot.kairo.player.model.PlayerServerEntry
import wot.kairo.player.model.PlayerSubtitleCue
import wot.kairo.player.model.PlayerUiState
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
    Subtitles("Subtitles"),
    AdvanceSync("Advance Sync"),
    Chapters("Chapters"),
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
    onImportSubtitle: (Uri) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectChapter: (PlayerChapterEntry) -> Unit = {},
    onDismiss: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.secondary
    var submenu by remember { mutableStateOf(AdjustSubmenu.Root) }
    val subtitlePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onImportSubtitle(uri)
        }
    }

    val hasMultiQuality = state.videoTracks.size > 1
    val hasMultiAudio = state.audioTracks.size > 1

    val currentQualityLabel = remember(
        state.selectedVideoTrackId,
        state.videoTracks,
        state.activeSource?.qualityLabel,
        state.videoHeight
    ) {
        when {
            state.selectedVideoTrackId != null ->
                state.videoTracks.firstOrNull { it.id == state.selectedVideoTrackId }?.label ?: "Original"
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
    val currentSubtitleLabel = remember(state.subtitlesEnabled, state.selectedSubtitleTrackId, state.subtitleTracks) {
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
        val drawerWidth = (maxWidth * 0.37f).coerceIn(280.dp, 355.dp)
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
                    onBack = {
                        submenu = if (submenu == AdjustSubmenu.AdvanceSync) {
                            AdjustSubmenu.Subtitles
                        } else {
                            AdjustSubmenu.Root
                        }
                    },
                    onClose = onDismiss
                )

                AnimatedContent(
                    targetState = submenu,
                    transitionSpec = {
                        val isGoingBack = targetState == AdjustSubmenu.Root ||
                            (initialState == AdjustSubmenu.AdvanceSync && targetState == AdjustSubmenu.Subtitles)
                        (slideInHorizontally(animationSpec = tween(190)) { width ->
                            if (isGoingBack) -width / 3 else width / 3
                        } + fadeIn(tween(160))) togetherWith (slideOutHorizontally(animationSpec = tween(150)) { width ->
                            if (isGoingBack) width / 3 else -width / 3
                        } + fadeOut(tween(120)))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight(),
                    label = "adjust_drawer_submenu"
                ) { page ->
                    if (page == AdjustSubmenu.AdvanceSync) {
                        AdvanceSyncSubPage(
                            cues = state.subtitleCues,
                            currentPositionMs = state.currentPositionMs,
                            delayMs = state.subtitleDelayMs,
                            textPrimary = Color.White,
                            textSecondary = Color.White.copy(alpha = 0.72f),
                            accent = accent,
                            surfaceTint = Color.White.copy(alpha = 0.11f),
                            maxHeight = maxContentHeight,
                            onSelectCue = { cue ->
                                onSetSubtitleDelay(state.currentPositionMs - cue.startMs)
                                submenu = AdjustSubmenu.Subtitles
                            }
                        )
                    } else {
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
                                    AdjustRootRow(
                                        icon = PlayerIcons.SubtitlesOn,
                                        label = "Subtitles",
                                        value = currentSubtitleLabel,
                                        showChevron = true,
                                        enabled = true,
                                        onClick = { submenu = AdjustSubmenu.Subtitles }
                                    )
                                    if (state.chapters.isNotEmpty()) {
                                        val activeChapter = state.chapters.lastOrNull {
                                            state.currentPositionMs >= it.startMs
                                        }
                                        AdjustRootRow(
                                            icon = PlayerIcons.Chapters,
                                            label = "Chapters",
                                            value = activeChapter?.title ?: "${state.chapters.size}",
                                            showChevron = true,
                                            enabled = true,
                                            onClick = { submenu = AdjustSubmenu.Chapters }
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

                                AdjustSubmenu.Subtitles -> {
                                    SubtitleSyncPanel(
                                        delayMs = state.subtitleDelayMs,
                                        onShiftDelay = onShiftSubtitleDelay,
                                        onSetDelay = onSetSubtitleDelay,
                                        onOpenAdvanceSync = { submenu = AdjustSubmenu.AdvanceSync },
                                        textPrimary = Color.White,
                                        textSecondary = Color.White.copy(alpha = 0.72f),
                                        accent = accent,
                                        surfaceTint = Color.White.copy(alpha = 0.11f)
                                    )
                                    ImportSubtitleRow(
                                        textPrimary = Color.White,
                                        textSecondary = Color.White.copy(alpha = 0.72f),
                                        surfaceTint = Color.White.copy(alpha = 0.11f),
                                        onClick = {
                                            subtitlePickerLauncher.launch(arrayOf("*/*"))
                                        }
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

                                AdjustSubmenu.Chapters -> {
                                    state.chapters.forEach { chapter ->
                                        val isCurrent = state.currentPositionMs in chapter.startMs..chapter.endMs
                                        AdjustOptionRow(
                                            title = chapter.title,
                                            subtitle = formatDurationMs(chapter.startMs),
                                            selected = isCurrent,
                                            accent = accent,
                                            onClick = {
                                                onSelectChapter(chapter)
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

                                AdjustSubmenu.AdvanceSync -> Unit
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
                                    .minimumInteractiveComponentSize()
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
                            // Exact Meta Notched Episode Thumbnail with measured quadratic flare DstOut cutouts
                            PlayerNotchedEpisodeThumb(
                                thumbnailUrl = ep.thumbnailUrl,
                                headers = ep.thumbnailHeaders,
                                episodeNumber = ep.number,
                                score = ep.score,
                                hasSub = ep.hasSub,
                                hasDub = ep.hasDub,
                                isDownloaded = ep.isDownloaded,
                                progressFraction = ep.progressFraction,
                                contentDescription = ep.title,
                                context = context
                            )

                            Spacer(modifier = Modifier.width(12.dp))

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
                                    fontSize = 13.5.sp,
                                    fontWeight = if (ep.isPlaying) FontWeight.Bold else FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    lineHeight = 18.sp
                                )
                                if (ep.isPlaying) {
                                    Text(
                                        text = "Playing",
                                        color = accent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else if (!ep.subtitle.isNullOrBlank()) {
                                    Text(
                                        text = ep.subtitle,
                                        color = Color.White.copy(alpha = 0.64f),
                                        fontSize = 11.sp,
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
    isDownloaded: Boolean,
    progressFraction: Float,
    contentDescription: String,
    context: android.content.Context
) {
    val density = LocalDensity.current
    val flareSize = 8.dp
    val notchGap = 2.5.dp
    val badgeH = 17.dp
    val cornerRadius = 11.dp
    val innerCutRadius = 9.dp
    val accent = MaterialTheme.colorScheme.secondary

    var topStartNotchSize by remember { mutableStateOf(IntSize.Zero) }
    var topEndNotchSize by remember { mutableStateOf(IntSize.Zero) }
    var bottomStartNotchSize by remember { mutableStateOf(IntSize.Zero) }
    var imageLoaded by remember(thumbnailUrl) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .width(138.dp)
            .aspectRatio(16f / 9f)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(cornerRadius))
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
                        onState = { st -> imageLoaded = st is AsyncImagePainter.State.Success },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (thumbnailUrl.isNullOrBlank() || !imageLoaded) {
                    Icon(
                        imageVector = PlayerIcons.Movie,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.36f),
                        modifier = Modifier.size(22.dp)
                    )
                }
                if (progressFraction > 0.01f) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                            .align(Alignment.BottomCenter)
                    ) {
                        drawRect(color = Color.White.copy(alpha = 0.24f), size = size)
                        drawRect(
                            color = accent,
                            size = Size(size.width * progressFraction.coerceIn(0f, 1f), size.height)
                        )
                    }
                }
            }

            // Measured concave quadratic flares DstOut matching NotchedEpisodeThumbnail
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

        if (isDownloaded) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .onSizeChanged { topStartNotchSize = it }
                    .padding(end = notchGap, bottom = notchGap)
            ) {
                Box(
                    modifier = Modifier
                        .height(16.dp)
                        .clip(RoundedCornerShape(CornerSize(50)))
                        .background(Color(0xFF4ADE80))
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = PlayerIcons.Downloaded,
                        contentDescription = "Downloaded",
                        tint = Color(0xFF0A140E),
                        modifier = Modifier.size(10.dp)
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
                        .height(16.dp)
                        .clip(RoundedCornerShape(CornerSize(50)))
                        .background(Color(0xFFF5BE18))
                        .padding(horizontal = 5.dp),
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
                        text = score,
                        color = Color(0xFF161209),
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 9.sp,
                        maxLines = 1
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
                                .background(Color(0xFF262A34))
                                .padding(horizontal = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "EP $episodeNumber",
                                color = Color.White,
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.3.sp,
                                lineHeight = 9.sp
                            )
                        }
                    }
                    if (bothAudio) {
                        val leftInner = if (episodeNumber != null) CornerSize(3.dp) else CornerSize(50)
                        Box(
                            modifier = Modifier
                                .height(badgeH)
                                .width(20.dp)
                                .clip(
                                    RoundedCornerShape(
                                        topStart = leftInner,
                                        topEnd = CornerSize(3.dp),
                                        bottomEnd = CornerSize(3.dp),
                                        bottomStart = leftInner
                                    )
                                )
                                .background(Color(0xFFC8E3D4)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = PlayerIcons.ClosedCaption,
                                contentDescription = "Sub",
                                tint = Color(0xFF121417),
                                modifier = Modifier.size(11.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .height(badgeH)
                                .width(20.dp)
                                .clip(
                                    RoundedCornerShape(
                                        topStart = CornerSize(3.dp),
                                        topEnd = CornerSize(50),
                                        bottomEnd = CornerSize(50),
                                        bottomStart = CornerSize(3.dp)
                                    )
                                )
                                .background(Color(0xFFD3DCFF)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = PlayerIcons.Mic,
                                contentDescription = "Dub",
                                tint = Color(0xFF121417),
                                modifier = Modifier.size(11.dp)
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
                                    .width(20.dp)
                                    .clip(singleShape)
                                    .background(Color(0xFFC8E3D4)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = PlayerIcons.ClosedCaption,
                                    contentDescription = "Sub",
                                    tint = Color(0xFF121417),
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                        }
                        if (hasDub) {
                            Box(
                                modifier = Modifier
                                    .height(badgeH)
                                    .width(20.dp)
                                    .clip(singleShape)
                                    .background(Color(0xFFD3DCFF)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = PlayerIcons.Mic,
                                    contentDescription = "Dub",
                                    tint = Color(0xFF121417),
                                    modifier = Modifier.size(11.dp)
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
                                        .minimumInteractiveComponentSize()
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
                        modifier = Modifier.size(48.dp)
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
                modifier = Modifier.size(48.dp)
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
            modifier = Modifier.size(48.dp)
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
    onShiftDelay: (Long) -> Unit,
    onSetDelay: (Long) -> Unit,
    onOpenAdvanceSync: () -> Unit,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    surfaceTint: Color
) {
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
                label = "Advance",
                active = false,
                textPrimary = textPrimary,
                accent = accent,
                onClick = onOpenAdvanceSync,
                modifier = Modifier.weight(1.15f)
            )
        }
    }
}

@Composable
internal fun ImportSubtitleRow(
    textPrimary: Color,
    textSecondary: Color,
    surfaceTint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(surfaceTint)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("player_import_subtitle_button"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = PlayerIcons.ImportFile,
            contentDescription = "Import subtitle file",
            tint = textPrimary,
            modifier = Modifier.size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Import Subtitle File",
                color = textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            Text(
                text = ".srt, .vtt, .ass from storage",
                color = textSecondary,
                fontSize = 10.5.sp,
                maxLines = 1
            )
        }
        Icon(
            imageVector = PlayerIcons.ChevronRight,
            contentDescription = null,
            tint = textSecondary,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
internal fun AdvanceSyncSubPage(
    cues: List<PlayerSubtitleCue>,
    currentPositionMs: Long,
    delayMs: Long,
    textPrimary: Color,
    textSecondary: Color,
    accent: Color,
    surfaceTint: Color,
    maxHeight: androidx.compose.ui.unit.Dp,
    onSelectCue: (PlayerSubtitleCue) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filteredCues = remember(cues, query) {
        val q = query.trim()
        if (q.isEmpty()) cues else cues.filter { it.text.contains(q, ignoreCase = true) }
    }

    val delayBadge = remember(delayMs) {
        when {
            delayMs == 0L -> "Current offset: 0 ms"
            delayMs > 0L -> String.format(Locale.US, "Current offset: +%.1fs", delayMs / 1000f)
            else -> String.format(Locale.US, "Current offset: %.1fs", delayMs / 1000f)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(surfaceTint)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = PlayerIcons.Search,
                contentDescription = "Search cues",
                tint = textSecondary,
                modifier = Modifier.size(16.dp)
            )
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search spoken line...",
                        color = textSecondary.copy(alpha = 0.7f),
                        fontSize = 12.5.sp,
                        maxLines = 1
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = textPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    cursorBrush = SolidColor(accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("player_advance_sync_search_input")
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    imageVector = PlayerIcons.Close,
                    contentDescription = "Clear search",
                    tint = textSecondary,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(16.dp)
                        .clickable { query = "" }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Tap the line just spoken (${formatDurationMs(currentPositionMs)})",
                color = textSecondary,
                fontSize = 10.5.sp,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = delayBadge,
                color = if (delayMs == 0L) textSecondary else accent,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }

        if (filteredCues.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 22.dp, horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (cues.isEmpty()) {
                        "No subtitle cues loaded yet. Select or import an .srt / .vtt / .ass file."
                    } else {
                        "No matching subtitle lines found."
                    },
                    color = textSecondary,
                    fontSize = 11.5.sp
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                contentPadding = PaddingValues(bottom = 8.dp)
            ) {
                items(filteredCues, key = { "${it.startMs}_${it.endMs}_${it.text.hashCode()}" }) { cue ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(9.dp))
                            .background(surfaceTint)
                            .clickable { onSelectCue(cue) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = formatDurationMs(cue.startMs),
                            color = accent,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 1.dp)
                        )
                        Text(
                            text = cue.text.replace('\n', ' '),
                            color = textPrimary,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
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
            .minimumInteractiveComponentSize()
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
