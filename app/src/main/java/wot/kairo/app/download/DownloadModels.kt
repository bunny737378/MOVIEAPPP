package wot.kairo.app.download

import android.net.Uri
import wot.kairo.player.model.PlaybackSource
import wot.kairo.player.model.PlayerSubtitleSource
import kotlinx.serialization.Serializable
import java.io.File

@Serializable
enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED
}

@Serializable
data class PendingSubtitleSpec(
    val id: String,
    val label: String,
    val language: String,
    val url: String,
    val mimeType: String? = null,
    val headers: Map<String, String> = emptyMap()
)

@Serializable
data class DownloadedSubtitle(
    val id: String,
    val label: String,
    val language: String,
    val localPath: String,
    val mimeType: String? = null
)

@Serializable
data class DownloadItem(
    val id: String,
    val mediaKey: String,
    val title: String,
    val episodeLabel: String? = null,
    val posterUrl: String? = null,
    val serverName: String,
    val sourceUrl: String,
    val mediaPlaylistUrl: String,
    val audioPlaylistUrl: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val mimeType: String? = null,
    val isHls: Boolean = false,
    val isDash: Boolean = false,
    val qualityLabel: String = "Auto",
    val audioLabel: String? = null,
    val pendingSubtitles: List<PendingSubtitleSpec> = emptyList(),
    val subtitles: List<DownloadedSubtitle> = emptyList(),
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val completedSegments: Int = 0,
    val totalSegments: Int = 0,
    val speedBytesPerSec: Long = 0L,
    val localMediaPath: String = "",
    val directoryPath: String = "",
    val errorMessage: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val seriesKey: String? = null,
    val seriesTitle: String? = null,
    val seriesPosterUrl: String? = null,
    val episodeNumber: Int? = null,
    val episodeScore: String? = null,
    val hasSub: Boolean = false,
    val hasDub: Boolean = false,
    val runtimeMinutes: Int? = null,
    val releaseDate: String? = null,
    val durationMs: Long = 0L,
    val mediaType: String? = null,
    val apiKey: String = "",
    val apiName: String = "",
    val localPosterPath: String? = null
) {
    fun resolvedPosterModel(): String? {
        val local = localPosterPath?.takeIf { it.isNotBlank() && File(it).let { f -> f.exists() && f.length() > 32L } }
        return local ?: posterUrl ?: seriesPosterUrl
    }

    fun toPlaybackSource(): PlaybackSource {
        val mediaFile = File(localMediaPath)
        val fileUri = Uri.fromFile(mediaFile).toString()
        val lowerPath = localMediaPath.lowercase()
        val resolvedMime = when {
            isHls || lowerPath.endsWith(".m3u8") -> "application/x-mpegURL"
            isDash || lowerPath.endsWith(".mpd") -> "application/dash+xml"
            !mimeType.isNullOrBlank() -> mimeType
            lowerPath.endsWith(".mkv") -> "video/x-matroska"
            lowerPath.endsWith(".webm") -> "video/webm"
            lowerPath.endsWith(".mp4") || lowerPath.endsWith(".m4v") -> "video/mp4"
            else -> null
        }
        val extSubs = subtitles.mapNotNull { sub ->
            val f = File(sub.localPath)
            if (!f.exists() || f.length() == 0L) null
            else PlayerSubtitleSource(
                id = sub.id,
                label = sub.label,
                language = sub.language,
                url = Uri.fromFile(f).toString(),
                mimeType = sub.mimeType
            )
        }
        val isProgressive = status != DownloadStatus.COMPLETED &&
            localMediaPath.isNotBlank() &&
            mediaFile.exists() &&
            mediaFile.length() > 0L
        return PlaybackSource(
            id = "offline::$id",
            title = seriesTitle?.takeIf { it.isNotBlank() } ?: title,
            episodeLabel = episodeLabel ?: "Offline",
            streamUrl = fileUri,
            mimeType = resolvedMime,
            qualityLabel = qualityLabel,
            audioTag = audioLabel,
            typeBadge = if (isProgressive) "DOWNLOADING" else "OFFLINE",
            externalSubtitles = extSubs,
            isLocalFile = true,
            mediaType = mediaType
        )
    }
}

data class HlsVideoVariant(
    val id: String,
    val label: String,
    val detail: String? = null,
    val bandwidth: Long = 0L,
    val url: String,
    val audioGroupId: String? = null,
    val subtitlesGroupId: String? = null
)

data class HlsAudioOption(
    val id: String,
    val label: String,
    val language: String? = null,
    val groupId: String = "",
    val url: String? = null,
    val isDefault: Boolean = false
)

data class HlsSubtitleOption(
    val id: String,
    val label: String,
    val language: String,
    val url: String,
    val mimeType: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val fromPlaylist: Boolean = false
)

data class StreamInspectionResult(
    val isHls: Boolean,
    val isDash: Boolean = false,
    val resolvedUrl: String,
    val videoVariants: List<HlsVideoVariant>,
    val audioOptions: List<HlsAudioOption>,
    val subtitleOptions: List<HlsSubtitleOption>,
    val contentLengthBytes: Long = -1L,
    val errorMessage: String? = null
)
