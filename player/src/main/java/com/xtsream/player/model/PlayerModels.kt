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
    val externalSubtitles: List<PlayerSubtitleSource> = emptyList()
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
    ZOOM("Crop"),
    RATIO_16_9("16:9"),
    RATIO_1_1("1:1"),
    RATIO_4_3("4:3");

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
    val isPrepared: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val hasUserStarted: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val resizeMode: PlayerResizeMode = PlayerResizeMode.FIT,
    val videoTracks: List<PlayerTrackOption> = emptyList(),
    val selectedVideoTrackId: String? = null,
    val audioTracks: List<PlayerTrackOption> = emptyList(),
    val selectedAudioTrackId: String? = null,
    val subtitleTracks: List<PlayerTrackOption> = emptyList(),
    val selectedSubtitleTrackId: String? = null,
    val subtitlesEnabled: Boolean = true,
    val errorMessage: String? = null,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0
)
