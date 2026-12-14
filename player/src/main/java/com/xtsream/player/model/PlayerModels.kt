package com.xtsream.player.model

data class PlayerSubtitleSource(
    val id: String,
    val label: String,
    val language: String,
    val url: String,
    val mimeType: String? = null,
    val headers: Map<String, String> = emptyMap()
)

data class PlaybackSource(
    val id: String,
    val title: String,
    val episodeLabel: String,
    val streamUrl: String,
    val headers: Map<String, String> = emptyMap(),
    val mimeType: String? = null,
    val qualityLabel: String = "",
    val audioTag: String? = null,
    val typeBadge: String = "",
    val externalSubtitles: List<PlayerSubtitleSource> = emptyList(),
    val isLocalFile: Boolean = false
)

enum class PlayerBackendMode(val label: String) {
    MEDIA3_EXO("MediaCodec"),
    FFMPEG_MPV("FFmpeg")
}

data class PlayerSubtitleStyle(
    val fontSizeSp: Float = 17f,
    val textColorArgb: Long = 0xFFFFFFFFL,
    val backgroundColorArgb: Long = 0xFF0C0C10L,
    val backgroundAlpha: Float = 0.45f,
    val bold: Boolean = false,
    val edgeShadow: Boolean = true,
    val bottomPaddingDp: Float = 18f,
    val landscapeBottomDp: Float = 20f,
    val landscapeHorizontalOffsetDp: Float = 0f,
    val portraitBottomDp: Float = 14f,
    val portraitHorizontalOffsetDp: Float = 0f
)

data class PlayerTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val id: String,
    val label: String,
    val language: String? = null,
    val detail: String? = null,
    val sortRank: Int = 0,
    val isSelected: Boolean = false,
    val isSupported: Boolean = true
)

enum class PlayerResizeMode(val label: String) {
    FIT("Fit"),
    FILL("Fill"),
    ZOOM("Crop");

    fun next(): PlayerResizeMode {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

data class PlayerEpisodeEntry(
    val key: String,
    val number: Int?,
    val season: Int?,
    val title: String,
    val subtitle: String? = null,
    val thumbnailUrl: String? = null,
    val thumbnailHeaders: Map<String, String> = emptyMap(),
    val score: String? = null,
    val hasSub: Boolean = false,
    val hasDub: Boolean = false,
    val isPlaying: Boolean = false
)

data class PlayerServerEntry(
    val id: String,
    val name: String,
    val qualityLabel: String,
    val typeBadge: String,
    val audioTag: String? = null,
    val subtitleCount: Int = 0,
    val extraInfo: String? = null,
    val isSelected: Boolean = false
)

data class PlayerUiState(
    val activeSource: PlaybackSource? = null,
    val backendMode: PlayerBackendMode = PlayerBackendMode.MEDIA3_EXO,
    val isPrepared: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val hasUserStarted: Boolean = false,
    val hasEnded: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val audioBoostFraction: Float = 0f,
    val resizeMode: PlayerResizeMode = PlayerResizeMode.FIT,
    val videoTracks: List<PlayerTrackOption> = emptyList(),
    val selectedVideoTrackId: String? = null,
    val audioTracks: List<PlayerTrackOption> = emptyList(),
    val selectedAudioTrackId: String? = null,
    val subtitleTracks: List<PlayerTrackOption> = emptyList(),
    val selectedSubtitleTrackId: String? = null,
    val subtitlesEnabled: Boolean = true,
    val activeFfmpegSubText: String = "",
    val errorMessage: String? = null,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0
)
