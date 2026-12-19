package wot.kairo.player.engine

import android.content.Context
import android.media.AudioAttributes as AndroidAudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.audiofx.LoudnessEnhancer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Log
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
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
import androidx.media3.common.Metadata
import androidx.media3.extractor.metadata.id3.ChapterFrame
import wot.kairo.player.model.PlaybackSource
import wot.kairo.player.model.PlayerBackendMode
import wot.kairo.player.model.PlayerChapterEntry
import wot.kairo.player.model.PlayerResizeMode
import wot.kairo.player.model.PlayerSkipSegment
import wot.kairo.player.model.PlayerSubtitleCue
import wot.kairo.player.model.PlayerSubtitleSource
import wot.kairo.player.model.PlayerTrackOption
import wot.kairo.player.model.PlayerUiState
import `is`.xyz.mpv.MPVLib
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

@OptIn(UnstableApi::class)
class XtreamPlayerEngine(
    context: Context,
    private val okHttpClient: OkHttpClient
) {
    companion object {
        private const val TAG = "XtreamPlayerEngine"
        private const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        @Volatile
        private var mpvInitialized = false
        private val mpvInitLock = Any()
    }

    private val appContext = context.applicationContext
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mpvExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "XtreamMpvThread") }
    private val mpvDispatcher = mpvExecutor.asCoroutineDispatcher()
    private val mpvSurfaceLock = Any()
    private val mpvGeneration = AtomicLong(0L)

    private var tickerJob: Job? = null
    private var cueParseJob: Job? = null
    private var bufferingDebounceJob: Job? = null
    private var torrentJob: Job? = null

    var onProgressUpdate: ((sourceId: String, positionMs: Long, durationMs: Long) -> Unit)? = null

    private val torrentManager = TorrentStreamManager(appContext) { msg ->
        engineScope.launch {
            if (_uiState.value.activeSource != null) {
                _uiState.update { st ->
                    if (!st.isPlaying || st.isBuffering || !st.isPrepared) {
                        st.copy(bufferingMessage = msg)
                    } else {
                        st
                    }
                }
            }
        }
    }

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private var resumeOnFocusGain = false
    private var isDucked = false

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                if (isDucked) {
                    isDucked = false
                    exoPlayer.volume = 1f
                    if (_uiState.value.backendMode == PlayerBackendMode.FFMPEG_MPV && mpvInitialized) {
                        engineScope.launch(mpvDispatcher) { applyLoudnessBoost() }
                    }
                }
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    playIfPrepared()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                resumeOnFocusGain = false
                pause(fromFocusLoss = true)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasAudioFocus = false
                if (_uiState.value.isPlaying) {
                    resumeOnFocusGain = true
                    pause(fromFocusLoss = true)
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                isDucked = true
                exoPlayer.volume = 0.28f
                if (_uiState.value.backendMode == PlayerBackendMode.FFMPEG_MPV && mpvInitialized) {
                    engineScope.launch(mpvDispatcher) {
                        runCatching { MPVLib.setPropertyInt("volume", 35) }
                    }
                }
            }
        }
    }

    private val mediaSession: MediaSession = MediaSession(appContext, "KairoPlayerSession").apply {
        setCallback(object : MediaSession.Callback() {
            override fun onPlay() {
                startPlayback()
            }

            override fun onPause() {
                pause()
            }

            override fun onSeekTo(pos: Long) {
                seekTo(pos)
            }

            override fun onFastForward() {
                seekBy(10_000L)
            }

            override fun onRewind() {
                seekBy(-10_000L)
            }
        })
        isActive = false
    }

    private val dynamicHeadersRef = AtomicReference<Map<String, String>>(emptyMap())
    private val okHttpDataSourceFactory = OkHttpDataSource.Factory(okHttpClient).apply {
        setUserAgent(DEFAULT_USER_AGENT)
    }

    private val dynamicHttpFactory = DataSource.Factory {
        val ds = okHttpDataSourceFactory.createDataSource()
        ds.clearAllRequestProperties()
        val headers = dynamicHeadersRef.get()
        var hasUserAgent = false
        var hasAcceptEncoding = false
        headers.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) {
                if (k.equals("user-agent", ignoreCase = true)) hasUserAgent = true
                if (k.equals("accept-encoding", ignoreCase = true)) hasAcceptEncoding = true
                ds.setRequestProperty(k, v)
            }
        }
        if (!hasUserAgent) {
            ds.setRequestProperty("User-Agent", DEFAULT_USER_AGENT)
        }
        if (!hasAcceptEncoding) {
            // Preserve accurate HTTP byte-range offsets for MKV/MP4 binary seeks
            ds.setRequestProperty("Accept-Encoding", "identity")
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
    private var userDisabledSubtitlesForSource: Boolean = false
    private var autoSelectedVideoSourceId: String? = null
    private var autoSelectedAudioSourceId: String? = null
    private var autoSelectedSubSourceId: String? = null
    private var parsedCueUrl: String? = null
    private var pendingInitialResumeMs: Long = 0L
    private var resolvedTorrentHttpUrl: String? = null
    private var resolvedTorrentMimeType: String? = null

    // Preferred track settings synced from AppPrefsStore
    private var prefQualityHeight: Int? = null
    private var prefAudioLang: String? = null
    private var prefSecondaryAudioLang: String? = null
    private var prefSubLang: String? = null

    // Online MKV seek failure recovery state
    private var pendingMedia3MkvSeekTargetMs: Long = -1L
    private var pendingMedia3MkvSeekStartedAtMs: Long = 0L

    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var loudnessSessionId: Int = C.AUDIO_SESSION_ID_UNSET

    // FFmpeg / libmpv fallback state
    @Volatile
    private var activeSurface: Surface? = null
    @Volatile
    private var activeSurfaceWidth: Int = 0
    @Volatile
    private var activeSurfaceHeight: Int = 0
    @Volatile
    private var ffmpegStoppingIntentional: Boolean = false
    @Volatile
    private var ffmpegSeekGuardUntilMs: Long = 0L

    private var ffmpegPendingResumeMs: Long = 0L
    private var ffmpegPendingPlay: Boolean = false
    private var ffmpegAddedSubUrls = mutableSetOf<String>()
    private var ffmpegAttemptedForSource = false

    private val mpvObserver = object : MPVLib.EventObserver {
        override fun eventProperty(property: String) {
            if (_uiState.value.backendMode != PlayerBackendMode.FFMPEG_MPV) return
            when (property) {
                "track-list" -> engineScope.launch { refreshFfmpegTracks() }
                "chapter-list" -> engineScope.launch { refreshFfmpegChapters() }
            }
        }

        override fun eventProperty(property: String, value: Boolean) {
            if (_uiState.value.backendMode != PlayerBackendMode.FFMPEG_MPV) return
            engineScope.launch {
                when (property) {
                    "pause" -> {
                        val playing = !value
                        _uiState.update { it.copy(isPlaying = playing) }
                        if (!playing) updateDebouncedBuffering(false, immediate = true)
                        syncMediaSessionState()
                    }
                    "paused-for-cache" -> {
                        if (value && (_uiState.value.isPlaying || ffmpegPendingPlay || !_uiState.value.isPrepared)) {
                            updateDebouncedBuffering(true, immediate = false)
                        } else if (!value) {
                            updateDebouncedBuffering(false, immediate = true)
                        }
                    }
                    "eof-reached" -> if (value && !ffmpegStoppingIntentional) {
                        updateDebouncedBuffering(false, immediate = true)
                        _uiState.update { it.copy(isPlaying = false, isBuffering = false, hasEnded = true) }
                        syncMediaSessionState()
                    }
                }
            }
        }

        override fun eventProperty(property: String, value: Double) {
            if (_uiState.value.backendMode != PlayerBackendMode.FFMPEG_MPV) return
            engineScope.launch {
                val ms = (value * 1000.0).toLong().coerceAtLeast(0L)
                when (property) {
                    "time-pos" -> {
                        val now = System.currentTimeMillis()
                        val guardingSeek = ffmpegPendingResumeMs > 0L || now < ffmpegSeekGuardUntilMs
                        if (guardingSeek && ms < 1500L && _uiState.value.currentPositionMs > 1500L) {
                            return@launch
                        }
                        _uiState.update { st ->
                            st.copy(
                                currentPositionMs = ms,
                                hasEnded = st.durationMs > 0L && ms >= st.durationMs - 400L && !st.isPlaying
                            )
                        }
                    }
                    "duration" -> _uiState.update { it.copy(durationMs = ms) }
                }
            }
        }

        override fun eventProperty(property: String, value: Long) {
            if (_uiState.value.backendMode != PlayerBackendMode.FFMPEG_MPV) return
            engineScope.launch {
                when (property) {
                    "aid" -> _uiState.update { st ->
                        val targetId = "ff_a_$value"
                        st.copy(
                            selectedAudioTrackId = targetId,
                            audioTracks = st.audioTracks.map { it.copy(isSelected = it.id == targetId) }
                        )
                    }
                    "sid" -> _uiState.update { st ->
                        val targetId = if (value <= 0L) null else "ff_s_$value"
                        st.copy(
                            subtitlesEnabled = targetId != null,
                            selectedSubtitleTrackId = targetId,
                            subtitleTracks = st.subtitleTracks.map { it.copy(isSelected = it.id == targetId) },
                            activeFfmpegSubText = if (targetId == null) "" else st.activeFfmpegSubText
                        )
                    }
                }
            }
        }

        override fun eventProperty(property: String, value: String) {
            if (_uiState.value.backendMode != PlayerBackendMode.FFMPEG_MPV) return
            if (property == "sub-text") {
                engineScope.launch {
                    val st = _uiState.value
                    val text = if (!st.subtitlesEnabled || st.selectedSubtitleTrackId == null) "" else value
                    _uiState.update { cur ->
                        val updatedCues = if (text.isNotBlank() && parsedCueUrl == null) {
                            val now = cur.currentPositionMs
                            if (cur.subtitleCues.lastOrNull()?.text == text) cur.subtitleCues
                            else (cur.subtitleCues + PlayerSubtitleCue(now, now + 3500L, text)).takeLast(200)
                        } else cur.subtitleCues
                        cur.copy(activeFfmpegSubText = text, subtitleCues = updatedCues)
                    }
                }
            }
        }

        override fun event(eventId: Int) {
            if (_uiState.value.backendMode != PlayerBackendMode.FFMPEG_MPV) return
            engineScope.launch {
                when (eventId) {
                    MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> {
                        ffmpegStoppingIntentional = false
                        val gen = mpvGeneration.get()
                        engineScope.launch(mpvDispatcher) {
                            if (mpvGeneration.get() != gen || !mpvInitialized) return@launch
                            if (ffmpegPendingResumeMs > 600L) {
                                ffmpegSeekGuardUntilMs = System.currentTimeMillis() + 1200L
                                runCatching {
                                    MPVLib.command(
                                        arrayOf(
                                            "seek",
                                            String.format(Locale.US, "%.3f", ffmpegPendingResumeMs / 1000.0),
                                            "absolute"
                                        )
                                    )
                                }
                                ffmpegPendingResumeMs = 0L
                            }
                            attachFfmpegExternalSubtitlesLocked(_uiState.value.activeSource?.externalSubtitles.orEmpty())
                            applyFfmpegResizeModeLocked(_uiState.value.resizeMode)
                            runCatching {
                                MPVLib.setPropertyDouble("speed", _uiState.value.playbackSpeed.toDouble())
                                MPVLib.setPropertyDouble("sub-delay", _uiState.value.subtitleDelayMs / 1000.0)
                                MPVLib.setPropertyBoolean("pause", !ffmpegPendingPlay)
                            }
                            synchronized(mpvSurfaceLock) {
                                val surf = activeSurface
                                if (surf != null && surf.isValid) {
                                    runCatching {
                                        MPVLib.attachSurface(surf)
                                        if (activeSurfaceWidth > 0 && activeSurfaceHeight > 0) {
                                            MPVLib.setPropertyString(
                                                "android-surface-size",
                                                "${activeSurfaceWidth}x${activeSurfaceHeight}"
                                            )
                                        }
                                        MPVLib.setPropertyString("force-window", "yes")
                                        MPVLib.setPropertyString("vo", "gpu")
                                        MPVLib.setPropertyString("vid", "auto")
                                    }
                                }
                            }
                        }
                        applyLoudnessBoost()
                        updateDebouncedBuffering(false, immediate = true)
                        _uiState.update {
                            it.copy(
                                isPrepared = true,
                                isBuffering = false,
                                bufferingMessage = null,
                                isPlaying = ffmpegPendingPlay,
                                hasUserStarted = it.hasUserStarted || ffmpegPendingPlay,
                                errorMessage = null
                            )
                        }
                        syncMediaSessionState()
                        refreshFfmpegTracks()
                        refreshFfmpegChapters()
                    }

                    MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                        val dw = runCatching {
                            MPVLib.getPropertyInt("video-out-params/dw") ?: MPVLib.getPropertyInt("width") ?: 0
                        }.getOrDefault(0)
                        val dh = runCatching {
                            MPVLib.getPropertyInt("video-out-params/dh") ?: MPVLib.getPropertyInt("height") ?: 0
                        }.getOrDefault(0)
                        updateDebouncedBuffering(false, immediate = true)
                        _uiState.update {
                            it.copy(
                                isPrepared = true,
                                isBuffering = false,
                                bufferingMessage = null,
                                hasEnded = false,
                                videoWidth = if (dw > 0) dw else it.videoWidth,
                                videoHeight = if (dh > 0) dh else it.videoHeight
                            )
                        }
                        syncMediaSessionState()
                    }

                    MPVLib.MpvEvent.MPV_EVENT_END_FILE -> {
                        if (!ffmpegStoppingIntentional) {
                            updateDebouncedBuffering(false, immediate = true)
                            val eof = runCatching { MPVLib.getPropertyBoolean("eof-reached") == true }
                                .getOrDefault(false)
                            if (eof) {
                                _uiState.update {
                                    it.copy(isPlaying = false, isBuffering = false, bufferingMessage = null, hasEnded = true)
                                }
                            } else {
                                _uiState.update {
                                    it.copy(
                                        isPlaying = false,
                                        isBuffering = false,
                                        bufferingMessage = null,
                                        errorMessage = "Unable to decode video stream. Try another server or Retry."
                                    )
                                }
                            }
                            syncMediaSessionState()
                        }
                    }
                }
            }
        }
    }

    init {
        val renderersFactory = DefaultRenderersFactory(appContext).apply {
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
        }
        val extractorsFactory = DefaultExtractorsFactory().apply {
            setConstantBitrateSeekingEnabled(true)
            setConstantBitrateSeekingAlwaysEnabled(true)
        }
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 55_000, 1_500, 3_000)
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        exoPlayer = ExoPlayer.Builder(appContext, renderersFactory)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(mediaDataSourceFactory, extractorsFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, false)
            .setHandleAudioBecomingNoisy(true)
            .build()

        exoPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (_uiState.value.backendMode != PlayerBackendMode.MEDIA3_EXO) return
                syncMedia3Snapshot(playbackState)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (_uiState.value.backendMode != PlayerBackendMode.FFMPEG_MPV) {
                    _uiState.update { it.copy(isPlaying = isPlaying) }
                    if (isPlaying) {
                        updateDebouncedBuffering(false, immediate = true)
                    } else if (!exoPlayer.playWhenReady) {
                        updateDebouncedBuffering(false, immediate = true)
                    }
                    syncMedia3Snapshot(exoPlayer.playbackState)
                    syncMediaSessionState()
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (_uiState.value.backendMode != PlayerBackendMode.MEDIA3_EXO) return
                currentTracksSnapshot = tracks
                if (shouldTriggerFfmpegOnUnsupportedTracks(tracks)) {
                    switchToFfmpegFallback(
                        reason = "Unsupported device video/audio codec in MediaCodec",
                        autoPlay = exoPlayer.playWhenReady || _uiState.value.hasUserStarted
                    )
                    return
                }
                parseMedia3Tracks(tracks)
            }

            override fun onCues(cueGroup: CueGroup) {
                if (_uiState.value.backendMode != PlayerBackendMode.MEDIA3_EXO) return
                val text = cueGroup.cues
                    .mapNotNull { it.text?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    .joinToString("\n")
                _uiState.update { cur ->
                    val updatedCues = if (text.isNotBlank() && parsedCueUrl == null) {
                        val now = cur.currentPositionMs
                        if (cur.subtitleCues.lastOrNull()?.text == text) cur.subtitleCues
                        else (cur.subtitleCues + PlayerSubtitleCue(now, now + 3500L, text)).takeLast(200)
                    } else cur.subtitleCues
                    cur.copy(activeMedia3Cues = text, subtitleCues = updatedCues)
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (_uiState.value.backendMode != PlayerBackendMode.MEDIA3_EXO) return
                _uiState.update {
                    it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
                }
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                if (_uiState.value.backendMode != PlayerBackendMode.MEDIA3_EXO) return
                _uiState.update { it.copy(playbackSpeed = playbackParameters.speed) }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (_uiState.value.backendMode != PlayerBackendMode.MEDIA3_EXO) return
                applyLoudnessBoost()
            }

            override fun onMetadata(metadata: Metadata) {
                if (_uiState.value.backendMode != PlayerBackendMode.MEDIA3_EXO) return
                val dur = exoPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
                val found = mutableListOf<PlayerChapterEntry>()
                for (i in 0 until metadata.length()) {
                    val entry = metadata.get(i)
                    if (entry is ChapterFrame) {
                        val subTitle = (0 until entry.subFrameCount).firstNotNullOfOrNull { idx ->
                            entry.getSubFrame(idx)?.toString()?.takeIf { it.isNotBlank() }
                        } ?: entry.chapterId
                        found.add(
                            PlayerChapterEntry(
                                title = subTitle.ifBlank { "Chapter ${found.size + 1}" },
                                startMs = entry.startTimeMs.toLong().coerceAtLeast(0L),
                                endMs = entry.endTimeMs.toLong().coerceAtLeast(entry.startTimeMs.toLong())
                            )
                        )
                    }
                }
                if (found.isNotEmpty()) {
                    val sorted = found.sortedBy { it.startMs }.mapIndexed { idx, ch ->
                        if (ch.endMs <= ch.startMs) {
                            val nextStart = found.getOrNull(idx + 1)?.startMs ?: dur
                            ch.copy(endMs = nextStart.coerceAtLeast(ch.startMs))
                        } else ch
                    }
                    _uiState.update { it.copy(chapters = sorted) }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (_uiState.value.backendMode != PlayerBackendMode.MEDIA3_EXO) return
                val pendingMkvSeek = pendingMedia3MkvSeekTargetMs
                if (!ffmpegAttemptedForSource &&
                    pendingMkvSeek >= 0L &&
                    isOnlineMkvSource() &&
                    MPVLib.ensureLoaded()
                ) {
                    pendingMedia3MkvSeekTargetMs = -1L
                    switchToFfmpegFallback(
                        reason = "mkv_seek_error_${error.errorCodeName}",
                        autoPlay = exoPlayer.playWhenReady || _uiState.value.hasUserStarted,
                        explicitResumeMs = pendingMkvSeek
                    )
                    return
                }
                if (!ffmpegAttemptedForSource && shouldFallbackToFfmpeg(error)) {
                    switchToFfmpegFallback(
                        reason = error.errorCodeName,
                        autoPlay = exoPlayer.playWhenReady || _uiState.value.hasUserStarted
                    )
                    return
                }
                val msg = buildFriendlyPlaybackError(error)
                _uiState.update {
                    it.copy(isBuffering = false, isPlaying = false, errorMessage = msg)
                }
            }
        })

        startPositionTicker()
    }

    fun loadAndPrebuffer(source: PlaybackSource) {
        val cleanUrl = source.streamUrl.trim()
        val isSameSource = loadedSourceId == source.id

        if (isSameSource) {
            updateExternalSubtitles(source.externalSubtitles)
            return
        }

        loadedSourceId = source.id
        ffmpegAttemptedForSource = false
        userDisabledSubtitlesForSource = false
        autoSelectedVideoSourceId = null
        autoSelectedAudioSourceId = null
        autoSelectedSubSourceId = null
        parsedCueUrl = null
        resolvedTorrentHttpUrl = null
        resolvedTorrentMimeType = null
        pendingMedia3MkvSeekTargetMs = -1L
        pendingMedia3MkvSeekStartedAtMs = 0L
        pendingInitialResumeMs = source.initialResumeMs.coerceAtLeast(0L)
        cueParseJob?.cancel()
        bufferingDebounceJob?.cancel()
        torrentJob?.cancel()
        torrentManager.stop()
        mpvGeneration.incrementAndGet()
        stopFfmpegPlayback()

        val isTorrent = isTorrentPlaybackSource(source)
        val unsupportedMessage = if (isTorrent) null else validatePlayableUrl(cleanUrl, source.typeBadge)
        if (unsupportedMessage != null) {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            attachedSubUrls = emptySet()
            _uiState.update {
                it.copy(
                    activeSource = source,
                    backendMode = PlayerBackendMode.MEDIA3_EXO,
                    isPrepared = false,
                    isPlaying = false,
                    isBuffering = false,
                    bufferingMessage = null,
                    hasUserStarted = false,
                    hasEnded = false,
                    currentPositionMs = 0L,
                    durationMs = 0L,
                    bufferedPositionMs = 0L,
                    videoTracks = emptyList(),
                    selectedVideoTrackId = null,
                    audioTracks = emptyList(),
                    selectedAudioTrackId = null,
                    subtitleTracks = emptyList(),
                    selectedSubtitleTrackId = null,
                    subtitleDelayMs = 0L,
                    subtitleCues = emptyList(),
                    activeMedia3Cues = "",
                    activeFfmpegSubText = "",
                    chapters = emptyList(),
                    skipSegments = emptyList(),
                    errorMessage = unsupportedMessage
                )
            }
            return
        }

        dynamicHeadersRef.set(source.headers)
        val mergedSubs = source.externalSubtitles
            .filter { isLikelyValidSubtitleSource(it) }
            .distinctBy { it.url.trim() }
        attachedSubUrls = mergedSubs.map { it.url.trim() }.toSet()
        val preparedSource = source.copy(externalSubtitles = mergedSubs)
        val autoplay = source.isLocalFile || source.autoPlay

        if (isTorrent) {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            if (autoplay) requestAudioFocus()
            _uiState.update {
                it.copy(
                    activeSource = preparedSource,
                    backendMode = PlayerBackendMode.MEDIA3_EXO,
                    isPrepared = false,
                    isPlaying = false,
                    isBuffering = true,
                    bufferingMessage = "Starting torrent stream...",
                    hasUserStarted = autoplay,
                    hasEnded = false,
                    currentPositionMs = pendingInitialResumeMs,
                    durationMs = 0L,
                    bufferedPositionMs = 0L,
                    videoTracks = emptyList(),
                    selectedVideoTrackId = null,
                    audioTracks = emptyList(),
                    selectedAudioTrackId = null,
                    subtitleTracks = emptyList(),
                    selectedSubtitleTrackId = null,
                    subtitleDelayMs = 0L,
                    subtitleCues = emptyList(),
                    activeMedia3Cues = "",
                    activeFfmpegSubText = "",
                    chapters = emptyList(),
                    skipSegments = emptyList(),
                    errorMessage = null
                )
            }
            syncMediaSessionMetadata(preparedSource)
            syncMediaSessionState()

            val targetSourceId = source.id
            torrentJob = engineScope.launch {
                val res = torrentManager.startStream(
                    streamUrl = cleanUrl,
                    infoHash = source.infoHash,
                    fileIdx = source.fileIdx,
                    sources = source.sources
                )
                if (loadedSourceId != targetSourceId) return@launch
                res.onSuccess { session ->
                    resolvedTorrentHttpUrl = session.localStreamUrl
                    resolvedTorrentMimeType = session.mimeType
                    val localSource = preparedSource.copy(
                        streamUrl = session.localStreamUrl,
                        mimeType = session.mimeType ?: preparedSource.mimeType
                    )
                    val mediaItem = buildMediaItem(localSource)
                    exoPlayer.playWhenReady = autoplay
                    exoPlayer.setPlaybackSpeed(_uiState.value.playbackSpeed)
                    exoPlayer.setMediaItem(mediaItem)
                    exoPlayer.prepare()
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBuffering = false,
                            isPlaying = false,
                            bufferingMessage = null,
                            errorMessage = err.localizedMessage ?: "Failed to stream torrent. Pick another server."
                        )
                    }
                }
            }
            refreshCueTimelineForSelectedSubtitle()
            return
        }

        val mediaItem = buildMediaItem(preparedSource)
        if (autoplay) {
            requestAudioFocus()
        }

        exoPlayer.playWhenReady = autoplay
        exoPlayer.setPlaybackSpeed(_uiState.value.playbackSpeed)
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.prepare()

        _uiState.update {
            it.copy(
                activeSource = preparedSource,
                backendMode = PlayerBackendMode.MEDIA3_EXO,
                isPrepared = false,
                isPlaying = false,
                isBuffering = true,
                bufferingMessage = null,
                hasUserStarted = autoplay,
                hasEnded = false,
                currentPositionMs = pendingInitialResumeMs,
                durationMs = 0L,
                bufferedPositionMs = 0L,
                videoTracks = emptyList(),
                selectedVideoTrackId = null,
                audioTracks = emptyList(),
                selectedAudioTrackId = null,
                subtitleTracks = emptyList(),
                selectedSubtitleTrackId = null,
                subtitleDelayMs = 0L,
                subtitleCues = emptyList(),
                activeMedia3Cues = "",
                activeFfmpegSubText = "",
                chapters = emptyList(),
                skipSegments = emptyList(),
                errorMessage = null
            )
        }
        syncMediaSessionMetadata(preparedSource)
        syncMediaSessionState()
        refreshCueTimelineForSelectedSubtitle()
    }

    fun setStatusMessage(msg: String?) {
        _uiState.update { it.copy(bufferingMessage = msg) }
    }

    private fun shouldTriggerFfmpegOnUnsupportedTracks(tracks: Tracks): Boolean {
        if (ffmpegAttemptedForSource) return false
        var hasVideoGroup = false
        var hasSupportedVideo = false
        var hasAudioGroup = false
        var hasSupportedAudio = false
        for (group in tracks.groups) {
            when (group.type) {
                C.TRACK_TYPE_VIDEO -> {
                    hasVideoGroup = true
                    for (i in 0 until group.length) {
                        if (group.isTrackSupported(i)) hasSupportedVideo = true
                    }
                }
                C.TRACK_TYPE_AUDIO -> {
                    hasAudioGroup = true
                    for (i in 0 until group.length) {
                        if (group.isTrackSupported(i)) hasSupportedAudio = true
                    }
                }
            }
        }
        return (hasVideoGroup && !hasSupportedVideo) || (hasAudioGroup && !hasSupportedAudio)
    }

    private fun shouldFallbackToFfmpeg(error: PlaybackException): Boolean {
        if (error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) {
            return false
        }
        return MPVLib.ensureLoaded()
    }

    private fun ensureMpvReady(): Boolean {
        if (!MPVLib.ensureLoaded()) return false
        synchronized(mpvInitLock) {
            if (!mpvInitialized) {
                val ok = runCatching {
                    MPVLib.create(appContext)
                    MPVLib.setOptionString("profile", "fast")
                    MPVLib.setOptionString("vo", "null")
                    MPVLib.setOptionString("force-window", "yes")
                    MPVLib.setOptionString("hwdec", "no")
                    MPVLib.setOptionString("video-sync", "audio")
                    MPVLib.setOptionString("ao", "audiotrack,opensles")
                    MPVLib.setOptionString("keep-open", "yes")
                    MPVLib.setOptionString("idle", "yes")
                    MPVLib.setOptionString("demuxer-max-bytes", "48MiB")
                    MPVLib.setOptionString("demuxer-max-back-bytes", "16MiB")
                    MPVLib.setOptionString("hr-seek", "yes")
                    MPVLib.setOptionString("hr-seek-framedrop", "no")
                    MPVLib.setOptionString("force-seekable", "yes")
                    MPVLib.setOptionString("demuxer-seekable-cache", "yes")
                    MPVLib.setOptionString("cache", "yes")
                    MPVLib.setOptionString("network-timeout", "30")
                    MPVLib.setOptionString("sub-color", "0/0/0/0")
                    MPVLib.setOptionString("sub-border-color", "0/0/0/0")
                    MPVLib.setOptionString("sub-back-color", "0/0/0/0")
                    MPVLib.setOptionString("volume-max", "200")
                    MPVLib.init()
                    MPVLib.observeProperty("track-list", MPVLib.MpvFormat.MPV_FORMAT_NONE)
                    MPVLib.observeProperty("chapter-list", MPVLib.MpvFormat.MPV_FORMAT_NONE)
                    MPVLib.observeProperty("pause", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
                    MPVLib.observeProperty("paused-for-cache", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
                    MPVLib.observeProperty("eof-reached", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
                    MPVLib.observeProperty("time-pos", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
                    MPVLib.observeProperty("duration", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
                    MPVLib.observeProperty("sub-text", MPVLib.MpvFormat.MPV_FORMAT_STRING)
                    MPVLib.observeProperty("aid", MPVLib.MpvFormat.MPV_FORMAT_INT64)
                    MPVLib.observeProperty("sid", MPVLib.MpvFormat.MPV_FORMAT_INT64)
                    true
                }.onFailure { err ->
                    Log.e(TAG, "MPVLib init failed", err)
                }.getOrDefault(false)
                mpvInitialized = ok
            }
            if (mpvInitialized) {
                MPVLib.addObserver(mpvObserver)
            }
            return mpvInitialized
        }
    }

    private fun switchToFfmpegFallback(
        reason: String,
        autoPlay: Boolean,
        explicitResumeMs: Long? = null
    ) {
        val source = _uiState.value.activeSource ?: return
        if (ffmpegAttemptedForSource) return
        ffmpegAttemptedForSource = true
        pendingMedia3MkvSeekTargetMs = -1L

        val resumeMs = explicitResumeMs?.coerceAtLeast(0L) ?: maxOf(
            exoPlayer.currentPosition.takeIf { it > 0L } ?: _uiState.value.currentPositionMs,
            pendingInitialResumeMs
        )
        pendingInitialResumeMs = 0L
        Log.i(TAG, "Switching to FFmpeg at ${resumeMs}ms (reason=$reason)")

        exoPlayer.stop()
        exoPlayer.clearMediaItems()

        ffmpegPendingResumeMs = resumeMs.coerceAtLeast(0L)
        ffmpegPendingPlay = autoPlay
        ffmpegAddedSubUrls.clear()
        val generation = mpvGeneration.incrementAndGet()

        _uiState.update {
            it.copy(
                backendMode = PlayerBackendMode.FFMPEG_MPV,
                isBuffering = true,
                isPrepared = false,
                errorMessage = null,
                videoTracks = emptyList(),
                audioTracks = emptyList(),
                subtitleTracks = emptyList(),
                activeMedia3Cues = "",
                activeFfmpegSubText = ""
            )
        }

        engineScope.launch(mpvDispatcher) {
            if (mpvGeneration.get() != generation) return@launch
            if (!ensureMpvReady()) {
                withContext(Dispatchers.Main.immediate) {
                    if (mpvGeneration.get() == generation) {
                        _uiState.update {
                            it.copy(
                                isBuffering = false,
                                isPlaying = false,
                                errorMessage = "Device decoder failed and FFmpeg library could not load."
                            )
                        }
                    }
                }
                return@launch
            }
            if (mpvGeneration.get() != generation) return@launch

            val targetUrl = resolveFfmpegPlayableUrl(source.streamUrl.trim())
            if (targetUrl == null) {
                withContext(Dispatchers.Main.immediate) {
                    if (mpvGeneration.get() == generation) {
                        _uiState.update {
                            it.copy(
                                isBuffering = false,
                                isPlaying = false,
                                errorMessage = "Offline video file cannot be opened for FFmpeg playback."
                            )
                        }
                    }
                }
                return@launch
            }

            synchronized(mpvSurfaceLock) {
                applyFfmpegHeadersLocked(source.headers)
                val surf = activeSurface
                if (surf != null && surf.isValid) {
                    runCatching {
                        MPVLib.attachSurface(surf)
                        if (activeSurfaceWidth > 0 && activeSurfaceHeight > 0) {
                            MPVLib.setPropertyString(
                                "android-surface-size",
                                "${activeSurfaceWidth}x${activeSurfaceHeight}"
                            )
                        }
                        MPVLib.setPropertyString("force-window", "yes")
                        MPVLib.setPropertyString("vo", "gpu")
                        MPVLib.setPropertyString("vid", "auto")
                        applyFfmpegResizeModeLocked(_uiState.value.resizeMode)
                    }
                } else {
                    runCatching {
                        MPVLib.setPropertyString("vo", "null")
                    }
                }
                ffmpegStoppingIntentional = true
                runCatching { MPVLib.command(arrayOf("stop")) }
                ffmpegStoppingIntentional = false
                runCatching {
                    MPVLib.setPropertyDouble("sub-delay", _uiState.value.subtitleDelayMs / 1000.0)
                    MPVLib.setPropertyBoolean("pause", !autoPlay)
                    MPVLib.command(arrayOf("loadfile", targetUrl, "replace"))
                }.onFailure { err ->
                    Log.e(TAG, "MPV loadfile failed", err)
                    engineScope.launch {
                        if (mpvGeneration.get() == generation) {
                            _uiState.update {
                                it.copy(
                                    isBuffering = false,
                                    isPlaying = false,
                                    errorMessage = "FFmpeg failed to open stream: ${err.localizedMessage ?: "error"}"
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun resolveFfmpegPlayableUrl(rawUrl: String): String? {
        resolvedTorrentHttpUrl?.let { return it }
        val lower = rawUrl.lowercase(Locale.ENGLISH)
        return when {
            lower.startsWith("file:") -> {
                val decodedPath = runCatching { Uri.parse(rawUrl).path }.getOrNull()?.takeIf { it.isNotBlank() }
                if (decodedPath != null && File(decodedPath).exists()) decodedPath else null
            }
            lower.startsWith("content:") -> {
                val fd = runCatching {
                    appContext.contentResolver.openFileDescriptor(Uri.parse(rawUrl), "r")?.detachFd()
                }.getOrNull()
                if (fd != null && fd >= 0) "fdclose://$fd" else null
            }
            else -> rawUrl
        }
    }

    private fun applyFfmpegHeadersLocked(headers: Map<String, String>) {
        var userAgent = DEFAULT_USER_AGENT
        val headerFields = mutableListOf<String>()
        headers.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) {
                if (k.equals("user-agent", ignoreCase = true)) {
                    userAgent = v
                } else {
                    headerFields.add("${k.trim()}: ${v.trim()}")
                }
            }
        }
        runCatching {
            MPVLib.setPropertyString("user-agent", userAgent)
            MPVLib.setPropertyString("http-header-fields", headerFields.joinToString(","))
        }
    }

    private fun attachFfmpegExternalSubtitlesLocked(subs: List<PlayerSubtitleSource>) {
        if (!mpvInitialized || subs.isEmpty()) return
        subs.forEach { sub ->
            val u = sub.url.trim()
            if (u.isNotBlank() && ffmpegAddedSubUrls.add(u)) {
                val target = if (u.startsWith("file:", ignoreCase = true)) {
                    runCatching { Uri.parse(u).path }.getOrNull()?.takeIf { it.isNotBlank() } ?: u
                } else u
                runCatching {
                    MPVLib.command(arrayOf("sub-add", target, "auto", sub.label.ifBlank { sub.language }))
                }
            }
        }
    }

    fun attachFfmpegSurface(surface: Surface) {
        synchronized(mpvSurfaceLock) {
            activeSurface = surface
            if (_uiState.value.backendMode == PlayerBackendMode.FFMPEG_MPV && mpvInitialized && surface.isValid) {
                runCatching {
                    MPVLib.attachSurface(surface)
                    if (activeSurfaceWidth > 0 && activeSurfaceHeight > 0) {
                        MPVLib.setPropertyString(
                            "android-surface-size",
                            "${activeSurfaceWidth}x${activeSurfaceHeight}"
                        )
                    }
                    MPVLib.setPropertyString("force-window", "yes")
                    MPVLib.setPropertyString("vo", "gpu")
                    MPVLib.setPropertyString("vid", "auto")
                    applyFfmpegResizeModeLocked(_uiState.value.resizeMode)
                }
            }
        }
    }

    fun onFfmpegSurfaceChanged(width: Int, height: Int) {
        synchronized(mpvSurfaceLock) {
            if (width > 0 && height > 0) {
                activeSurfaceWidth = width
                activeSurfaceHeight = height
                if (_uiState.value.backendMode == PlayerBackendMode.FFMPEG_MPV && mpvInitialized) {
                    runCatching {
                        MPVLib.setPropertyString("android-surface-size", "${width}x${height}")
                    }
                }
            }
        }
    }

    fun detachFfmpegSurface(surface: Surface? = null) {
        synchronized(mpvSurfaceLock) {
            if (surface != null && activeSurface !== surface) {
                return
            }
            activeSurface = null
            activeSurfaceWidth = 0
            activeSurfaceHeight = 0
            if (mpvInitialized) {
                runCatching { MPVLib.setPropertyString("vo", "null") }
                runCatching { MPVLib.detachSurface() }
            }
        }
    }

    private fun stopFfmpegPlayback() {
        ffmpegPendingResumeMs = 0L
        ffmpegPendingPlay = false
        ffmpegAddedSubUrls.clear()
        engineScope.launch(mpvDispatcher) {
            if (mpvInitialized) {
                synchronized(mpvSurfaceLock) {
                    ffmpegStoppingIntentional = true
                    runCatching {
                        MPVLib.setPropertyBoolean("pause", true)
                        MPVLib.command(arrayOf("stop"))
                    }
                }
            }
        }
    }

    private fun applyFfmpegResizeModeLocked(mode: PlayerResizeMode) {
        if (!mpvInitialized) return
        runCatching {
            when (mode) {
                PlayerResizeMode.FIT -> {
                    MPVLib.setPropertyString("video-aspect-override", "-1")
                    MPVLib.setPropertyDouble("panscan", 0.0)
                    MPVLib.setPropertyBoolean("keepaspect", true)
                }
                PlayerResizeMode.FILL -> {
                    MPVLib.setPropertyString("video-aspect-override", "-1")
                    MPVLib.setPropertyDouble("panscan", 0.0)
                    MPVLib.setPropertyBoolean("keepaspect", false)
                }
                PlayerResizeMode.ZOOM -> {
                    MPVLib.setPropertyString("video-aspect-override", "-1")
                    MPVLib.setPropertyBoolean("keepaspect", true)
                    MPVLib.setPropertyDouble("panscan", 1.0)
                }
            }
        }
    }

    private fun refreshFfmpegTracks() {
        if (!mpvInitialized || _uiState.value.backendMode != PlayerBackendMode.FFMPEG_MPV) return
        runCatching {
            val count = MPVLib.getPropertyInt("track-list/count") ?: 0
            val curAid = MPVLib.getPropertyInt("aid") ?: -1
            val curSid = MPVLib.getPropertyInt("sid") ?: -1
            val audioList = mutableListOf<PlayerTrackOption>()
            val subList = mutableListOf<PlayerTrackOption>()

            for (i in 0 until count) {
                val type = MPVLib.getPropertyString("track-list/$i/type") ?: continue
                val trackId = MPVLib.getPropertyInt("track-list/$i/id") ?: (i + 1)
                val title = MPVLib.getPropertyString("track-list/$i/title").orEmpty()
                val lang = MPVLib.getPropertyString("track-list/$i/lang").orEmpty()
                val codec = MPVLib.getPropertyString("track-list/$i/codec").orEmpty()
                val selected = MPVLib.getPropertyBoolean("track-list/$i/selected") ?: false

                when (type) {
                    "audio" -> {
                        val langName = formatTrackLanguage(lang)
                        val label = when {
                            title.isNotBlank() && langName != null -> "$langName • $title"
                            title.isNotBlank() -> title
                            langName != null -> langName
                            else -> "Audio $trackId"
                        }
                        audioList.add(
                            PlayerTrackOption(
                                groupIndex = 0,
                                trackIndex = trackId,
                                id = "ff_a_$trackId",
                                label = label,
                                language = lang,
                                detail = codec.uppercase(Locale.ENGLISH).takeIf { it.isNotBlank() },
                                sortRank = trackId,
                                isSelected = selected || trackId == curAid,
                                isSupported = true
                            )
                        )
                    }
                    "sub" -> {
                        val langName = formatTrackLanguage(lang)
                        val label = when {
                            title.isNotBlank() && !title.equals("und", ignoreCase = true) -> title
                            langName != null -> langName
                            else -> "Subtitle $trackId"
                        }
                        subList.add(
                            PlayerTrackOption(
                                groupIndex = 0,
                                trackIndex = trackId,
                                id = "ff_s_$trackId",
                                label = label,
                                language = lang,
                                detail = codec.uppercase(Locale.ENGLISH).takeIf { it.isNotBlank() },
                                sortRank = trackId,
                                isSelected = selected || trackId == curSid,
                                isSupported = true
                            )
                        )
                    }
                }
            }

            _uiState.update { st ->
                val selAudio = audioList.firstOrNull { it.isSelected }?.id
                val selSub = subList.firstOrNull { it.isSelected }?.id
                st.copy(
                    audioTracks = audioList,
                    selectedAudioTrackId = selAudio,
                    subtitleTracks = subList,
                    selectedSubtitleTrackId = selSub,
                    subtitlesEnabled = selSub != null
                )
            }
            applyPreferredTracksLocked(
                videoTracks = emptyList(),
                audioTracks = audioList,
                subTracks = subList,
                allowSubDisable = !userDisabledSubtitlesForSource
            )
        }
    }

    private fun refreshFfmpegChapters() {
        if (!mpvInitialized || _uiState.value.backendMode != PlayerBackendMode.FFMPEG_MPV) return
        runCatching {
            val count = MPVLib.getPropertyInt("chapter-list/count") ?: 0
            if (count <= 0) return
            val totalDur = _uiState.value.durationMs
            val raw = ArrayList<Pair<String, Long>>(count)
            for (i in 0 until count) {
                val title = MPVLib.getPropertyString("chapter-list/$i/title")?.trim()
                    ?.takeIf { it.isNotBlank() } ?: "Chapter ${i + 1}"
                val startSec = MPVLib.getPropertyDouble("chapter-list/$i/time") ?: 0.0
                val startMs = (startSec * 1000.0).toLong().coerceAtLeast(0L)
                raw.add(title to startMs)
            }
            val chapters = raw.mapIndexed { idx, (title, startMs) ->
                val endMs = raw.getOrNull(idx + 1)?.second
                    ?: totalDur.takeIf { it > startMs }
                    ?: (startMs + 60_000L)
                PlayerChapterEntry(
                    title = title,
                    startMs = startMs,
                    endMs = endMs.coerceAtLeast(startMs)
                )
            }
            _uiState.update { it.copy(chapters = chapters) }
        }
    }

    fun updateExternalSubtitles(subtitles: List<PlayerSubtitleSource>, forceSelectNew: Boolean = false) {
        val source = _uiState.value.activeSource ?: return
        if (subtitles.isEmpty()) return

        val filteredIncoming = subtitles.filter { isLikelyValidSubtitleSource(it) }
        if (filteredIncoming.isEmpty()) return

        val combined = (source.externalSubtitles + filteredIncoming)
            .filter { isLikelyValidSubtitleSource(it) }
            .distinctBy { it.url.trim() }
        val newUrls = combined.map { it.url.trim() }.toSet()
        if (newUrls == attachedSubUrls && !forceSelectNew) return

        attachedSubUrls = newUrls
        val updatedSource = source.copy(externalSubtitles = combined)
        _uiState.update { it.copy(activeSource = updatedSource) }

        if (_uiState.value.backendMode == PlayerBackendMode.FFMPEG_MPV) {
            engineScope.launch(mpvDispatcher) {
                attachFfmpegExternalSubtitlesLocked(combined)
                if (forceSelectNew) {
                    refreshFfmpegTracks()
                    val latest = filteredIncoming.lastOrNull()
                    if (latest != null) {
                        val opt = _uiState.value.subtitleTracks.lastOrNull {
                            it.label.contains(latest.label, ignoreCase = true)
                        } ?: _uiState.value.subtitleTracks.lastOrNull()
                        if (opt != null) {
                            withContext(Dispatchers.Main.immediate) {
                                selectSubtitleTrack(opt.id)
                            }
                        }
                    }
                }
            }
            return
        }

        val resumePos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val shouldPlay = exoPlayer.playWhenReady
        val mediaItem = buildMediaItem(updatedSource)
        exoPlayer.setMediaItem(mediaItem, resumePos)
        exoPlayer.playWhenReady = shouldPlay
        exoPlayer.prepare()
    }

    fun importExternalSubtitle(uri: Uri, onComplete: ((Boolean, String) -> Unit)? = null) {
        engineScope.launch(Dispatchers.IO) {
            val rawName = queryDisplayName(uri) ?: uri.lastPathSegment ?: "Imported Subtitle"
            val ext = rawName.substringAfterLast('.', "").lowercase(Locale.ENGLISH).let {
                when (it) {
                    "vtt", "ass", "ssa", "ttml", "srt" -> it
                    else -> "srt"
                }
            }
            val rawBytes = runCatching {
                appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (rawBytes == null || rawBytes.isEmpty()) {
                withContext(Dispatchers.Main.immediate) {
                    onComplete?.invoke(false, "Unable to read subtitle file.")
                }
                return@launch
            }
            val text = rawBytes.toString(Charsets.UTF_8)
            if (isHtmlPayload(text)) {
                withContext(Dispatchers.Main.immediate) {
                    onComplete?.invoke(false, "Invalid subtitle file.")
                }
                return@launch
            }
            val subDir = File(appContext.cacheDir, "player_imported_subs").apply { mkdirs() }
            val safeFile = File(subDir, "sub_${System.currentTimeMillis()}.$ext")
            safeFile.writeBytes(rawBytes)

            val parsedCues = parseAnySubtitleCues(text)
            val mime = when (ext) {
                "vtt" -> MimeTypes.TEXT_VTT
                "ass", "ssa" -> MimeTypes.TEXT_SSA
                "ttml" -> MimeTypes.APPLICATION_TTML
                else -> MimeTypes.APPLICATION_SUBRIP
            }
            val label = rawName.substringBeforeLast('.').ifBlank { "Imported Subtitle" }
            val importedSource = PlayerSubtitleSource(
                id = "imported_${System.currentTimeMillis()}",
                label = "$label (Imported)",
                language = "und",
                url = Uri.fromFile(safeFile).toString(),
                mimeType = mime
            )
            withContext(Dispatchers.Main.immediate) {
                userDisabledSubtitlesForSource = false
                autoSelectedSubSourceId = null
                parsedCueUrl = importedSource.url
                if (parsedCues.isNotEmpty()) {
                    _uiState.update { it.copy(subtitleCues = parsedCues) }
                }
                updateExternalSubtitles(listOf(importedSource), forceSelectNew = true)
                onComplete?.invoke(true, label)
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    fun startPlayback() {
        val current = _uiState.value
        if (current.errorMessage != null) {
            retry()
            return
        }
        requestAudioFocus()
        _uiState.update { it.copy(hasUserStarted = true, hasEnded = false) }
        if (current.backendMode == PlayerBackendMode.FFMPEG_MPV) {
            ffmpegPendingPlay = true
            engineScope.launch(mpvDispatcher) {
                if (mpvInitialized) runCatching { MPVLib.setPropertyBoolean("pause", false) }
            }
            _uiState.update { it.copy(isPlaying = true) }
            syncMediaSessionState()
            return
        }
        if (exoPlayer.playbackState == Player.STATE_IDLE && current.activeSource != null) {
            exoPlayer.prepare()
        }
        exoPlayer.playWhenReady = true
        exoPlayer.play()
        syncMediaSessionState()
    }

    fun togglePlayPause() {
        val st = _uiState.value
        if (!st.hasUserStarted) {
            startPlayback()
            return
        }
        if (st.backendMode == PlayerBackendMode.FFMPEG_MPV) {
            if (st.hasEnded) {
                requestAudioFocus()
                ffmpegSeekGuardUntilMs = System.currentTimeMillis() + 900L
                engineScope.launch(mpvDispatcher) {
                    if (mpvInitialized) {
                        runCatching {
                            MPVLib.command(arrayOf("seek", "0", "absolute"))
                            MPVLib.setPropertyBoolean("pause", false)
                        }
                    }
                }
                _uiState.update { it.copy(isPlaying = true, hasEnded = false, currentPositionMs = 0L) }
                syncMediaSessionState()
                return
            }
            val nextPause = st.isPlaying
            if (!nextPause) requestAudioFocus() else abandonAudioFocus()
            ffmpegPendingPlay = !nextPause
            engineScope.launch(mpvDispatcher) {
                if (mpvInitialized) runCatching { MPVLib.setPropertyBoolean("pause", nextPause) }
            }
            _uiState.update { it.copy(isPlaying = !nextPause) }
            if (nextPause) updateDebouncedBuffering(false, immediate = true)
            syncMediaSessionState()
            return
        }
        if (exoPlayer.playbackState == Player.STATE_ENDED) {
            requestAudioFocus()
            exoPlayer.seekTo(0L)
            exoPlayer.playWhenReady = true
            exoPlayer.play()
            syncMediaSessionState()
            return
        }
        if (exoPlayer.isPlaying) {
            pause()
        } else {
            requestAudioFocus()
            exoPlayer.playWhenReady = true
            exoPlayer.play()
            syncMediaSessionState()
        }
    }

    fun pause(fromFocusLoss: Boolean = false) {
        if (!fromFocusLoss) {
            resumeOnFocusGain = false
            abandonAudioFocus()
        }
        updateDebouncedBuffering(false, immediate = true)
        if (_uiState.value.backendMode == PlayerBackendMode.FFMPEG_MPV) {
            ffmpegPendingPlay = false
            engineScope.launch(mpvDispatcher) {
                if (mpvInitialized) runCatching { MPVLib.setPropertyBoolean("pause", true) }
            }
            _uiState.update { it.copy(isPlaying = false) }
        } else {
            exoPlayer.pause()
        }
        syncMediaSessionState()
    }

    fun playIfPrepared() {
        val st = _uiState.value
        if (!st.hasUserStarted) return
        requestAudioFocus()
        if (st.backendMode == PlayerBackendMode.FFMPEG_MPV) {
            ffmpegPendingPlay = true
            engineScope.launch(mpvDispatcher) {
                if (mpvInitialized) runCatching { MPVLib.setPropertyBoolean("pause", false) }
            }
            _uiState.update { it.copy(isPlaying = true) }
        } else {
            exoPlayer.playWhenReady = true
            exoPlayer.play()
        }
        syncMediaSessionState()
    }

    fun retry() {
        val src = _uiState.value.activeSource ?: return
        loadedSourceId = null
        loadAndPrebuffer(src)
        requestAudioFocus()
        _uiState.update { it.copy(hasUserStarted = true) }
        if (!isTorrentPlaybackSource(src)) {
            exoPlayer.playWhenReady = true
            exoPlayer.play()
        }
        syncMediaSessionState()
    }

    fun seekTo(positionMs: Long) {
        val st = _uiState.value
        if (st.backendMode == PlayerBackendMode.FFMPEG_MPV) {
            val dur = st.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
            val target = positionMs.coerceIn(0L, dur)
            ffmpegSeekGuardUntilMs = System.currentTimeMillis() + 1000L
            engineScope.launch(mpvDispatcher) {
                if (mpvInitialized) {
                    runCatching {
                        MPVLib.command(
                            arrayOf(
                                "seek",
                                String.format(Locale.US, "%.3f", target / 1000.0),
                                "absolute"
                            )
                        )
                    }
                }
            }
            _uiState.update { it.copy(currentPositionMs = target, hasEnded = false) }
            syncMediaSessionState()
            return
        }
        val duration = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = positionMs.coerceIn(0L, duration)
        if (!ffmpegAttemptedForSource && isOnlineMkvSource()) {
            pendingMedia3MkvSeekTargetMs = target
            pendingMedia3MkvSeekStartedAtMs = System.currentTimeMillis()
        } else {
            pendingMedia3MkvSeekTargetMs = -1L
        }
        exoPlayer.seekTo(target)
        _uiState.update { it.copy(currentPositionMs = target, hasEnded = false) }
        syncMediaSessionState()
    }

    fun seekBy(deltaMs: Long) {
        val st = _uiState.value
        val cur = if (st.backendMode == PlayerBackendMode.FFMPEG_MPV) st.currentPositionMs else exoPlayer.currentPosition
        seekTo(cur + deltaMs)
    }

    fun updateSkipSegments(segments: List<PlayerSkipSegment>) {
        _uiState.update { it.copy(skipSegments = segments.sortedBy { s -> s.startMs }) }
    }

    fun selectChapter(chapter: PlayerChapterEntry) {
        seekTo(chapter.startMs)
    }

    fun updatePreferences(
        preferredQualityHeight: Int? = null,
        preferredAudioLang: String? = null,
        secondaryAudioLang: String? = null,
        preferredSubLang: String? = null
    ) {
        prefQualityHeight = preferredQualityHeight?.takeIf { it > 0 }
        prefAudioLang = preferredAudioLang?.trim()?.takeIf { it.isNotBlank() }
        prefSecondaryAudioLang = secondaryAudioLang?.trim()?.takeIf { it.isNotBlank() }
        prefSubLang = preferredSubLang?.trim()?.takeIf { it.isNotBlank() }
        autoSelectedVideoSourceId = null
        autoSelectedAudioSourceId = null
        autoSelectedSubSourceId = null
        val st = _uiState.value
        if (st.activeSource != null && st.isPrepared) {
            applyPreferredTracksLocked(
                videoTracks = st.videoTracks,
                audioTracks = st.audioTracks,
                subTracks = st.subtitleTracks,
                allowSubDisable = !userDisabledSubtitlesForSource
            )
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val safeSpeed = speed.coerceIn(0.25f, 3.0f)
        if (_uiState.value.backendMode == PlayerBackendMode.FFMPEG_MPV) {
            engineScope.launch(mpvDispatcher) {
                if (mpvInitialized) runCatching { MPVLib.setPropertyDouble("speed", safeSpeed.toDouble()) }
            }
        } else {
            exoPlayer.setPlaybackSpeed(safeSpeed)
        }
        _uiState.update { it.copy(playbackSpeed = safeSpeed) }
        syncMediaSessionState()
    }

    fun setSubtitleDelayMs(delayMs: Long) {
        val clamped = delayMs.coerceIn(-120_000L, 120_000L)
        if (_uiState.value.backendMode == PlayerBackendMode.FFMPEG_MPV) {
            engineScope.launch(mpvDispatcher) {
                if (mpvInitialized) runCatching { MPVLib.setPropertyDouble("sub-delay", clamped / 1000.0) }
            }
        }
        _uiState.update { it.copy(subtitleDelayMs = clamped) }
    }

    fun shiftSubtitleDelay(deltaMs: Long) {
        setSubtitleDelayMs(_uiState.value.subtitleDelayMs + deltaMs)
    }

    fun setResizeMode(mode: PlayerResizeMode) {
        if (_uiState.value.backendMode == PlayerBackendMode.FFMPEG_MPV) {
            applyFfmpegResizeModeLocked(mode)
        }
        _uiState.update { it.copy(resizeMode = mode) }
    }

    fun cycleResizeMode(): PlayerResizeMode {
        val next = _uiState.value.resizeMode.next()
        setResizeMode(next)
        return next
    }

    fun setAudioBoost(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        _uiState.update { it.copy(audioBoostFraction = clamped) }
        applyLoudnessBoost()
    }

    private fun applyLoudnessBoost() {
        val boost = _uiState.value.audioBoostFraction.coerceIn(0f, 1f)
        if (_uiState.value.backendMode == PlayerBackendMode.FFMPEG_MPV) {
            if (mpvInitialized) {
                runCatching {
                    val targetVol = 100 + (boost * 100f).toInt()
                    MPVLib.setPropertyInt("volume", targetVol)
                }
            }
            return
        }
        val sessionId = runCatching { exoPlayer.audioSessionId }.getOrDefault(C.AUDIO_SESSION_ID_UNSET)
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId <= 0) return
        runCatching {
            if (loudnessEnhancer == null || loudnessSessionId != sessionId) {
                runCatching { loudnessEnhancer?.release() }
                loudnessEnhancer = LoudnessEnhancer(sessionId)
                loudnessSessionId = sessionId
            }
            loudnessEnhancer?.apply {
                setTargetGain((boost * 1500f).toInt())
                enabled = boost > 0.01f
            }
        }
    }

    private fun pickDefaultSubtitleTrack(tracks: List<PlayerTrackOption>): PlayerTrackOption? {
        val pref = prefSubLang?.lowercase(Locale.ENGLISH)?.trim()
        if (pref == "off" || pref == "none" || pref == "disabled") {
            return null
        }
        val supported = tracks.filter { it.isSupported }.ifEmpty { tracks }
        if (!pref.isNullOrBlank()) {
            supported.firstOrNull { matchesLanguageCode(it, pref) }?.let { return it }
        }
        return supported.firstOrNull { matchesLanguageCode(it, "en") } ?: supported.firstOrNull()
    }

    private fun applyPreferredTracksLocked(
        videoTracks: List<PlayerTrackOption>,
        audioTracks: List<PlayerTrackOption>,
        subTracks: List<PlayerTrackOption>,
        allowSubDisable: Boolean
    ) {
        val sourceId = loadedSourceId ?: return

        if (videoTracks.isNotEmpty() && autoSelectedVideoSourceId != sourceId) {
            autoSelectedVideoSourceId = sourceId
            val targetH = prefQualityHeight
            if (targetH != null && _uiState.value.backendMode == PlayerBackendMode.MEDIA3_EXO) {
                val best = videoTracks.minByOrNull { opt ->
                    val h = opt.sortRank / 10_000
                    kotlin.math.abs(h - targetH)
                }
                if (best != null && best.id != _uiState.value.selectedVideoTrackId) {
                    selectVideoTrack(best.id)
                }
            }
        }

        if (audioTracks.isNotEmpty() && autoSelectedAudioSourceId != sourceId) {
            autoSelectedAudioSourceId = sourceId
            val preferred = prefAudioLang?.let { lang ->
                audioTracks.firstOrNull { it.isSupported && matchesLanguageCode(it, lang) }
            } ?: prefSecondaryAudioLang?.let { lang ->
                audioTracks.firstOrNull { it.isSupported && matchesLanguageCode(it, lang) }
            }
            if (preferred != null && preferred.id != _uiState.value.selectedAudioTrackId) {
                selectAudioTrack(preferred.id)
            }
        }

        if (allowSubDisable && subTracks.isNotEmpty() && autoSelectedSubSourceId != sourceId) {
            autoSelectedSubSourceId = sourceId
            val pref = prefSubLang?.lowercase(Locale.ENGLISH)?.trim()
            if (pref == "off" || pref == "none" || pref == "disabled") {
                if (_uiState.value.subtitlesEnabled || _uiState.value.selectedSubtitleTrackId != null) {
                    selectSubtitleTrack(null)
                }
            } else {
                val preferredSub = pickDefaultSubtitleTrack(subTracks)
                if (preferredSub != null && preferredSub.id != _uiState.value.selectedSubtitleTrackId) {
                    selectSubtitleTrack(preferredSub.id)
                }
            }
        }
    }

    private fun matchesLanguageCode(track: PlayerTrackOption, code: String): Boolean {
        val norm = code.lowercase(Locale.ENGLISH).trim()
        if (norm.isBlank()) return false
        val tLang = track.language?.lowercase(Locale.ENGLISH).orEmpty()
        val tLabel = track.label.lowercase(Locale.ENGLISH)
        val aliases = when (norm) {
            "en", "eng", "english" -> setOf("en", "eng", "english")
            "ja", "jpn", "japanese" -> setOf("ja", "jpn", "japanese", "jp")
            "hi", "hin", "hindi" -> setOf("hi", "hin", "hindi")
            "es", "spa", "spanish" -> setOf("es", "spa", "spanish")
            "fr", "fra", "fre", "french" -> setOf("fr", "fra", "fre", "french")
            "de", "deu", "ger", "german" -> setOf("de", "deu", "ger", "german")
            "ko", "kor", "korean" -> setOf("ko", "kor", "korean")
            "zh", "zho", "chi", "chinese" -> setOf("zh", "zho", "chi", "chinese")
            "ar", "ara", "arabic" -> setOf("ar", "ara", "arabic")
            "pt", "por", "portuguese" -> setOf("pt", "por", "portuguese")
            "ru", "rus", "russian" -> setOf("ru", "rus", "russian")
            "it", "ita", "italian" -> setOf("it", "ita", "italian")
            else -> setOf(norm)
        }
        return aliases.any { a ->
            tLang == a || tLang.startsWith("$a-") || tLang.startsWith("${a}_") ||
                tLabel.contains(a)
        }
    }

    fun selectVideoTrack(trackId: String?) {
        if (_uiState.value.backendMode == PlayerBackendMode.FFMPEG_MPV) return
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
        if (_uiState.value.backendMode == PlayerBackendMode.FFMPEG_MPV) {
            val opt = _uiState.value.audioTracks.firstOrNull { it.id == trackId } ?: return
            engineScope.launch(mpvDispatcher) {
                if (mpvInitialized) runCatching { MPVLib.setPropertyInt("aid", opt.trackIndex) }
            }
            _uiState.update { st ->
                st.copy(
                    selectedAudioTrackId = trackId,
                    audioTracks = st.audioTracks.map { it.copy(isSelected = it.id == trackId) }
                )
            }
            return
        }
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
        userDisabledSubtitlesForSource = (trackId == null)
        if (_uiState.value.backendMode == PlayerBackendMode.FFMPEG_MPV) {
            if (trackId == null) {
                engineScope.launch(mpvDispatcher) {
                    if (mpvInitialized) runCatching { MPVLib.setPropertyString("sid", "no") }
                }
                _uiState.update { st ->
                    st.copy(
                        subtitlesEnabled = false,
                        selectedSubtitleTrackId = null,
                        activeFfmpegSubText = "",
                        subtitleTracks = st.subtitleTracks.map { it.copy(isSelected = false) }
                    )
                }
            } else {
                val opt = _uiState.value.subtitleTracks.firstOrNull { it.id == trackId } ?: return
                engineScope.launch(mpvDispatcher) {
                    if (mpvInitialized) runCatching { MPVLib.setPropertyInt("sid", opt.trackIndex) }
                }
                _uiState.update { st ->
                    st.copy(
                        subtitlesEnabled = true,
                        selectedSubtitleTrackId = trackId,
                        subtitleTracks = st.subtitleTracks.map { it.copy(isSelected = it.id == trackId) }
                    )
                }
                refreshCueTimelineForSelectedSubtitle()
            }
            return
        }

        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (trackId == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
            exoPlayer.trackSelectionParameters = builder.build()
            _uiState.update { st ->
                st.copy(
                    subtitlesEnabled = false,
                    selectedSubtitleTrackId = null,
                    activeMedia3Cues = "",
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
        refreshCueTimelineForSelectedSubtitle()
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
            } else if (st.backendMode == PlayerBackendMode.MEDIA3_EXO) {
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .build()
                _uiState.update { it.copy(subtitlesEnabled = true) }
            }
        }
    }

    private fun refreshCueTimelineForSelectedSubtitle() {
        val st = _uiState.value
        val source = st.activeSource ?: return
        val extSubs = source.externalSubtitles
        if (extSubs.isEmpty()) return

        val selected = st.subtitleTracks.firstOrNull { it.id == st.selectedSubtitleTrackId }
        val matchedExt = extSubs.firstOrNull { ext ->
            selected != null && (
                selected.label.equals(ext.label, ignoreCase = true) ||
                    (!selected.language.isNullOrBlank() && selected.language.equals(ext.language, ignoreCase = true))
                )
        } ?: extSubs.firstOrNull() ?: return

        if (matchedExt.url == parsedCueUrl) return
        cueParseJob?.cancel()
        cueParseJob = engineScope.launch(Dispatchers.IO) {
            val rawText = loadSubtitleRawText(matchedExt) ?: return@launch
            val cues = parseAnySubtitleCues(rawText)
            if (cues.isNotEmpty()) {
                parsedCueUrl = matchedExt.url
                withContext(Dispatchers.Main.immediate) {
                    _uiState.update { it.copy(subtitleCues = cues) }
                }
            }
        }
    }

    private fun isLikelyValidSubtitleSource(sub: PlayerSubtitleSource): Boolean {
        val u = sub.url.trim()
        if (u.isBlank()) return false
        val scheme = runCatching { Uri.parse(u).scheme?.lowercase(Locale.ENGLISH) }.getOrNull() ?: return false
        if (scheme !in setOf("http", "https", "file", "content")) return false
        val lower = u.lowercase(Locale.ENGLISH)
        if (lower.endsWith(".jpg") || lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".mp4")) {
            return false
        }
        return true
    }

    private fun isHtmlPayload(raw: String): Boolean {
        val trimmed = raw.trimStart().take(320).lowercase(Locale.ENGLISH)
        return trimmed.startsWith("<!doctype html") ||
            trimmed.startsWith("<html") ||
            trimmed.contains("<head>") ||
            (trimmed.contains("<title>") && trimmed.contains("404"))
    }

    private fun loadSubtitleRawText(sub: PlayerSubtitleSource): String? {
        val u = sub.url.trim()
        val raw = runCatching {
            when {
                u.startsWith("file:", ignoreCase = true) -> {
                    val path = Uri.parse(u).path ?: return null
                    File(path).takeIf { it.exists() }?.readText()
                }
                u.startsWith("content:", ignoreCase = true) -> {
                    appContext.contentResolver.openInputStream(Uri.parse(u))?.bufferedReader()?.use { it.readText() }
                }
                u.startsWith("http", ignoreCase = true) -> {
                    val reqBuilder = Request.Builder().url(u)
                    sub.headers.forEach { (k, v) ->
                        if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v)
                    }
                    okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        val ctype = resp.header("Content-Type").orEmpty().lowercase(Locale.ENGLISH)
                        if (resp.isSuccessful && !ctype.contains("text/html")) resp.body?.string() else null
                    }
                }
                else -> null
            }
        }.getOrNull() ?: return null
        if (isHtmlPayload(raw)) return null
        return raw
    }

    private fun parseAnySubtitleCues(raw: String): List<PlayerSubtitleCue> {
        val clean = raw.removePrefix("\uFEFF")
        return if (clean.contains("[Events]") && clean.contains("Dialogue:", ignoreCase = true)) {
            parseAssSsaCues(clean).ifEmpty { parseSrtOrVttCues(clean) }
        } else {
            parseSrtOrVttCues(clean)
        }
    }

    private fun parseAssSsaCues(raw: String): List<PlayerSubtitleCue> {
        val result = ArrayList<PlayerSubtitleCue>(256)
        var startIdx = 1
        var endIdx = 2
        var textIdx = 9
        for (lineRaw in raw.lineSequence()) {
            val line = lineRaw.trim()
            if (line.startsWith("Format:", ignoreCase = true)) {
                val cols = line.substringAfter(':').split(',').map { it.trim().lowercase(Locale.ENGLISH) }
                cols.indexOf("start").takeIf { it >= 0 }?.let { startIdx = it }
                cols.indexOf("end").takeIf { it >= 0 }?.let { endIdx = it }
                cols.indexOf("text").takeIf { it >= 0 }?.let { textIdx = it }
            } else if (line.startsWith("Dialogue:", ignoreCase = true)) {
                val body = line.substringAfter(':')
                val parts = body.split(',', limit = textIdx + 1)
                if (parts.size > textIdx) {
                    val startMs = parseAssTimestampMs(parts[startIdx].trim())
                    val endMs = parseAssTimestampMs(parts[endIdx].trim())
                    val text = parts[textIdx]
                        .replace(Regex("""\{[^}]*\}"""), "")
                        .replace("\\N", "\n")
                        .replace("\\n", "\n")
                        .trim()
                    if (startMs >= 0L && endMs >= startMs && text.isNotEmpty()) {
                        result.add(PlayerSubtitleCue(startMs = startMs, endMs = endMs, text = text))
                    }
                }
            }
        }
        return result
    }

    private fun parseAssTimestampMs(ts: String): Long {
        val parts = ts.split(':')
        if (parts.size != 3) return -1L
        val h = parts[0].toLongOrNull() ?: return -1L
        val m = parts[1].toLongOrNull() ?: return -1L
        val secParts = parts[2].split('.')
        val s = secParts.getOrNull(0)?.toLongOrNull() ?: return -1L
        val cs = secParts.getOrNull(1)?.padEnd(2, '0')?.take(2)?.toLongOrNull() ?: 0L
        return (h * 3600L + m * 60L + s) * 1000L + cs * 10L
    }

    private fun parseSrtOrVttCues(raw: String): List<PlayerSubtitleCue> {
        val result = ArrayList<PlayerSubtitleCue>(256)
        val blocks = raw.replace("\r\n", "\n").replace("\r", "\n").split(Regex("\n\\s*\n"))
        val timeRegex = Regex(
            """(\d{1,2}:)?(\d{2}):(\d{2})[.,](\d{3})\s*-->\s*(\d{1,2}:)?(\d{2}):(\d{2})[.,](\d{3})"""
        )
        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue
            val timeIdx = lines.indexOfFirst { timeRegex.containsMatchIn(it) }
            if (timeIdx < 0) continue
            val match = timeRegex.find(lines[timeIdx]) ?: continue
            val startMs = parseTimestampMs(
                match.groupValues[1],
                match.groupValues[2],
                match.groupValues[3],
                match.groupValues[4]
            )
            val endMs = parseTimestampMs(
                match.groupValues[5],
                match.groupValues[6],
                match.groupValues[7],
                match.groupValues[8]
            )
            val cueText = lines.drop(timeIdx + 1)
                .joinToString("\n")
                .replace(Regex("<[^>]+>"), "")
                .trim()
            if (cueText.isNotEmpty() && endMs >= startMs) {
                result.add(PlayerSubtitleCue(startMs = startMs, endMs = endMs, text = cueText))
            }
        }
        return result
    }

    private fun parseTimestampMs(hPart: String, mPart: String, sPart: String, msPart: String): Long {
        val h = hPart.trimEnd(':').toLongOrNull() ?: 0L
        val m = mPart.toLongOrNull() ?: 0L
        val s = sPart.toLongOrNull() ?: 0L
        val ms = msPart.toLongOrNull() ?: 0L
        return ((h * 3600L + m * 60L + s) * 1000L) + ms
    }

    fun stopImmediatelyForSwitch() {
        loadedSourceId = null
        attachedSubUrls = emptySet()
        ffmpegAttemptedForSource = false
        userDisabledSubtitlesForSource = false
        autoSelectedVideoSourceId = null
        autoSelectedAudioSourceId = null
        autoSelectedSubSourceId = null
        parsedCueUrl = null
        resolvedTorrentHttpUrl = null
        resolvedTorrentMimeType = null
        pendingMedia3MkvSeekTargetMs = -1L
        pendingMedia3MkvSeekStartedAtMs = 0L
        pendingInitialResumeMs = 0L
        cueParseJob?.cancel()
        bufferingDebounceJob?.cancel()
        torrentJob?.cancel()
        torrentManager.stop()
        mpvGeneration.incrementAndGet()
        stopFfmpegPlayback()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _uiState.update { st ->
            PlayerUiState(
                playbackSpeed = st.playbackSpeed,
                resizeMode = st.resizeMode,
                audioBoostFraction = st.audioBoostFraction,
                isBuffering = true,
                bufferingMessage = st.bufferingMessage
            )
        }
        syncMediaSessionState()
    }

    fun clear() {
        loadedSourceId = null
        attachedSubUrls = emptySet()
        ffmpegAttemptedForSource = false
        userDisabledSubtitlesForSource = false
        autoSelectedVideoSourceId = null
        autoSelectedAudioSourceId = null
        autoSelectedSubSourceId = null
        parsedCueUrl = null
        resolvedTorrentHttpUrl = null
        resolvedTorrentMimeType = null
        pendingMedia3MkvSeekTargetMs = -1L
        pendingMedia3MkvSeekStartedAtMs = 0L
        pendingInitialResumeMs = 0L
        cueParseJob?.cancel()
        bufferingDebounceJob?.cancel()
        torrentJob?.cancel()
        torrentManager.stop()
        abandonAudioFocus()
        mpvGeneration.incrementAndGet()
        stopFfmpegPlayback()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _uiState.value = PlayerUiState()
        applyLoudnessBoost()
        mediaSession.isActive = false
    }

    fun clearPlayerCaches() {
        clear()
        torrentManager.cleanupTempFiles()
        runCatching {
            appContext.cacheDir.listFiles()?.forEach { f ->
                val name = f.name.lowercase()
                if (name.contains("exo") || name.contains("mpv") || name.contains("media3") ||
                    name.contains("player_tmp") || name.contains("player_imported_subs") ||
                    name.contains("torrent_tmp")
                ) {
                    f.deleteRecursively()
                }
            }
        }
    }

    fun release() {
        tickerJob?.cancel()
        cueParseJob?.cancel()
        bufferingDebounceJob?.cancel()
        torrentJob?.cancel()
        torrentManager.release()
        abandonAudioFocus()
        mpvGeneration.incrementAndGet()
        engineScope.cancel()
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        loudnessSessionId = C.AUDIO_SESSION_ID_UNSET
        runCatching {
            mediaSession.isActive = false
            mediaSession.release()
        }
        if (mpvInitialized) {
            synchronized(mpvSurfaceLock) {
                ffmpegStoppingIntentional = true
                runCatching {
                    MPVLib.setPropertyBoolean("pause", true)
                    MPVLib.command(arrayOf("stop"))
                }
                MPVLib.removeObserver(mpvObserver)
                runCatching { MPVLib.setPropertyString("vo", "null") }
                runCatching { MPVLib.detachSurface() }
                activeSurface = null
            }
        }
        runCatching { mpvExecutor.shutdown() }
        exoPlayer.release()
    }

    private fun updateDebouncedBuffering(buffering: Boolean, immediate: Boolean) {
        if (!buffering || immediate) {
            bufferingDebounceJob?.cancel()
            bufferingDebounceJob = null
            if (_uiState.value.isBuffering != buffering) {
                _uiState.update { it.copy(isBuffering = buffering) }
            }
            return
        }
        if (_uiState.value.isBuffering || bufferingDebounceJob?.isActive == true) return
        bufferingDebounceJob = engineScope.launch {
            delay(180L)
            val st = _uiState.value
            if (st.errorMessage == null && (st.isPlaying || !st.isPrepared || st.backendMode == PlayerBackendMode.FFMPEG_MPV)) {
                _uiState.update { it.copy(isBuffering = true) }
            }
        }
    }

    private fun requestAudioFocus() {
        if (hasAudioFocus) return
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AndroidAudioAttributes.Builder()
                .setUsage(AndroidAudioAttributes.USAGE_MEDIA)
                .setContentType(AndroidAudioAttributes.CONTENT_TYPE_MOVIE)
                .build()
            val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
                .also { audioFocusRequest = it }
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                audioFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        hasAudioFocus = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { runCatching { audioManager.abandonAudioFocusRequest(it) } }
        } else {
            @Suppress("DEPRECATION")
            runCatching { audioManager.abandonAudioFocus(audioFocusListener) }
        }
    }

    private fun syncMediaSessionMetadata(source: PlaybackSource) {
        runCatching {
            val meta = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, source.title)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, source.episodeLabel)
                .build()
            mediaSession.setMetadata(meta)
        }
    }

    private fun syncMediaSessionState() {
        val st = _uiState.value
        val active = st.activeSource != null && st.errorMessage == null && (st.isPlaying || st.hasUserStarted)
        runCatching {
            mediaSession.isActive = active
            val pbState = when {
                st.errorMessage != null -> PlaybackState.STATE_ERROR
                st.isBuffering && st.isPlaying -> PlaybackState.STATE_BUFFERING
                st.isPlaying -> PlaybackState.STATE_PLAYING
                st.isPrepared -> PlaybackState.STATE_PAUSED
                else -> PlaybackState.STATE_STOPPED
            }
            mediaSession.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(
                        PlaybackState.ACTION_PLAY or
                            PlaybackState.ACTION_PAUSE or
                            PlaybackState.ACTION_PLAY_PAUSE or
                            PlaybackState.ACTION_SEEK_TO or
                            PlaybackState.ACTION_FAST_FORWARD or
                            PlaybackState.ACTION_REWIND
                    )
                    .setState(pbState, st.currentPositionMs, if (st.isPlaying) st.playbackSpeed else 0f)
                    .build()
            )
        }
    }

    private fun startPositionTicker() {
        tickerJob?.cancel()
        tickerJob = engineScope.launch {
            var tickCount = 0
            while (isActive) {
                if (_uiState.value.backendMode == PlayerBackendMode.MEDIA3_EXO) {
                    val dur = exoPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val buf = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                    checkOnlineMkvSeekRecovery(exoPlayer.playbackState, pos)
                    _uiState.update {
                        if (it.currentPositionMs != pos || it.durationMs != dur || it.bufferedPositionMs != buf) {
                            it.copy(currentPositionMs = pos, durationMs = dur, bufferedPositionMs = buf)
                        } else it
                    }
                } else if (mpvInitialized) {
                    val bufSec = runCatching { MPVLib.getPropertyDouble("demuxer-cache-time") }.getOrNull()
                    if (bufSec != null && bufSec >= 0.0) {
                        val bufMs = (bufSec * 1000.0).toLong()
                        _uiState.update {
                            if (it.bufferedPositionMs != bufMs) it.copy(bufferedPositionMs = bufMs) else it
                        }
                    }
                }
                tickCount++
                if (tickCount % 8 == 0) {
                    val st = _uiState.value
                    val srcId = st.activeSource?.id
                    if (!srcId.isNullOrBlank() && st.isPrepared && st.durationMs > 5_000L && st.currentPositionMs > 0L) {
                        onProgressUpdate?.invoke(srcId, st.currentPositionMs, st.durationMs)
                    }
                }
                delay(250L)
            }
        }
    }

    private fun checkOnlineMkvSeekRecovery(playbackState: Int, currentPosMs: Long) {
        val target = pendingMedia3MkvSeekTargetMs
        if (target < 0L || ffmpegAttemptedForSource || !isOnlineMkvSource()) return

        if (playbackState == Player.STATE_READY && kotlin.math.abs(currentPosMs - target) <= 4_500L) {
            pendingMedia3MkvSeekTargetMs = -1L
            return
        }

        val elapsed = System.currentTimeMillis() - pendingMedia3MkvSeekStartedAtMs
        val shouldFallback = when {
            playbackState == Player.STATE_READY &&
                elapsed > 1_400L &&
                target > 4_000L &&
                currentPosMs < target - 8_000L &&
                !exoPlayer.isCurrentMediaItemSeekable -> true
            playbackState == Player.STATE_READY &&
                elapsed > 2_200L &&
                target > 10_000L &&
                currentPosMs < target - 15_000L -> true
            playbackState == Player.STATE_BUFFERING &&
                elapsed > 5_500L &&
                kotlin.math.abs(currentPosMs - target) > 4_500L -> true
            else -> false
        }

        if (shouldFallback && MPVLib.ensureLoaded()) {
            pendingMedia3MkvSeekTargetMs = -1L
            switchToFfmpegFallback(
                reason = "mkv_seek_recovery",
                autoPlay = exoPlayer.playWhenReady || _uiState.value.hasUserStarted,
                explicitResumeMs = target
            )
        }
    }

    private fun isOnlineMkvSource(): Boolean {
        val src = _uiState.value.activeSource ?: return false
        if (src.isLocalFile) return false
        val mime = resolvedTorrentMimeType ?: src.mimeType.orEmpty()
        val url = resolvedTorrentHttpUrl ?: src.streamUrl
        val lower = url.substringBefore('?').substringBefore('#').lowercase(Locale.ENGLISH)
        return mime.contains("matroska", ignoreCase = true) ||
            mime.contains("mkv", ignoreCase = true) ||
            lower.endsWith(".mkv")
    }

    private fun isTorrentPlaybackSource(source: PlaybackSource): Boolean {
        return !source.infoHash.isNullOrBlank() ||
            source.streamUrl.trim().startsWith("magnet:", ignoreCase = true) ||
            source.typeBadge.equals("TORRENT", ignoreCase = true)
    }

    private fun syncMedia3Snapshot(playbackState: Int) {
        val dur = exoPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: _uiState.value.durationMs
        if (playbackState == Player.STATE_READY && pendingInitialResumeMs > 2_000L && dur > pendingInitialResumeMs + 3_000L) {
            val target = pendingInitialResumeMs
            pendingInitialResumeMs = 0L
            exoPlayer.seekTo(target)
        } else if (playbackState == Player.STATE_READY) {
            pendingInitialResumeMs = 0L
        }
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        checkOnlineMkvSeekRecovery(playbackState, pos)
        val buf = exoPlayer.bufferedPosition.coerceAtLeast(0L)
        val ready = playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED
        val ended = playbackState == Player.STATE_ENDED
        val rawBuffering = playbackState == Player.STATE_BUFFERING &&
            (exoPlayer.playWhenReady || !_uiState.value.isPrepared) &&
            _uiState.value.errorMessage == null
        if (rawBuffering) {
            updateDebouncedBuffering(true, immediate = !_uiState.value.isPrepared)
        } else {
            updateDebouncedBuffering(false, immediate = true)
        }
        _uiState.update {
            it.copy(
                isPrepared = ready || it.isPrepared,
                isPlaying = exoPlayer.isPlaying,
                hasEnded = ended,
                bufferingMessage = if (ready && !rawBuffering) null else it.bufferingMessage,
                durationMs = dur,
                currentPositionMs = pos,
                bufferedPositionMs = buf
            )
        }
    }

    private fun parseMedia3Tracks(tracks: Tracks) {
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

        applyPreferredTracksLocked(
            videoTracks = distinctVideo,
            audioTracks = audioList,
            subTracks = subList,
            allowSubDisable = !textDisabled && !userDisabledSubtitlesForSource
        )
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
