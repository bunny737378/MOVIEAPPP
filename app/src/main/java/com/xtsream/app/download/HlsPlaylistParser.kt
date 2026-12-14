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
    val segments: List<HlsSegment>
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
        val looksLikeHls = url.contains(".m3u8", ignoreCase = true) ||
            server.mimeType?.contains("mpegurl", ignoreCase = true) == true ||
            server.typeBadge.equals("HLS", ignoreCase = true)

        if (!looksLikeHls) {
            val contentLength = probeContentLength(client, url, server.headers)
            val fallbackLabel = server.qualityLabel.ifBlank { "Original" }
            val fallbackAudio = server.audioTag?.takeIf { it.isNotBlank() } ?: "Default Audio"
            return@withContext StreamInspectionResult(
                isHls = false,
                resolvedUrl = url,
                videoVariants = listOf(
                    HlsVideoVariant(
                        id = "direct",
                        label = fallbackLabel,
                        detail = formatByteEstimate(contentLength),
                        bandwidth = 0L,
                        url = url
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
                contentLengthBytes = contentLength
            )
        }

        val fetchResult = fetchText(client, url, server.headers)
        val playlistText = fetchResult?.first.orEmpty()
        val finalUrl = fetchResult?.second ?: url

        if (!playlistText.contains("#EXTM3U")) {
            val len = probeContentLength(client, url, server.headers)
            return@withContext StreamInspectionResult(
                isHls = false,
                resolvedUrl = finalUrl,
                videoVariants = listOf(
                    HlsVideoVariant(
                        id = "direct",
                        label = server.qualityLabel.ifBlank { "Original" },
                        detail = formatByteEstimate(len),
                        url = finalUrl
                    )
                ),
                audioOptions = listOf(
                    HlsAudioOption(
                        id = "default_audio",
                        label = server.audioTag?.takeIf { it.isNotBlank() } ?: "Default Audio",
                        isDefault = true
                    )
                ),
                subtitleOptions = mergedExternalSubs,
                contentLengthBytes = len
            )
        }

        if (!playlistText.contains("#EXT-X-STREAM-INF")) {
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
                    val bw = attrs["BANDWIDTH"]?.toLongOrNull() ?: 0L
                    val resolution = attrs["RESOLUTION"]
                    val height = resolution?.substringAfter('x')?.toIntOrNull()
                    val label = when {
                        height != null && height >= 2100 -> "4K (${height}p)"
                        height != null -> "${height}p"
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

        return ParsedHlsMediaPlaylist(
            baseUrl = playlistUrl,
            targetDuration = targetDuration,
            version = version,
            mediaSequence = mediaSequence,
            segments = segments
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
        val regex = Regex("""([A-Z0-9-]+)=("([^"]*)"|([^,]*))""")
        regex.findAll(attrString).forEach { match ->
            val key = match.groupValues[1].uppercase(Locale.US)
            val value = match.groupValues[3].ifEmpty { match.groupValues[4] }
            result[key] = value
        }
        return result
    }

    private fun fetchText(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>
    ): Pair<String, String>? {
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
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                val finalUrl = resp.request.url.toString()
                body to finalUrl
            }
        }.getOrNull()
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
