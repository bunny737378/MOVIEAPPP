package com.xtsream.app.download

import com.xtsream.provider.data.StreamServerItem
import com.xtsream.provider.data.SubtitleTrackItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.Locale

data class HlsSegment(
    val index: Int,
    val url: String,
    val durationSec: Double,
    val titleLine: String,
    val keyMethod: String? = null,
    val keyUrl: String? = null,
    val keyIv: String? = null,
    val initMapUrl: String? = null,
    val byteRange: String? = null,
    val isDiscontinuity: Boolean = false
)

data class ParsedHlsMediaPlaylist(
    val baseUrl: String,
    val targetDuration: Int,
    val version: Int,
    val mediaSequence: Long,
    val segments: List<HlsSegment>,
    val totalDurationMs: Long = 0L
)

private data class StreamProbeResult(
    val isPlaylist: Boolean,
    val playlistText: String?,
    val finalUrl: String,
    val contentLength: Long
)

object HlsPlaylistParser {

    suspend fun inspectStream(
        client: OkHttpClient,
        server: StreamServerItem,
        extraSubtitles: List<SubtitleTrackItem>
    ): StreamInspectionResult = withContext(Dispatchers.IO) {
        val mergedExternalSubs = (server.subtitles + extraSubtitles)
            .filter { it.url.isNotBlank() }
            .distinctBy { it.url.trim() }
            .mapIndexed { idx, sub ->
                HlsSubtitleOption(
                    id = sub.id.ifBlank { "ext_sub_$idx" },
                    label = sub.label.ifBlank { "Subtitle ${idx + 1}" },
                    language = sub.language.ifBlank { "und" },
                    url = sub.url,
                    mimeType = sub.mimeType,
                    headers = sub.headers.ifEmpty { server.headers },
                    fromPlaylist = false
                )
            }

        val url = server.url.trim()
        val obviousProgressiveExt = Regex("\\.(mp4|mkv|webm|avi|mov)(\\?.*)?$", RegexOption.IGNORE_CASE)
            .containsMatchIn(url) &&
            !url.contains(".m3u8", ignoreCase = true) &&
            server.mimeType?.contains("mpegurl", ignoreCase = true) != true &&
            !server.typeBadge.equals("HLS", ignoreCase = true)

        val probe = if (obviousProgressiveExt) {
            val len = probeContentLength(client, url, server.headers)
            StreamProbeResult(
                isPlaylist = false,
                playlistText = null,
                finalUrl = url,
                contentLength = len
            )
        } else {
            probeStreamAndMaybeFetchPlaylist(client, url, server.headers)
        }

        val playlistText = probe.playlistText.orEmpty()
        val finalUrl = probe.finalUrl

        if (!probe.isPlaylist || !playlistText.contains("#EXTM3U", ignoreCase = true)) {
            val len = if (probe.contentLength > 0L) probe.contentLength else probeContentLength(client, finalUrl, server.headers)
            val fallbackLabel = server.qualityLabel.ifBlank { "Original" }
            val fallbackAudio = server.audioTag?.takeIf { it.isNotBlank() } ?: "Default Audio"
            return@withContext StreamInspectionResult(
                isHls = false,
                resolvedUrl = finalUrl,
                videoVariants = listOf(
                    HlsVideoVariant(
                        id = "direct",
                        label = fallbackLabel,
                        detail = formatByteEstimate(len),
                        bandwidth = 0L,
                        url = finalUrl
                    )
                ),
                audioOptions = listOf(
                    HlsAudioOption(
                        id = "default_audio",
                        label = fallbackAudio,
                        url = null,
                        isDefault = true
                    )
                ),
                subtitleOptions = mergedExternalSubs,
                contentLengthBytes = len
            )
        }

        if (!playlistText.contains("#EXT-X-STREAM-INF", ignoreCase = true)) {
            // Single media playlist (no master variants)
            val parsedMedia = parseMediaPlaylist(playlistText, finalUrl)
            val estLabel = server.qualityLabel.ifBlank { "Original" }
            val segDetail = if (parsedMedia.segments.isNotEmpty()) "${parsedMedia.segments.size} segments" else null
            return@withContext StreamInspectionResult(
                isHls = true,
                resolvedUrl = finalUrl,
                videoVariants = listOf(
                    HlsVideoVariant(
                        id = "single_hls",
                        label = estLabel,
                        detail = segDetail,
                        url = finalUrl
                    )
                ),
                audioOptions = listOf(
                    HlsAudioOption(
                        id = "muxed_audio",
                        label = server.audioTag?.takeIf { it.isNotBlank() } ?: "Default (Muxed)",
                        isDefault = true
                    )
                ),
                subtitleOptions = mergedExternalSubs
            )
        }

        // Master playlist parsing
        val audioOptions = mutableListOf<HlsAudioOption>()
        val hlsSubs = mutableListOf<HlsSubtitleOption>()
        val videoVariants = mutableListOf<HlsVideoVariant>()

        val lines = playlistText.lines()
        var idx = 0
        while (idx < lines.size) {
            val line = lines[idx].trim()
            if (line.startsWith("#EXT-X-MEDIA:", ignoreCase = true)) {
                val attrs = parseAttributes(line.substringAfter(':'))
                val type = attrs["TYPE"]?.uppercase(Locale.US)
                val groupId = attrs["GROUP-ID"].orEmpty()
                val name = attrs["NAME"]?.takeIf { it.isNotBlank() }
                    ?: attrs["LANGUAGE"]?.uppercase(Locale.US)
                    ?: "Track"
                val lang = attrs["LANGUAGE"]
                val rawUri = attrs["URI"]
                val resolvedUri = rawUri?.takeIf { it.isNotBlank() }?.let { resolveUrl(finalUrl, it) }
                val isDef = attrs["DEFAULT"].equals("YES", ignoreCase = true)

                when (type) {
                    "AUDIO" -> {
                        audioOptions.add(
                            HlsAudioOption(
                                id = "hls_aud_${audioOptions.size}_${groupId}_$name",
                                label = buildString {
                                    append(name)
                                    if (!lang.isNullOrBlank() && !name.contains(lang, ignoreCase = true)) {
                                        append(" (${lang.uppercase(Locale.US)})")
                                    }
                                },
                                language = lang,
                                groupId = groupId,
                                url = resolvedUri,
                                isDefault = isDef
                            )
                        )
                    }
                    "SUBTITLES" -> {
                        if (resolvedUri != null) {
                            hlsSubs.add(
                                HlsSubtitleOption(
                                    id = "hls_sub_${hlsSubs.size}_${groupId}_$name",
                                    label = name,
                                    language = lang ?: "und",
                                    url = resolvedUri,
                                    mimeType = "text/vtt",
                                    headers = server.headers,
                                    fromPlaylist = true
                                )
                            )
                        }
                    }
                }
            } else if (line.startsWith("#EXT-X-STREAM-INF:", ignoreCase = true)) {
                val attrs = parseAttributes(line.substringAfter(':'))
                var nextUrlLine: String? = null
                var j = idx + 1
                while (j < lines.size) {
                    val candidate = lines[j].trim()
                    if (candidate.isNotEmpty() && !candidate.startsWith("#")) {
                        nextUrlLine = candidate
                        idx = j
                        break
                    }
                    j++
                }
                if (!nextUrlLine.isNullOrBlank()) {
                    val variantUrl = resolveUrl(finalUrl, nextUrlLine)
                    val bw = attrs["BANDWIDTH"]?.toLongOrNull()
                        ?: attrs["AVERAGE-BANDWIDTH"]?.toLongOrNull()
                        ?: 0L
                    val resolution = attrs["RESOLUTION"]
                    val attrName = attrs["NAME"]?.takeIf { it.isNotBlank() }
                    val height = resolution?.substringAfter('x')?.toIntOrNull()
                    val label = when {
                        height != null && height >= 2100 -> "4K (${height}p)"
                        height != null -> "${height}p"
                        attrName != null -> attrName
                        bw > 0L -> "${(bw / 1000L)} kbps"
                        else -> "Variant ${videoVariants.size + 1}"
                    }
                    val detailParts = buildList {
                        if (!resolution.isNullOrBlank()) add(resolution)
                        if (bw > 0L) {
                            val mbps = String.format(Locale.US, "%.1f Mbps", bw / 1_000_000.0)
                            add(mbps)
                        }
                    }
                    videoVariants.add(
                        HlsVideoVariant(
                            id = "hls_vid_${videoVariants.size}",
                            label = label,
                            detail = detailParts.joinToString(" · ").takeIf { it.isNotBlank() },
                            bandwidth = bw,
                            url = variantUrl,
                            audioGroupId = attrs["AUDIO"],
                            subtitlesGroupId = attrs["SUBTITLES"]
                        )
                    )
                }
            }
            idx++
        }

        val sortedVariants = videoVariants
            .distinctBy { it.url }
            .sortedByDescending {
                val h = it.detail?.substringBefore('x')?.let { _ -> it.label }
                val resH = Regex("(\\d{3,4})p").find(h ?: "")?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                resH * 100_000_000L + it.bandwidth
            }
            .ifEmpty {
                listOf(
                    HlsVideoVariant(
                        id = "hls_fallback",
                        label = server.qualityLabel.ifBlank { "Auto" },
                        url = finalUrl
                    )
                )
            }

        val dedupAudio = audioOptions.distinctBy { "${it.label}_${it.url}" }.ifEmpty {
            listOf(
                HlsAudioOption(
                    id = "muxed_audio",
                    label = server.audioTag?.takeIf { it.isNotBlank() } ?: "Default (Muxed)",
                    isDefault = true
                )
            )
        }

        val allSubs = (hlsSubs + mergedExternalSubs).distinctBy { it.url.trim() }

        StreamInspectionResult(
            isHls = true,
            resolvedUrl = finalUrl,
            videoVariants = sortedVariants,
            audioOptions = dedupAudio,
            subtitleOptions = allSubs
        )
    }

    fun parseMediaPlaylist(playlistText: String, playlistUrl: String): ParsedHlsMediaPlaylist {
        val lines = playlistText.lines()
        var targetDuration = 10
        var version = 3
        var mediaSequence = 0L

        var currentKeyMethod: String? = null
        var currentKeyUrl: String? = null
        var currentKeyIv: String? = null
        var currentInitMapUrl: String? = null
        var pendingDuration = 0.0
        var pendingTitle = "#EXTINF:10.0,"
        var pendingByteRange: String? = null
        var pendingDiscontinuity = false

        val segments = mutableListOf<HlsSegment>()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXT-X-TARGETDURATION:", ignoreCase = true) -> {
                    targetDuration = line.substringAfter(':').trim().toIntOrNull()?.coerceAtLeast(1) ?: 10
                }
                line.startsWith("#EXT-X-VERSION:", ignoreCase = true) -> {
                    version = line.substringAfter(':').trim().toIntOrNull()?.coerceAtLeast(1) ?: 3
                }
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:", ignoreCase = true) -> {
                    mediaSequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                }
                line.startsWith("#EXT-X-KEY:", ignoreCase = true) -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    val method = attrs["METHOD"]
                    if (method.equals("NONE", ignoreCase = true)) {
                        currentKeyMethod = null
                        currentKeyUrl = null
                        currentKeyIv = null
                    } else {
                        currentKeyMethod = method
                        currentKeyUrl = attrs["URI"]?.let { resolveUrl(playlistUrl, it) }
                        currentKeyIv = attrs["IV"]
                    }
                }
                line.startsWith("#EXT-X-MAP:", ignoreCase = true) -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    currentInitMapUrl = attrs["URI"]?.let { resolveUrl(playlistUrl, it) }
                }
                line.startsWith("#EXT-X-DISCONTINUITY", ignoreCase = true) -> {
                    pendingDiscontinuity = true
                }
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    pendingTitle = line
                    val durStr = line.substringAfter(':').substringBefore(',').trim()
                    pendingDuration = durStr.toDoubleOrNull() ?: 0.0
                }
                line.startsWith("#EXT-X-BYTERANGE:", ignoreCase = true) -> {
                    pendingByteRange = line.substringAfter(':').trim()
                }
                line.startsWith("#") -> Unit
                else -> {
                    val segUrl = resolveUrl(playlistUrl, line)
                    segments.add(
                        HlsSegment(
                            index = segments.size,
                            url = segUrl,
                            durationSec = pendingDuration,
                            titleLine = pendingTitle,
                            keyMethod = currentKeyMethod,
                            keyUrl = currentKeyUrl,
                            keyIv = currentKeyIv,
                            initMapUrl = currentInitMapUrl,
                            byteRange = pendingByteRange,
                            isDiscontinuity = pendingDiscontinuity
                        )
                    )
                    pendingByteRange = null
                    pendingDiscontinuity = false
                }
            }
        }

        val totalDurationMs = (segments.sumOf { it.durationSec } * 1000.0)
            .toLong()
            .coerceAtLeast(0L)

        return ParsedHlsMediaPlaylist(
            baseUrl = playlistUrl,
            targetDuration = targetDuration,
            version = version,
            mediaSequence = mediaSequence,
            segments = segments,
            totalDurationMs = totalDurationMs
        )
    }

    fun resolveUrl(baseUrl: String, relativeOrAbsolute: String): String {
        val clean = relativeOrAbsolute.trim()
        if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
            return clean
        }
        return runCatching {
            URI(baseUrl).resolve(clean).toString()
        }.getOrElse { clean }
    }

    private fun parseAttributes(attrString: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        val regex = Regex("""([A-Z0-9-]+)=("([^"]*)"|([^,]*))""", RegexOption.IGNORE_CASE)
        regex.findAll(attrString).forEach { match ->
            val key = match.groupValues[1].uppercase(Locale.US)
            val value = match.groupValues[3].ifEmpty { match.groupValues[4].trim() }
            result[key] = value
        }
        return result
    }

    private fun probeStreamAndMaybeFetchPlaylist(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>
    ): StreamProbeResult {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .apply {
                    headers.forEach { (k, v) ->
                        if (k.isNotBlank() && v.isNotBlank()) header(k, v)
                    }
                }
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val finalUrl = resp.request.url.toString()
                val contentType = resp.header("Content-Type")?.lowercase(Locale.US)
                val contentLength = resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L } ?: -1L
                val body = resp.body
                    ?: return@use StreamProbeResult(false, null, finalUrl, contentLength)
                if (!resp.isSuccessful) {
                    return@use StreamProbeResult(false, null, finalUrl, contentLength)
                }

                val isPlaylistContentType = contentType?.contains("mpegurl") == true ||
                    contentType?.contains("x-mpegurl") == true ||
                    contentType?.contains("vnd.apple") == true

                val source = body.source()
                val peek = source.peek()
                val headBuf = ByteArray(1024)
                var headRead = 0
                while (headRead < headBuf.size) {
                    val n = peek.read(headBuf, headRead, headBuf.size - headRead)
                    if (n <= 0) break
                    headRead += n
                }
                val headText = headBuf.decodeToString(0, headRead)
                    .removePrefix("\uFEFF")
                    .trimStart()

                val looksLikeExtM3u = isPlaylistContentType || headText.startsWith("#EXTM3U", ignoreCase = true)
                if (!looksLikeExtM3u) {
                    return@use StreamProbeResult(false, null, finalUrl, contentLength)
                }

                val maxBytes = 4L * 1024L * 1024L
                val baos = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(16 * 1024)
                var totalRead = 0L
                while (totalRead < maxBytes) {
                    val r = source.read(chunk, 0, minOf(chunk.size.toLong(), maxBytes - totalRead).toInt())
                    if (r == -1) break
                    baos.write(chunk, 0, r)
                    totalRead += r
                }
                val fullText = baos.toByteArray().decodeToString()
                val confirmedPlaylist = fullText.contains("#EXTM3U", ignoreCase = true)
                StreamProbeResult(confirmedPlaylist, fullText, finalUrl, contentLength)
            }
        }.getOrElse {
            StreamProbeResult(false, null, url, -1L)
        }
    }

    private fun probeContentLength(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>
    ): Long {
        return runCatching {
            val headReq = Request.Builder()
                .url(url)
                .apply {
                    headers.forEach { (k, v) ->
                        if (k.isNotBlank() && v.isNotBlank()) header(k, v)
                    }
                }
                .head()
                .build()
            client.newCall(headReq).execute().use { resp ->
                resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L } ?: -1L
            }
        }.getOrDefault(-1L)
    }

    private fun formatByteEstimate(bytes: Long): String? {
        if (bytes <= 0L) return null
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format(Locale.US, "%.2f GB", mb / 1024.0)
        } else {
            String.format(Locale.US, "%.1f MB", mb)
        }
    }
}
