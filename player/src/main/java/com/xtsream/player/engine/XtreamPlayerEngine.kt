package com.xtsream.player.engine

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.extractor.DefaultExtractorsFactory
import com.xtsream.player.model.PlaybackSource
import com.xtsream.player.model.PlayerResizeMode
import com.xtsream.player.model.PlayerSubtitleSource
import com.xtsream.player.model.PlayerTrackOption
import com.xtsream.player.model.PlayerUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

@OptIn(UnstableApi::class)
class XtreamPlayerEngine(
    context: Context,
    okHttpClient: OkHttpClient
) {
    companion object {
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }

    private val appContext = context.applicationContext
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tickerJob: Job? = null

    private val dynamicHeadersRef = AtomicReference<Map<String, String>>(emptyMap())
    private val okHttpDataSourceFactory = OkHttpDataSource.Factory(okHttpClient).apply {
        setUserAgent(DEFAULT_USER_AGENT)
    }

    private val dynamicHttpFactory = DataSource.Factory {
        val ds = okHttpDataSourceFactory.createDataSource()
        ds.clearAllRequestProperties()
        val headers = dynamicHeadersRef.get()
        var hasUserAgent = false
        headers.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) {
                if (k.equals("user-agent", ignoreCase = true)) {
                    hasUserAgent = true
                }
                ds.setRequestProperty(k, v)
            }
        }
        if (!hasUserAgent) {
            ds.setRequestProperty("User-Agent", DEFAULT_USER_AGENT)
        }
        ds
    }

    private val mediaDataSourceFactory = DefaultDataSource.Factory(appContext, dynamicHttpFactory)

    private val trackSelector = DefaultTrackSelector(appContext).apply {
        setParameters(
            buildUponParameters()
                .setAllowVideoMixedMimeTypeAdaptiveness(true)
                .setAllowAudioMixedMimeTypeAdaptiveness(true)
                .setSelectUndeterminedTextLanguage(true)
        )
    }

    val exoPlayer: ExoPlayer

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var currentTracksSnapshot: Tracks = Tracks.EMPTY
    private var loadedSourceId: String? = null
    private var attachedSubUrls: Set<String> = emptySet()

    init {
        val renderersFactory = DefaultRenderersFactory(appContext).apply {
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
        }
        val extractorsFactory = DefaultExtractorsFactory().apply {
            setConstantBitrateSeekingEnabled(true)
        }
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                15_000,
                55_000,
                1_500,
                3_000
            )
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        exoPlayer = ExoPlayer.Builder(appContext, renderersFactory)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(mediaDataSourceFactory, extractorsFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        exoPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                syncPlaybackSnapshot(playbackState)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _uiState.update {
                    it.copy(
                        isPlaying = isPlaying,
                        isBuffering = exoPlayer.playbackState == Player.STATE_BUFFERING && it.errorMessage == null
                    )
                }
                syncPlaybackSnapshot(exoPlayer.playbackState)
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracksSnapshot = tracks
                parseAvailableTracks(tracks)
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                _uiState.update {
                    it.copy(
                        videoWidth = videoSize.width,
                        videoHeight = videoSize.height
                    )
                }
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                _uiState.update { it.copy(playbackSpeed = playbackParameters.speed) }
            }

            override fun onPlayerError(error: PlaybackException) {
                val msg = buildFriendlyPlaybackError(error)
                _uiState.update {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = msg
                    )
                }
            }
        })

        startPositionTicker()
    }

    /**
     * Pre-buffers the stream immediately (`playWhenReady = false`) so the user sees a clean
     * "Tap to start playing" overlay without forced autoplay, or can inspect/switch servers first.
     */
    fun loadAndPrebuffer(source: PlaybackSource) {
        val cleanUrl = source.streamUrl.trim()
        val isSameSource = loadedSourceId == source.id

        // If the exact same server ID receives newly discovered external subtitles, attach cleanly
        if (isSameSource) {
            updateExternalSubtitles(source.externalSubtitles)
            return
        }

        loadedSourceId = source.id

        val unsupportedMessage = validatePlayableUrl(cleanUrl, source.typeBadge)
        if (unsupportedMessage != null) {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            attachedSubUrls = emptySet()
            _uiState.update {
                it.copy(
                    activeSource = source,
                    isPrepared = false,
                    isPlaying = false,
                    isBuffering = false,
                    hasUserStarted = false,
                    currentPositionMs = 0L,
                    durationMs = 0L,
                    bufferedPositionMs = 0L,
                    videoTracks = emptyList(),
                    selectedVideoTrackId = null,
                    audioTracks = emptyList(),
                    selectedAudioTrackId = null,
                    subtitleTracks = emptyList(),
                    selectedSubtitleTrackId = null,
                    errorMessage = unsupportedMessage
                )
            }
            return
        }

        dynamicHeadersRef.set(source.headers)
        val mergedSubs = source.externalSubtitles.distinctBy { it.url.trim() }
        attachedSubUrls = mergedSubs.map { it.url.trim() }.toSet()

        val mediaItem = buildMediaItem(source.copy(externalSubtitles = mergedSubs))

        exoPlayer.playWhenReady = false
        exoPlayer.setPlaybackSpeed(_uiState.value.playbackSpeed)
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.prepare()

        _uiState.update {
            it.copy(
                activeSource = source.copy(externalSubtitles = mergedSubs),
                isPrepared = false,
                isPlaying = false,
                isBuffering = true,
                hasUserStarted = false,
                currentPositionMs = 0L,
                durationMs = 0L,
                bufferedPositionMs = 0L,
                videoTracks = emptyList(),
                selectedVideoTrackId = null,
                audioTracks = emptyList(),
                selectedAudioTrackId = null,
                subtitleTracks = emptyList(),
                selectedSubtitleTrackId = null,
                errorMessage = null
            )
        }
    }

    /**
     * Merges asynchronously discovered external subtitles (e.g. Stremio subtitle addons) without
     * losing playback position or resetting the current source.
     */
    fun updateExternalSubtitles(subtitles: List<PlayerSubtitleSource>) {
        val source = _uiState.value.activeSource ?: return
        if (subtitles.isEmpty()) return

        val combined = (source.externalSubtitles + subtitles)
            .filter { it.url.isNotBlank() }
            .distinctBy { it.url.trim() }
        val newUrls = combined.map { it.url.trim() }.toSet()
        if (newUrls == attachedSubUrls) return

        attachedSubUrls = newUrls
        val updatedSource = source.copy(externalSubtitles = combined)
        val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val shouldPlay = exoPlayer.playWhenReady

        val mediaItem = buildMediaItem(updatedSource)
        exoPlayer.setMediaItem(mediaItem, resumePos)
        exoPlayer.playWhenReady = shouldPlay
        exoPlayer.prepare()

        _uiState.update { it.copy(activeSource = updatedSource) }
    }

    fun startPlayback() {
        val current = _uiState.value
        if (current.errorMessage != null) {
            retry()
            return
        }
        _uiState.update { it.copy(hasUserStarted = true) }
        if (exoPlayer.playbackState == Player.STATE_IDLE && current.activeSource != null) {
            exoPlayer.prepare()
        }
        exoPlayer.playWhenReady = true
        exoPlayer.play()
    }

    fun togglePlayPause() {
        if (!_uiState.value.hasUserStarted) {
            startPlayback()
            return
        }
        if (exoPlayer.playbackState == Player.STATE_ENDED) {
            exoPlayer.seekTo(0L)
            exoPlayer.playWhenReady = true
            exoPlayer.play()
            return
        }
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            exoPlayer.playWhenReady = true
            exoPlayer.play()
        }
    }

    fun pause() {
        exoPlayer.pause()
    }

    fun retry() {
        val src = _uiState.value.activeSource ?: return
        loadedSourceId = null
        loadAndPrebuffer(src)
        _uiState.update { it.copy(hasUserStarted = true) }
        exoPlayer.playWhenReady = true
        exoPlayer.play()
    }

    fun seekTo(positionMs: Long) {
        val duration = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = positionMs.coerceIn(0L, duration)
        exoPlayer.seekTo(target)
        _uiState.update { it.copy(currentPositionMs = target) }
    }

    fun seekBy(deltaMs: Long) {
        val duration = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, duration)
        exoPlayer.seekTo(target)
        _uiState.update { it.copy(currentPositionMs = target) }
    }

    fun setPlaybackSpeed(speed: Float) {
        val safeSpeed = speed.coerceIn(0.25f, 3.0f)
        exoPlayer.setPlaybackSpeed(safeSpeed)
        _uiState.update { it.copy(playbackSpeed = safeSpeed) }
    }

    fun setResizeMode(mode: PlayerResizeMode) {
        _uiState.update { it.copy(resizeMode = mode) }
    }

    fun cycleResizeMode(): PlayerResizeMode {
        val next = _uiState.value.resizeMode.next()
        _uiState.update { it.copy(resizeMode = next) }
        return next
    }

    fun selectVideoTrack(trackId: String?) {
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (trackId == null) {
            builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        } else {
            val option = _uiState.value.videoTracks.firstOrNull { it.id == trackId } ?: return
            val group = currentTracksSnapshot.groups.getOrNull(option.groupIndex) ?: return
            builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex)))
        }
        exoPlayer.trackSelectionParameters = builder.build()
        _uiState.update { st ->
            st.copy(
                selectedVideoTrackId = trackId,
                videoTracks = st.videoTracks.map { it.copy(isSelected = it.id == trackId) }
            )
        }
    }

    fun selectAudioTrack(trackId: String) {
        val option = _uiState.value.audioTracks.firstOrNull { it.id == trackId } ?: return
        val group = currentTracksSnapshot.groups.getOrNull(option.groupIndex) ?: return
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex)))
            .build()
        _uiState.update { st ->
            st.copy(
                selectedAudioTrackId = trackId,
                audioTracks = st.audioTracks.map { it.copy(isSelected = it.id == trackId) }
            )
        }
    }

    fun selectSubtitleTrack(trackId: String?) {
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (trackId == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
            exoPlayer.trackSelectionParameters = builder.build()
            _uiState.update { st ->
                st.copy(
                    subtitlesEnabled = false,
                    selectedSubtitleTrackId = null,
                    subtitleTracks = st.subtitleTracks.map { it.copy(isSelected = false) }
                )
            }
            return
        }

        val option = _uiState.value.subtitleTracks.firstOrNull { it.id == trackId } ?: return
        val group = currentTracksSnapshot.groups.getOrNull(option.groupIndex) ?: return
        builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
        builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex)))
        exoPlayer.trackSelectionParameters = builder.build()
        _uiState.update { st ->
            st.copy(
                subtitlesEnabled = true,
                selectedSubtitleTrackId = trackId,
                subtitleTracks = st.subtitleTracks.map { it.copy(isSelected = it.id == trackId) }
            )
        }
    }

    fun toggleSubtitles() {
        val st = _uiState.value
        if (st.subtitlesEnabled) {
            selectSubtitleTrack(null)
        } else {
            val targetId = st.selectedSubtitleTrackId
                ?: st.subtitleTracks.firstOrNull { it.isSupported }?.id
            if (targetId != null) {
                selectSubtitleTrack(targetId)
            } else {
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .build()
                _uiState.update { it.copy(subtitlesEnabled = true) }
            }
        }
    }

    fun clear() {
        loadedSourceId = null
        attachedSubUrls = emptySet()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _uiState.value = PlayerUiState()
    }

    fun release() {
        tickerJob?.cancel()
        engineScope.cancel()
        exoPlayer.release()
    }

    private fun startPositionTicker() {
        tickerJob?.cancel()
        tickerJob = engineScope.launch {
            while (isActive) {
                val dur = exoPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val buf = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                _uiState.update {
                    if (it.currentPositionMs != pos || it.durationMs != dur || it.bufferedPositionMs != buf) {
                        it.copy(
                            currentPositionMs = pos,
                            durationMs = dur,
                            bufferedPositionMs = buf
                        )
                    } else it
                }
                delay(250L)
            }
        }
    }

    private fun syncPlaybackSnapshot(playbackState: Int) {
        val dur = exoPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: _uiState.value.durationMs
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val buf = exoPlayer.bufferedPosition.coerceAtLeast(0L)
        val ready = playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED
        val buffering = playbackState == Player.STATE_BUFFERING
        _uiState.update {
            it.copy(
                isPrepared = ready || it.isPrepared,
                isPlaying = exoPlayer.isPlaying,
                isBuffering = buffering && it.errorMessage == null,
                durationMs = dur,
                currentPositionMs = pos,
                bufferedPositionMs = buf
            )
        }
    }

    private fun parseAvailableTracks(tracks: Tracks) {
        val videoList = mutableListOf<PlayerTrackOption>()
        val audioList = mutableListOf<PlayerTrackOption>()
        val subList = mutableListOf<PlayerTrackOption>()

        val hasVideoOverride = exoPlayer.trackSelectionParameters.overrides.keys.any { it.type == C.TRACK_TYPE_VIDEO }
        val textDisabled = exoPlayer.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)

        tracks.groups.forEachIndexed { groupIdx, group ->
            when (group.type) {
                C.TRACK_TYPE_VIDEO -> {
                    for (tIdx in 0 until group.length) {
                        if (!group.isTrackSupported(tIdx)) continue
                        val fmt = group.getTrackFormat(tIdx)
                        if (fmt.height <= 0 && fmt.width <= 0) continue
                        val qualityStr = when {
                            fmt.height >= 2160 -> "4K (${fmt.height}p)"
                            fmt.height > 0 -> "${fmt.height}p"
                            else -> "${fmt.width}w"
                        }
                        val bitrateStr = fmt.bitrate.takeIf { it > 0 }?.let { bps ->
                            String.format(Locale.US, "%.1f Mbps", bps / 1_000_000f)
                        }
                        val id = "v_${groupIdx}_${tIdx}_${fmt.id.orEmpty()}"
                        val isSelected = hasVideoOverride && group.isTrackSelected(tIdx)
                        videoList.add(
                            PlayerTrackOption(
                                groupIndex = groupIdx,
                                trackIndex = tIdx,
                                id = id,
                                label = qualityStr,
                                detail = bitrateStr,
                                sortRank = fmt.height * 10_000 + (fmt.bitrate / 1000).coerceAtLeast(0),
                                isSelected = isSelected,
                                isSupported = true
                            )
                        )
                    }
                }

                C.TRACK_TYPE_AUDIO -> {
                    for (tIdx in 0 until group.length) {
                        val fmt = group.getTrackFormat(tIdx)
                        val langName = formatTrackLanguage(fmt.language)
                        val rawLabel = fmt.label?.takeIf { it.isNotBlank() }
                        val title = when {
                            rawLabel != null && langName != null && !rawLabel.equals(langName, ignoreCase = true) ->
                                "$langName • $rawLabel"
                            rawLabel != null -> rawLabel
                            langName != null -> langName
                            else -> "Track ${audioList.size + 1}"
                        }
                        val channels = fmt.channelCount.takeIf { it > 0 }?.let { ch ->
                            when (ch) {
                                1 -> "Mono"
                                2 -> "Stereo"
                                6 -> "5.1"
                                8 -> "7.1"
                                else -> "${ch}ch"
                            }
                        }
                        val id = "a_${groupIdx}_${tIdx}_${fmt.id.orEmpty()}"
                        audioList.add(
                            PlayerTrackOption(
                                groupIndex = groupIdx,
                                trackIndex = tIdx,
                                id = id,
                                label = title,
                                language = fmt.language,
                                detail = channels,
                                sortRank = tIdx,
                                isSelected = group.isTrackSelected(tIdx),
                                isSupported = group.isTrackSupported(tIdx)
                            )
                        )
                    }
                }

                C.TRACK_TYPE_TEXT -> {
                    for (tIdx in 0 until group.length) {
                        val fmt = group.getTrackFormat(tIdx)
                        val langName = formatTrackLanguage(fmt.language)
                        val rawLabel = fmt.label?.takeIf { it.isNotBlank() }
                        val title = when {
                            rawLabel != null && !rawLabel.equals("und", ignoreCase = true) -> rawLabel
                            langName != null -> langName
                            else -> "Subtitle ${subList.size + 1}"
                        }
                        val id = "s_${groupIdx}_${tIdx}_${fmt.id.orEmpty()}"
                        val isSelected = !textDisabled && group.isTrackSelected(tIdx)
                        subList.add(
                            PlayerTrackOption(
                                groupIndex = groupIdx,
                                trackIndex = tIdx,
                                id = id,
                                label = title,
                                language = fmt.language,
                                detail = fmt.sampleMimeType?.substringAfter('/')?.uppercase(),
                                sortRank = tIdx,
                                isSelected = isSelected,
                                isSupported = group.isTrackSupported(tIdx)
                            )
                        )
                    }
                }
            }
        }

        val distinctVideo = videoList
            .sortedByDescending { it.sortRank }
            .distinctBy { "${it.label}_${it.detail}" }

        val selectedVideoId = if (hasVideoOverride) distinctVideo.firstOrNull { it.isSelected }?.id else null
        val selectedAudioId = audioList.firstOrNull { it.isSelected }?.id
        val selectedSubId = if (!textDisabled) subList.firstOrNull { it.isSelected }?.id else null

        _uiState.update {
            it.copy(
                videoTracks = distinctVideo,
                selectedVideoTrackId = selectedVideoId,
                audioTracks = audioList,
                selectedAudioTrackId = selectedAudioId,
                subtitleTracks = subList,
                selectedSubtitleTrackId = selectedSubId,
                subtitlesEnabled = !textDisabled
            )
        }
    }

    private fun buildMediaItem(source: PlaybackSource): MediaItem {
        val builder = MediaItem.Builder()
            .setMediaId(source.id)
            .setUri(source.streamUrl.trim())

        normalizeMediaMimeType(source.mimeType, source.streamUrl)?.let { mime ->
            builder.setMimeType(mime)
        }

        val subConfigs = source.externalSubtitles.mapNotNull { sub ->
            val subUrl = sub.url.trim()
            if (subUrl.isBlank()) return@mapNotNull null
            val subMime = normalizeSubtitleMimeType(sub.mimeType, subUrl)
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(subUrl))
                .setId(sub.id)
                .setMimeType(subMime)
                .setLanguage(sub.language.takeIf { it.isNotBlank() })
                .setLabel(sub.label.takeIf { it.isNotBlank() } ?: sub.language)
                .setSelectionFlags(0)
                .build()
        }

        if (subConfigs.isNotEmpty()) {
            builder.setSubtitleConfigurations(subConfigs)
        }

        return builder.build()
    }

    private fun normalizeMediaMimeType(explicit: String?, url: String): String? {
        val lower = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            explicit.equals("application/x-mpegURL", ignoreCase = true) ||
                url.contains(".m3u8", ignoreCase = true) -> MimeTypes.APPLICATION_M3U8
            explicit.equals("application/dash+xml", ignoreCase = true) ||
                url.contains(".mpd", ignoreCase = true) -> MimeTypes.APPLICATION_MPD
            explicit.equals("video/x-matroska", ignoreCase = true) ||
                lower.endsWith(".mkv") -> MimeTypes.VIDEO_MATROSKA
            explicit.equals("video/webm", ignoreCase = true) ||
                lower.endsWith(".webm") -> MimeTypes.VIDEO_WEBM
            explicit.equals("video/mp4", ignoreCase = true) ||
                lower.endsWith(".mp4") || lower.endsWith(".m4v") -> MimeTypes.VIDEO_MP4
            else -> explicit
        }
    }

    private fun normalizeSubtitleMimeType(explicit: String?, url: String): String {
        val lower = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            explicit == MimeTypes.TEXT_VTT || lower.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            explicit == MimeTypes.TEXT_SSA || lower.endsWith(".ass") || lower.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            explicit == MimeTypes.APPLICATION_TTML || lower.endsWith(".ttml") || lower.endsWith(".dfxp") ->
                MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }

    private fun validatePlayableUrl(url: String, typeBadge: String): String? {
        if (url.isBlank()) return "Empty stream URL."
        if (url.startsWith("magnet:", ignoreCase = true) || typeBadge.equals("TORRENT", ignoreCase = true)) {
            return "Torrent / magnet links cannot play directly without a debrid server. Pick another server below."
        }
        if (typeBadge.equals("WEB", ignoreCase = true)) {
            return "This entry is an external webpage link. Pick a direct HLS, MP4, MKV, or DASH server below."
        }
        val scheme = runCatching { Uri.parse(url).scheme?.lowercase() }.getOrNull()
        if (scheme != "http" && scheme != "https" && scheme != "content" && scheme != "file") {
            return "Unsupported stream scheme ($scheme). Pick another server below."
        }
        return null
    }

    private fun buildFriendlyPlaybackError(error: PlaybackException): String {
        val causeMsg = error.cause?.localizedMessage?.takeIf { it.isNotBlank() }
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "Network timeout while loading stream. Tap Retry or pick another server."
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                "Server rejected playback (${causeMsg ?: "HTTP error"}). Try another server."
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ->
                "Stream format not supported on this server. Try another server."
            else -> causeMsg ?: error.localizedMessage ?: "Playback failed. Try another server or tap Retry."
        }
    }

    private fun formatTrackLanguage(raw: String?): String? {
        val code = raw?.trim()?.takeIf { it.isNotBlank() && !it.equals("und", ignoreCase = true) } ?: return null
        val display = Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH)
        return display.takeIf { it.isNotBlank() && !it.equals(code, ignoreCase = true) }
            ?: code.uppercase(Locale.ENGLISH)
    }
}
