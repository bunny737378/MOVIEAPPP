package wot.kairo.player.ffmpeg

import `is`.xyz.mpv.MPVLib
import wot.kairo.player.model.PlayerChapterEntry
import java.util.concurrent.atomic.AtomicLong

object FfmpegRemuxer {

    data class ProbeResult(
        val durationMs: Long,
        val bitrateBps: Long
    ) {
        fun estimatedSizeBytes(): Long {
            if (durationMs <= 0L || bitrateBps <= 0L) return 0L
            return (bitrateBps / 8L) * (durationMs / 1000L)
        }
    }

    fun interface ProgressCallback {
        fun onProgress(fraction: Float, bytesWritten: Long, positionMs: Long)
    }

    private val jobIdCounter = AtomicLong(1000L)

    fun nextJobId(): Long = jobIdCounter.incrementAndGet()

    fun probeMedia(
        url: String,
        headers: Map<String, String> = emptyMap()
    ): ProbeResult? {
        if (!MPVLib.ensureLoaded()) return null
        val arr = nativeProbe(url, formatHeaders(headers)) ?: return null
        if (arr.size < 2) return null
        return ProbeResult(
            durationMs = arr[0].coerceAtLeast(0L),
            bitrateBps = arr[1].coerceAtLeast(0L)
        )
    }

    fun probeChapters(
        url: String,
        headers: Map<String, String> = emptyMap()
    ): List<PlayerChapterEntry> {
        if (!MPVLib.ensureLoaded()) return emptyList()
        val lines = nativeProbeChapters(url, formatHeaders(headers)) ?: return emptyList()
        return lines.mapIndexedNotNull { idx, raw ->
            val parts = raw.split('\t', limit = 3)
            if (parts.size < 2) return@mapIndexedNotNull null
            val startMs = parts[0].toLongOrNull() ?: return@mapIndexedNotNull null
            val endMs = parts[1].toLongOrNull() ?: startMs
            val title = parts.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() } ?: "Chapter ${idx + 1}"
            PlayerChapterEntry(
                title = title,
                startMs = startMs.coerceAtLeast(0L),
                endMs = endMs.coerceAtLeast(startMs.coerceAtLeast(0L))
            )
        }
    }

    fun remux(
        jobId: Long,
        videoUrl: String,
        audioUrl: String = "",
        externalSubtitlePaths: List<String> = emptyList(),
        externalSubtitleLanguages: List<String> = emptyList(),
        headers: Map<String, String> = emptyMap(),
        outputPath: String,
        onProgress: ((fraction: Float, bytesWritten: Long, positionMs: Long) -> Unit)? = null
    ): Int {
        if (!MPVLib.ensureLoaded()) return -1
        val cb = onProgress?.let { listener ->
            ProgressCallback { fraction, bytesWritten, positionMs ->
                listener(fraction, bytesWritten, positionMs)
            }
        }
        return nativeRemux(
            jobId = jobId,
            videoUrl = videoUrl,
            audioUrl = audioUrl,
            subPaths = externalSubtitlePaths.toTypedArray(),
            subLangs = externalSubtitleLanguages.toTypedArray(),
            headers = formatHeaders(headers),
            outputPath = outputPath,
            callback = cb
        )
    }

    fun cancel(jobId: Long) {
        if (jobId <= 0L) return
        if (!MPVLib.ensureLoaded()) return
        nativeCancel(jobId)
    }

    private fun formatHeaders(headers: Map<String, String>): String {
        if (headers.isEmpty()) return ""
        return headers.entries
            .filter { (k, v) -> k.isNotBlank() && v.isNotBlank() }
            .joinToString("\r\n") { (k, v) -> "${k.trim()}: ${v.trim()}" }
    }

    private external fun nativeProbe(url: String, headers: String): LongArray?

    private external fun nativeProbeChapters(url: String, headers: String): Array<String>?

    private external fun nativeRemux(
        jobId: Long,
        videoUrl: String,
        audioUrl: String,
        subPaths: Array<String>,
        subLangs: Array<String>,
        headers: String,
        outputPath: String,
        callback: ProgressCallback?
    ): Int

    private external fun nativeCancel(jobId: Long)
}
