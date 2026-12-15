package com.xtsream.player.engine

import android.content.Context
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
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
import com.xtsream.player.model.PlaybackSource
import com.xtsream.player.model.PlayerBackendMode
import com.xtsream.player.model.PlayerResizeMode
import com.xtsream.player.model.PlayerSubtitleCue
import com.xtsream.player.model.PlayerSubtitleSource
import com.xtsream.player.model.PlayerTrackOption
import com.xtsream.player.model.PlayerUiState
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
    private var userDisabledSubtitlesForSource: Boolean = false
    private var autoSelectedSubSourceId: String? = null
    private var parsedCueUrl: String? = null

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

    private var ffmpegPendingResumeMs: Long = 0L
    private var ffmpegPendingPlay: Boolean = false
    private var ffmpegAddedSubUrls = mutableSetOf<String>()
    private var ffmpegAttemptedForSource = false

    private val mpvObserver = object : MPVLib.EventObserver {
        override fun eventProperty(property: String) {
            if (_uiState.value.backendMode != PlayerBackendMode.FFMPEG_MPV) return
            if (property == "track-list") {
                engineScope.launch { refreshFfmpegTracks() }
            }
        }

        override fun eventProperty(property: String, value: Boolean) {
            if (_uiState.value.backendMode != PlayerBackendMode.FFMPEG_MPV) return
            engineScope.launch {
                when (property) {
                    "pause" -> _uiState.update { it.copy(isPlaying = !value) }
                    "paused-for-cache" -> _uiState.update { it.copy(isBuffering = value) }
                    "eof-reached" -> if (value && !ffmpegStoppingIntentional) {
                        _uiState.update { it.copy(isPlaying = false, isBuffering = false, hasEnded = true) }
                    }
                }
            }
        }

        override fun eventProperty(property: String, value: Double) {
            if (_uiState.value.backendMode != PlayerBackendMode.FFMPEG_MPV) return
            engineScope.launch {
                val ms = (value * 1000.0).toLong().coerceAtLeast(0L)
                when (property) {
                    "time-pos" -> _uiState.update { st ->
                        st.copy(
                            currentPositionMs = ms,
                            hasEnded = st.durationMs > 0L && ms >= st.durationMs - 400L && !st.isPlaying
                        )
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
                                runCatching {
                                    MPVLib.setPropertyDouble("time-pos", ffmpegPendingResumeMs / 1000.0)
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
                        _uiState.update {
                            it.copy(
                                isPrepared = true,
                                isBuffering = false,
                                isPlaying = ffmpegPendingPlay,
                                hasUserStarted = it.hasUserStarted || ffmpegPendingPlay,
                                errorMessage = null
                            )
                        }
                        refreshFfmpegTracks()
                    }

                    MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                        val dw = runCatching {
                            MPVLib.getPropertyInt("video-out-params/dw") ?: MPVLib.getPropertyInt("width") ?: 0
                        }.getOrDefault(0)
                        val dh = runCatching {
                            MPVLib.getPropertyInt("video-out-params/dh") ?: MPVLib.getPropertyInt("height") ?: 0
                        }.getOrDefault(0)
                        _uiState.update {
                            it.copy(
                                isPrepared = true,
                                isBuffering = false,
                                hasEnded = false,
                                videoWidth = if (dw > 0) dw else it.videoWidth,
                                videoHeight = if (dh > 0) dh else it.videoHeight
                            )
                        }
                    }

                    MPVLib.MpvEvent.MPV_EVENT_END_FILE -> {
                        if (!ffmpegStoppingIntentional) {
                            val eof = runCatching { MPVLib.getPropertyBoolean("eof-reached") == true }
                                .getOrDefault(false)
                            if (eof) {
                                _uiState.update {
                                    it.copy(isPlaying = false, isBuffering = false, hasEnded = true)
                                }
                            } else {
                                _uiState.update {
                                    it.copy(
                                        isPlaying = false,
                                        isBuffering = false,
                                        errorMessage = "Unable to decode video stream. Try another server or Retry."
                                    )
                                }
                            }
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
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        exoPlayer.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (_uiState.value.backendMode != PlayerBackendMode.MEDIA3_EXO) return
                syncMedia3Snapshot(playbackState)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (_uiState.value.backendMode != PlayerBackendMode.MEDIA3_EXO) return
                _uiState.update {
                    it.copy(
                        isPlaying = isPlaying,
                        isBuffering = exoPlayer.playbackState == Player.STATE_BUFFERING && it.errorMessage == null
                    )
                }
                syncMedia3Snapshot(exoPlayer.playbackState)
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

            override fun onPlayerError(error: PlaybackException) {
                if (_uiState.value.backendMode != PlayerBackendMode.MEDIA3_EXO) return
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
        autoSelectedSubSourceId = null
        parsedCueUrl = null
        cueParseJob?.cancel()
        mpvGeneration.incrementAndGet()
        stopFfmpegPlayback()

        val unsupportedMessage = validatePlayableUrl(cleanUrl, source.typeBadge)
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
                    errorMessage = unsupportedMessage
                )
            }
            return
        }

        dynamicHeadersRef.set(source.headers)
        val mergedSubs = source.externalSubtitles.distinctBy { it.url.trim() }
        attachedSubUrls = mergedSubs.map { it.url.trim() }.toSet()

        val mediaItem = buildMediaItem(source.copy(externalSubtitles = mergedSubs))
        val autoplay = source.isLocalFile

        exoPlayer.playWhenReady = autoplay
        exoPlayer.setPlaybackSpeed(_uiState.value.playbackSpeed)
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.prepare()

        _uiState.update {
            it.copy(
                activeSource = source.copy(externalSubtitles = mergedSubs),
                backendMode = PlayerBackendMode.MEDIA3_EXO,
                isPrepared = false,
                isPlaying = false,
                isBuffering = true,
                hasUserStarted = autoplay,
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
                errorMessage = null
            )
        }
        refreshCueTimelineForSelectedSubtitle()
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
                    MPVLib.setOptionString("sub-color", "0/0/0/0")
                    MPVLib.setOptionString("sub-border-color", "0/0/0/0")
                    MPVLib.setOptionString("sub-back-color", "0/0/0/0")
                    MPVLib.setOptionString("volume-max", "200")
                    MPVLib.init()
                    MPVLib.observeProperty("track-list", MPVLib.MpvFormat.MPV_FORMAT_NONE)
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

    private fun switchToFfmpegFallback(reason: String, autoPlay: Boolean) {
        val source = _uiState.value.activeSource ?: return
        if (ffmpegAttemptedForSource) return
        ffmpegAttemptedForSource = true

        val resumeMs = exoPlayer.currentPosition.takeIf { it > 0L } ?: _uiState.value.currentPositionMs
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
            val currentSid = _uiState.value.selectedSubtitleTrackId
            if (currentSid == null &&
                !userDisabledSubtitlesForSource &&
                subList.isNotEmpty() &&
                autoSelectedSubSourceId != loadedSourceId
            ) {
                autoSelectedSubSourceId = loadedSourceId
                val preferred = pickDefaultSubtitleTrack(subList)
                if (preferred != null) {
                    selectSubtitleTrack(preferred.id)
                }
            }
        }
    }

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
        _uiState.update { it.copy(activeSource = updatedSource) }

        if (_uiState.value.backendMode == PlayerBackendMode.FFMPEG_MPV) {
            engineScope.launch(mpvDispatcher) {
                attachFfmpegExternalSubtitlesLocked(combined)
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

    fun startPlayback() {
        val current = _uiState.value
        if (current.errorMessage != null) {
            retry()
            return
        }
        _uiState.update { it.copy(hasUserStarted = true, hasEnded = false) }
        if (current.backendMode == PlayerBackendMode.FFMPEG_MPV) {
            ffmpegPendingPlay = true
            runCatching { MPVLib.setPropertyBoolean("pause", false) }
            _uiState.update { it.copy(isPlaying = true) }
            return
        }
        if (exoPlayer.playbackState == Player.STATE_IDLE && current.activeSource != null) {
            exoPlayer.prepare()
        }
        exoPlayer.playWhenReady = true
        exoPlayer.play()
    }

    fun togglePlayPause() {
        val st = _uiState.value
        if (!st.hasUserStarted) {
            startPlayback()
            return
        }
        if (st.backendMode == PlayerBackendMode.FFMPEG_MPV) {
            if (st.hasEnded) {
                runCatching {
                    MPVLib.setPropertyDouble("time-pos", 0.0)
                    MPVLib.setPropertyBoolean("pause", false)
                }
                _uiState.update { it.copy(isPlaying = true, hasEnded = false, currentPositionMs = 0L) }
                return
            }
            val nextPause = st.isPlaying
            runCatching { MPVLib.setPropertyBoolean("pause", nextPause) }
            _uiState.update { it.copy(isPlaying = !nextPause) }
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
        if (_uiState.value.backendMode == PlayerBackendMode.FFMPEG_MPV) {
            ffmpegPendingPlay = false
            if (mpvInitialized) {
                runCatching { MPVLib.setPropertyBoolean("pause", true) }
            }
            _uiState.update { it.copy(isPlaying = false) }
        } else {
            exoPlayer.pause()
        }
    }

    fun playIfPrepared() {
        val st = _uiState.value
        if (!st.hasUserStarted) return
        if (st.backendMode == PlayerBackendMode.FFMPEG_MPV) {
            ffmpegPendingPlay = true
            if (mpvInitialized) {
                runCatching { MPVLib.setPropertyBoolean("pause", false) }
            }
            _uiState.update { it.copy(isPlaying = true) }
        } else {
            exoPlayer.playWhenReady = true
            exoPlayer.play()
        }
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
        val st = _uiState.value
        if (st.backendMode == PlayerBackendMode.FFMPEG_MPV) {
            val dur = st.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
            val target = positionMs.coerceIn(0L, dur)
            runCatching { MPVLib.setPropertyDouble("time-pos", target / 1000.0) }
            _uiState.update { it.copy(currentPositionMs = target, hasEnded = false) }
            return
        }
        val duration = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = positionMs.coerceIn(0L, duration)
        exoPlayer.seekTo(target)
        _uiState.update { it.copy(currentPositionMs = target, hasEnded = false) }
    }

    fun seekBy(deltaMs: Long) {
        val st = _uiState.value
        val cur = if (st.backendMode == PlayerBackendMode.FFMPEG_MPV) st.currentPositionMs else exoPlayer.currentPosition
        seekTo(cur + deltaMs)
    }

    fun setPlaybackSpeed(speed: Float) {
        val safeSpeed = speed.coerceIn(0.25f, 3.0f)
        if (_uiState.value.backendMode == PlayerBackendMode.FFMPEG_MPV && mpvInitialized) {
            runCatching { MPVLib.setPropertyDouble("speed", safeSpeed.toDouble()) }
        } else {
            exoPlayer.setPlaybackSpeed(safeSpeed)
        }
        _uiState.update { it.copy(playbackSpeed = safeSpeed) }
    }

    fun setSubtitleDelayMs(delayMs: Long) {
        val clamped = delayMs.coerceIn(-120_000L, 120_000L)
        if (_uiState.value.backendMode == PlayerBackendMode.FFMPEG_MPV && mpvInitialized) {
            runCatching { MPVLib.setPropertyDouble("sub-delay", clamped / 1000.0) }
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
        val supported = tracks.filter { it.isSupported }.ifEmpty { tracks }
        return supported.firstOrNull { opt ->
            val lang = opt.language?.lowercase(Locale.ENGLISH).orEmpty()
            val lbl = opt.label.lowercase(Locale.ENGLISH)
            lang == "en" || lang == "eng" || lang.startsWith("en-") || lang.startsWith("en_") ||
                lbl.contains("english")
        } ?: supported.firstOrNull()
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
            runCatching { MPVLib.setPropertyInt("aid", opt.trackIndex) }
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
                runCatching { MPVLib.setPropertyString("sid", "no") }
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
                runCatching { MPVLib.setPropertyInt("sid", opt.trackIndex) }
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
            val cues = parseSrtOrVttCues(rawText)
            if (cues.isNotEmpty()) {
                parsedCueUrl = matchedExt.url
                withContext(Dispatchers.Main.immediate) {
                    _uiState.update { it.copy(subtitleCues = cues) }
                }
            }
        }
    }

    private fun loadSubtitleRawText(sub: PlayerSubtitleSource): String? {
        val u = sub.url.trim()
        return runCatching {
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
                        if (resp.isSuccessful) resp.body?.string() else null
                    }
                }
                else -> null
            }
        }.getOrNull()
    }

    private fun parseSrtOrVttCues(raw: String): List<PlayerSubtitleCue> {
        val result = ArrayList<PlayerSubtitleCue>(256)
        val blocks = raw.replace("\r\n", "\n").replace("\r", "\n").split("\n\n")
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
        autoSelectedSubSourceId = null
        parsedCueUrl = null
        cueParseJob?.cancel()
        mpvGeneration.incrementAndGet()
        stopFfmpegPlayback()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _uiState.update { st ->
            PlayerUiState(
                playbackSpeed = st.playbackSpeed,
                resizeMode = st.resizeMode,
                audioBoostFraction = st.audioBoostFraction,
                isBuffering = true
            )
        }
    }

    fun clear() {
        loadedSourceId = null
        attachedSubUrls = emptySet()
        ffmpegAttemptedForSource = false
        userDisabledSubtitlesForSource = false
        autoSelectedSubSourceId = null
        parsedCueUrl = null
        cueParseJob?.cancel()
        mpvGeneration.incrementAndGet()
        stopFfmpegPlayback()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _uiState.value = PlayerUiState()
        applyLoudnessBoost()
    }

    fun clearPlayerCaches() {
        clear()
        runCatching {
            appContext.cacheDir.listFiles()?.forEach { f ->
                val name = f.name.lowercase()
                if (name.contains("exo") || name.contains("mpv") || name.contains("media3") || name.contains("player_tmp")) {
                    f.deleteRecursively()
                }
            }
        }
    }

    fun release() {
        tickerJob?.cancel()
        cueParseJob?.cancel()
        mpvGeneration.incrementAndGet()
        engineScope.cancel()
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        loudnessSessionId = C.AUDIO_SESSION_ID_UNSET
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

    private fun startPositionTicker() {
        tickerJob?.cancel()
        tickerJob = engineScope.launch {
            while (isActive) {
                if (_uiState.value.backendMode == PlayerBackendMode.MEDIA3_EXO) {
                    val dur = exoPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val buf = exoPlayer.bufferedPosition.coerceAtLeast(0L)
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
                delay(250L)
            }
        }
    }

    private fun syncMedia3Snapshot(playbackState: Int) {
        val dur = exoPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: _uiState.value.durationMs
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val buf = exoPlayer.bufferedPosition.coerceAtLeast(0L)
        val ready = playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED
        val ended = playbackState == Player.STATE_ENDED
        val buffering = playbackState == Player.STATE_BUFFERING
        _uiState.update {
            it.copy(
                isPrepared = ready || it.isPrepared,
                isPlaying = exoPlayer.isPlaying,
                hasEnded = ended,
                isBuffering = buffering && it.errorMessage == null,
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

        if (!textDisabled &&
            selectedSubId == null &&
            !userDisabledSubtitlesForSource &&
            subList.isNotEmpty() &&
            autoSelectedSubSourceId != loadedSourceId
        ) {
            autoSelectedSubSourceId = loadedSourceId
            val preferred = pickDefaultSubtitleTrack(subList)
            if (preferred != null) {
                selectSubtitleTrack(preferred.id)
            }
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
