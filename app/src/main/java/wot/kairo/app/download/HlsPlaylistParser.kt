package wot.kairo.app.download

import android.util.Xml
import wot.kairo.provider.data.StreamServerItem
import wot.kairo.provider.data.SubtitleTrackItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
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

data class DashSegmentRef(
    val index: Int,
    val url: String,
    val byteRange: String? = null
)

data class DashRepresentationPlan(
    val id: String,
    val contentType: String,
    val mimeType: String,
    val codecs: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val bandwidth: Long = 0L,
    val language: String? = null,
    val label: String? = null,
    val initUrl: String? = null,
    val initRange: String? = null,
    val segments: List<DashSegmentRef> = emptyList(),
    val progressiveUrl: String? = null
)

data class ParsedDashManifest(
    val baseUrl: String,
    val durationMs: Long,
    val videoReps: List<DashRepresentationPlan>,
    val audioReps: List<DashRepresentationPlan>,
    val subtitleUrls: List<HlsSubtitleOption>
)

private enum class ProbeKind {
    PROGRESSIVE,
    HLS_PLAYLIST,
    DASH_MPD,
    FAILED
}

private data class StreamProbeResult(
    val kind: ProbeKind,
    val manifestText: String?,
    val finalUrl: String,
    val contentLength: Long,
    val errorMessage: String? = null
)

object HlsPlaylistParser {
    const val DASH_REP_FRAGMENT = "#dash_rep="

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
        val obviousMpd = url.contains(".mpd", ignoreCase = true) ||
            server.mimeType?.contains("dash", ignoreCase = true) == true ||
            server.typeBadge.equals("DASH", ignoreCase = true)
        val obviousProgressiveExt = !obviousMpd &&
            Regex("\\.(mp4|mkv|webm|avi|mov|ts)(\\?.*)?$", RegexOption.IGNORE_CASE).containsMatchIn(url) &&
            !url.contains(".m3u8", ignoreCase = true) &&
            server.mimeType?.contains("mpegurl", ignoreCase = true) != true &&
            !server.typeBadge.equals("HLS", ignoreCase = true)

        val probe = if (obviousProgressiveExt) {
            val (len, err) = probeProgressiveHeader(client, url, server.headers)
            if (err != null) {
                StreamProbeResult(
                    kind = ProbeKind.FAILED,
                    manifestText = null,
                    finalUrl = url,
                    contentLength = -1L,
                    errorMessage = err
                )
            } else {
                StreamProbeResult(
                    kind = ProbeKind.PROGRESSIVE,
                    manifestText = null,
                    finalUrl = url,
                    contentLength = len
                )
            }
        } else {
            probeStreamAndMaybeFetchManifest(client, url, server.headers, expectMpdHint = obviousMpd)
        }

        if (probe.kind == ProbeKind.FAILED) {
            return@withContext StreamInspectionResult(
                isHls = false,
                isDash = false,
                resolvedUrl = probe.finalUrl,
                videoVariants = emptyList(),
                audioOptions = emptyList(),
                subtitleOptions = mergedExternalSubs,
                contentLengthBytes = -1L,
                errorMessage = probe.errorMessage ?: "Stream could not be reached"
            )
        }

        val manifestText = probe.manifestText.orEmpty()
        val finalUrl = probe.finalUrl

        if (probe.kind == ProbeKind.DASH_MPD && manifestText.isNotBlank()) {
            val dashPlan = parseDashManifest(manifestText, finalUrl, server.headers)
            val videoVariants = dashPlan.videoReps
                .sortedByDescending { it.height.toLong() * 100_000_000L + it.bandwidth }
                .mapIndexed { idx, rep ->
                    val label = when {
                        rep.height >= 2100 -> "4K (${rep.height}p)"
                        rep.height > 0 -> "${rep.height}p"
                        rep.bandwidth > 0L -> "${rep.bandwidth / 1000L} kbps"
                        else -> "DASH ${idx + 1}"
                    }
                    val details = buildList {
                        if (rep.width > 0 && rep.height > 0) add("${rep.width}x${rep.height}")
                        if (rep.bandwidth > 0L) add(String.format(Locale.US, "%.1f Mbps", rep.bandwidth / 1_000_000.0))
                        if (dashPlan.durationMs > 0L && rep.bandwidth > 0L) {
                            val estBytes = (rep.bandwidth * dashPlan.durationMs) / 8000L
                            formatByteEstimate(estBytes)?.let { add("~$it") }
                        }
                    }
                    HlsVideoVariant(
                        id = "dash_vid::${rep.id}",
                        label = label,
                        detail = details.joinToString(" · ").takeIf { it.isNotBlank() },
                        bandwidth = rep.bandwidth,
                        url = "$finalUrl$DASH_REP_FRAGMENT${rep.id}"
                    )
                }
                .ifEmpty {
                    listOf(
                        HlsVideoVariant(
                            id = "dash_fallback",
                            label = server.qualityLabel.ifBlank { "Original" },
                            url = finalUrl
                        )
                    )
                }

            val audioOptions = dashPlan.audioReps
                .sortedByDescending { it.bandwidth }
                .mapIndexed { idx, rep ->
                    val langPart = rep.language?.takeIf { it.isNotBlank() }?.uppercase(Locale.US)
                    val baseLabel = rep.label?.takeIf { it.isNotBlank() }
                        ?: langPart
                        ?: "Audio ${idx + 1}"
                    val bwLabel = if (rep.bandwidth > 0L) "${rep.bandwidth / 1000L} kbps" else null
                    val fullLabel = listOfNotNull(
                        baseLabel,
                        if (langPart != null && !baseLabel.contains(langPart, ignoreCase = true)) "($langPart)" else null,
                        bwLabel
                    ).joinToString(" ")
                    HlsAudioOption(
                        id = "dash_aud::${rep.id}",
                        label = fullLabel,
                        language = rep.language,
                        groupId = "dash",
                        url = "$finalUrl$DASH_REP_FRAGMENT${rep.id}",
                        isDefault = idx == 0
                    )
                }

            val allSubs = (dashPlan.subtitleUrls + mergedExternalSubs).distinctBy { it.url.trim() }
            return@withContext StreamInspectionResult(
                isHls = false,
                isDash = true,
                resolvedUrl = finalUrl,
                videoVariants = videoVariants,
                audioOptions = audioOptions,
                subtitleOptions = allSubs,
                contentLengthBytes = -1L
            )
        }

        if (probe.kind != ProbeKind.HLS_PLAYLIST || !manifestText.contains("#EXTM3U", ignoreCase = true)) {
            val len = if (probe.contentLength > 0L) probe.contentLength else probeContentLength(client, finalUrl, server.headers)
            val fallbackLabel = server.qualityLabel.ifBlank { "Original" }
            return@withContext StreamInspectionResult(
                isHls = false,
                isDash = false,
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
                audioOptions = emptyList(),
                subtitleOptions = mergedExternalSubs,
                contentLengthBytes = len
            )
        }

        if (!manifestText.contains("#EXT-X-STREAM-INF", ignoreCase = true)) {
            val parsedMedia = parseMediaPlaylist(manifestText, finalUrl)
            val estLabel = server.qualityLabel.ifBlank { "Original" }
            val segDetail = if (parsedMedia.segments.isNotEmpty()) "${parsedMedia.segments.size} segments" else null
            return@withContext StreamInspectionResult(
                isHls = true,
                isDash = false,
                resolvedUrl = finalUrl,
                videoVariants = listOf(
                    HlsVideoVariant(
                        id = "single_hls",
                        label = estLabel,
                        detail = segDetail,
                        url = finalUrl
                    )
                ),
                audioOptions = emptyList(),
                subtitleOptions = mergedExternalSubs
            )
        }

        // Master playlist parsing
        val audioOptions = mutableListOf<HlsAudioOption>()
        val hlsSubs = mutableListOf<HlsSubtitleOption>()
        val videoVariants = mutableListOf<HlsVideoVariant>()

        val lines = manifestText.lines()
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
                val resH = Regex("(\\d{3,4})p").find(it.label)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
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

        val dedupAudio = audioOptions.distinctBy { "${it.label}_${it.url}" }
        val allSubs = (hlsSubs + mergedExternalSubs).distinctBy { it.url.trim() }

        StreamInspectionResult(
            isHls = true,
            isDash = false,
            resolvedUrl = finalUrl,
            videoVariants = sortedVariants,
            audioOptions = dedupAudio,
            subtitleOptions = allSubs
        )
    }

    suspend fun fetchSubtitlePreview(
        client: OkHttpClient,
        sub: HlsSubtitleOption,
        fallbackHeaders: Map<String, String>
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val mergedHeaders = fallbackHeaders + sub.headers
            val req = Request.Builder()
                .url(sub.url.trim())
                .apply {
                    mergedHeaders.forEach { (k, v) ->
                        if (k.isNotBlank() && v.isNotBlank()) header(k, v)
                    }
                }
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Subtitle unavailable (HTTP ${resp.code})")
                }
                val contentType = resp.header("Content-Type")?.lowercase(Locale.US).orEmpty()
                val rawBytes = resp.body?.bytes() ?: error("Subtitle returned an empty response")
                val rawText = rawBytes.decodeToString(0, minOf(rawBytes.size, 64 * 1024))
                    .removePrefix("\uFEFF")
                    .trim()
                if (looksLikeHtmlDocument(rawText, contentType)) {
                    error("Subtitle URL returned an HTML/error page")
                }

                val effectiveText = if (rawText.startsWith("#EXTM3U", ignoreCase = true)) {
                    val playlist = parseMediaPlaylist(rawText, resp.request.url.toString())
                    val firstSeg = playlist.segments.firstOrNull() ?: error("HLS subtitle playlist has no segments")
                    val segReq = Request.Builder()
                        .url(firstSeg.url)
                        .apply {
                            mergedHeaders.forEach { (k, v) ->
                                if (k.isNotBlank() && v.isNotBlank()) header(k, v)
                            }
                        }
                        .get()
                        .build()
                    client.newCall(segReq).execute().use { segResp ->
                        if (!segResp.isSuccessful) error("Subtitle segment failed (HTTP ${segResp.code})")
                        segResp.body?.string().orEmpty()
                    }
                } else {
                    rawText
                }

                val preview = extractSubtitleSnippet(effectiveText)
                if (preview.isBlank()) error("No readable subtitle cues found")
                preview
            }
        }
    }

    suspend fun validateSubtitleUrl(
        client: OkHttpClient,
        sub: HlsSubtitleOption,
        fallbackHeaders: Map<String, String>
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val mergedHeaders = fallbackHeaders + sub.headers
            val req = Request.Builder()
                .url(sub.url.trim())
                .apply {
                    mergedHeaders.forEach { (k, v) ->
                        if (k.isNotBlank() && v.isNotBlank()) header(k, v)
                    }
                }
                .header("Range", "bytes=0-2047")
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use false
                val contentType = resp.header("Content-Type")?.lowercase(Locale.US).orEmpty()
                val body = resp.body ?: return@use false
                val source = body.source()
                val buf = ByteArray(2048)
                var readTotal = 0
                while (readTotal < buf.size) {
                    val n = source.read(buf, readTotal, buf.size - readTotal)
                    if (n <= 0) break
                    readTotal += n
                }
                if (readTotal <= 0) return@use false
                val preview = buf.decodeToString(0, readTotal).removePrefix("\uFEFF").trim()
                if (preview.isEmpty()) return@use false
                !looksLikeHtmlDocument(preview, contentType)
            }
        }.getOrDefault(false)
    }

    internal fun looksLikeHtmlDocument(text: String, contentType: String = ""): Boolean {
        val sample = text.trimStart().take(600).lowercase(Locale.US)
        if (contentType.contains("text/html") || contentType.contains("application/xhtml")) return true
        return sample.startsWith("<!doctype html") ||
            sample.startsWith("<html") ||
            sample.startsWith("<head") ||
            sample.contains("<title>404") ||
            sample.contains("404 not found") ||
            sample.contains("cloudflare") && sample.contains("<html")
    }

    private fun extractSubtitleSnippet(raw: String): String {
        val lines = raw.lines()
        val collected = mutableListOf<String>()
        var inEvents = false
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.equals("WEBVTT", ignoreCase = true)) continue
            if (line.startsWith("NOTE ", ignoreCase = true) || line.startsWith("STYLE", ignoreCase = true)) continue
            if (line.startsWith("[Events]", ignoreCase = true)) {
                inEvents = true
                continue
            }
            if (inEvents && line.startsWith("Dialogue:", ignoreCase = true)) {
                val parts = line.split(',', limit = 10)
                if (parts.size >= 10) {
                    val text = parts[9]
                        .replace("\\N", "\n")
                        .replace(Regex("\\{[^}]*\\}"), "")
                        .trim()
                    if (text.isNotBlank()) collected.add("${parts[1]} -> ${parts[2]}  $text")
                }
            } else if (!inEvents && !line.startsWith("[") && !line.startsWith("Format:", ignoreCase = true) &&
                !line.startsWith("ScriptType:", ignoreCase = true) && !line.startsWith("Style:", ignoreCase = true)
            ) {
                if (line.all { it.isDigit() } && collected.size > 0) continue
                val clean = line.replace(Regex("<[^>]+>"), "").trim()
                if (clean.isNotBlank()) collected.add(clean)
            }
            if (collected.size >= 14) break
        }
        return collected.joinToString("\n")
    }

    private data class SegmentTemplateState(
        val media: String? = null,
        val initialization: String? = null,
        val timescale: Long = 1L,
        val duration: Long = 0L,
        val startNumber: Long = 1L,
        val timeline: List<Triple<Long, Long, Int>> = emptyList() // t, d, r
    )

    private data class SegmentListState(
        val initialization: String? = null,
        val mediaSegments: MutableList<Pair<String, String?>> = mutableListOf()
    )

    fun parseDashManifest(
        xmlText: String,
        mpdUrl: String,
        headers: Map<String, String> = emptyMap()
    ): ParsedDashManifest {
        var totalDurationMs = 0L
        val videoReps = mutableListOf<DashRepresentationPlan>()
        val audioReps = mutableListOf<DashRepresentationPlan>()
        val subOptions = mutableListOf<HlsSubtitleOption>()

        runCatching {
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(xmlText))

            var mpdBaseUrl = mpdUrl
            var periodBaseUrl: String? = null
            var periodTemplate: SegmentTemplateState? = null
            var periodSegList: SegmentListState? = null

            var adaptContentType: String? = null
            var adaptMime: String? = null
            var adaptLang: String? = null
            var adaptLabel: String? = null
            var adaptBaseUrl: String? = null
            var adaptTemplate: SegmentTemplateState? = null
            var adaptSegList: SegmentListState? = null

            var repId = ""
            var repMime: String? = null
            var repCodecs: String? = null
            var repWidth = 0
            var repHeight = 0
            var repBandwidth = 0L
            var repBaseUrl: String? = null
            var repInitUrl: String? = null
            var repInitRange: String? = null
            var repTemplate: SegmentTemplateState? = null
            var repSegList: SegmentListState? = null

            var currentScope = "MPD" // MPD | PERIOD | ADAPT | REP
            var activeTemplateTarget: SegmentTemplateState? = null
            var activeTemplateTimeline = mutableListOf<Triple<Long, Long, Int>>()
            var inTimeline = false
            var readingBaseUrl = false
            var baseUrlText = StringBuilder()

            fun currentEffectiveBase(): String =
                repBaseUrl ?: adaptBaseUrl ?: periodBaseUrl ?: mpdBaseUrl

            fun expandDashTemplate(
                pattern: String,
                baseUrl: String,
                id: String,
                bw: Long,
                number: Long? = null,
                time: Long? = null
            ): String {
                var out = pattern
                    .replace("\$RepresentationID\$", id)
                    .replace("\$Bandwidth\$", bw.toString())
                if (number != null) {
                    out = Regex("\\\$Number(?:%0(\\d+)d)?\\\$").replace(out) { m ->
                        val width = m.groupValues[1].toIntOrNull()
                        if (width != null && width > 0) String.format(Locale.US, "%0${width}d", number)
                        else number.toString()
                    }
                }
                if (time != null) {
                    out = Regex("\\\$Time(?:%0(\\d+)d)?\\\$").replace(out) { m ->
                        val width = m.groupValues[1].toIntOrNull()
                        if (width != null && width > 0) String.format(Locale.US, "%0${width}d", time)
                        else time.toString()
                    }
                }
                return resolveUrl(baseUrl, out)
            }

            fun finalizeRepresentation() {
                val contentType = (adaptContentType ?: "").lowercase(Locale.US)
                val mime = (repMime ?: adaptMime ?: "").lowercase(Locale.US)
                val effectiveBase = currentEffectiveBase()
                val chosenTemplate = repTemplate ?: adaptTemplate ?: periodTemplate
                val chosenList = repSegList ?: adaptSegList ?: periodSegList

                var initResolved: String? = repInitUrl?.let { resolveUrl(effectiveBase, it) }
                val segRefs = mutableListOf<DashSegmentRef>()
                var progressiveUrl: String? = null

                when {
                    chosenList != null && chosenList.mediaSegments.isNotEmpty() -> {
                        if (initResolved == null && !chosenList.initialization.isNullOrBlank()) {
                            initResolved = resolveUrl(effectiveBase, chosenList.initialization)
                        }
                        chosenList.mediaSegments.forEachIndexed { idx, (mediaRel, range) ->
                            segRefs.add(
                                DashSegmentRef(
                                    index = idx,
                                    url = resolveUrl(effectiveBase, mediaRel),
                                    byteRange = range
                                )
                            )
                        }
                    }
                    chosenTemplate != null && !chosenTemplate.media.isNullOrBlank() -> {
                        if (initResolved == null && !chosenTemplate.initialization.isNullOrBlank()) {
                            initResolved = expandDashTemplate(
                                pattern = chosenTemplate.initialization,
                                baseUrl = effectiveBase,
                                id = repId,
                                bw = repBandwidth
                            )
                        }
                        if (chosenTemplate.timeline.isNotEmpty()) {
                            var segNum = chosenTemplate.startNumber
                            var curT = chosenTemplate.timeline.first().first
                            chosenTemplate.timeline.forEach { (tAttr, dAttr, rAttr) ->
                                if (tAttr >= 0L) curT = tAttr
                                val repeatCount = if (rAttr >= 0) rAttr + 1 else 1
                                repeat(repeatCount) {
                                    val segUrl = expandDashTemplate(
                                        pattern = chosenTemplate.media,
                                        baseUrl = effectiveBase,
                                        id = repId,
                                        bw = repBandwidth,
                                        number = segNum,
                                        time = curT
                                    )
                                    segRefs.add(DashSegmentRef(index = segRefs.size, url = segUrl))
                                    curT += dAttr
                                    segNum += 1L
                                }
                            }
                        } else if (chosenTemplate.duration > 0L && totalDurationMs > 0L) {
                            val ts = chosenTemplate.timescale.coerceAtLeast(1L)
                            val segDurMs = (chosenTemplate.duration * 1000.0) / ts.toDouble()
                            val count = kotlin.math.ceil(totalDurationMs / segDurMs.coerceAtLeast(1.0)).toInt().coerceIn(1, 20000)
                            for (i in 0 until count) {
                                val segNum = chosenTemplate.startNumber + i
                                val segUrl = expandDashTemplate(
                                    pattern = chosenTemplate.media,
                                    baseUrl = effectiveBase,
                                    id = repId,
                                    bw = repBandwidth,
                                    number = segNum,
                                    time = i * chosenTemplate.duration
                                )
                                segRefs.add(DashSegmentRef(index = i, url = segUrl))
                            }
                        }
                    }
                    else -> {
                        if (!repBaseUrl.isNullOrBlank()) {
                            progressiveUrl = resolveUrl(effectiveBase, repBaseUrl!!)
                        }
                    }
                }

                val isVideo = contentType == "video" || mime.startsWith("video/") || repHeight > 0 || repWidth > 0
                val isAudio = !isVideo && (contentType == "audio" || mime.startsWith("audio/"))
                val isText = !isVideo && !isAudio && (
                    contentType == "text" ||
                        contentType == "subtitles" ||
                        mime.contains("vtt") ||
                        mime.contains("ttml") ||
                        mime.contains("subrip")
                    )

                if (isText && progressiveUrl != null) {
                    subOptions.add(
                        HlsSubtitleOption(
                            id = "dash_sub_${subOptions.size}_$repId",
                            label = adaptLabel ?: adaptLang?.uppercase(Locale.US) ?: "Subtitle ${subOptions.size + 1}",
                            language = adaptLang ?: "und",
                            url = progressiveUrl,
                            mimeType = mime.ifBlank { "text/vtt" },
                            headers = headers,
                            fromPlaylist = true
                        )
                    )
                    return
                }

                val plan = DashRepresentationPlan(
                    id = repId.ifBlank { "rep_${videoReps.size + audioReps.size}" },
                    contentType = if (isVideo) "video" else if (isAudio) "audio" else contentType,
                    mimeType = mime.ifBlank { if (isAudio) "audio/mp4" else "video/mp4" },
                    codecs = repCodecs,
                    width = repWidth,
                    height = repHeight,
                    bandwidth = repBandwidth,
                    language = adaptLang,
                    label = adaptLabel,
                    initUrl = initResolved,
                    initRange = repInitRange,
                    segments = segRefs,
                    progressiveUrl = progressiveUrl
                )

                if (isVideo && (plan.segments.isNotEmpty() || !plan.progressiveUrl.isNullOrBlank())) {
                    videoReps.add(plan)
                } else if (isAudio && (plan.segments.isNotEmpty() || !plan.progressiveUrl.isNullOrBlank())) {
                    audioReps.add(plan)
                }
            }

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        when (parser.name.substringAfter(':')) {
                            "MPD" -> {
                                currentScope = "MPD"
                                totalDurationMs = parseIso8601DurationMs(parser.getAttributeValue(null, "mediaPresentationDuration"))
                            }
                            "Period" -> {
                                currentScope = "PERIOD"
                                periodBaseUrl = null
                                periodTemplate = null
                                periodSegList = null
                            }
                            "AdaptationSet" -> {
                                currentScope = "ADAPT"
                                adaptContentType = parser.getAttributeValue(null, "contentType")
                                adaptMime = parser.getAttributeValue(null, "mimeType")
                                adaptLang = parser.getAttributeValue(null, "lang")
                                adaptLabel = parser.getAttributeValue(null, "label")
                                adaptBaseUrl = null
                                adaptTemplate = null
                                adaptSegList = null
                            }
                            "Label" -> {
                                if (currentScope == "ADAPT") {
                                    adaptLabel = runCatching { parser.nextText().trim() }.getOrNull()?.takeIf { it.isNotBlank() } ?: adaptLabel
                                }
                            }
                            "Representation" -> {
                                currentScope = "REP"
                                repId = parser.getAttributeValue(null, "id").orEmpty()
                                repMime = parser.getAttributeValue(null, "mimeType")
                                repCodecs = parser.getAttributeValue(null, "codecs")
                                repWidth = parser.getAttributeValue(null, "width")?.toIntOrNull() ?: 0
                                repHeight = parser.getAttributeValue(null, "height")?.toIntOrNull() ?: 0
                                repBandwidth = parser.getAttributeValue(null, "bandwidth")?.toLongOrNull() ?: 0L
                                repBaseUrl = null
                                repInitUrl = null
                                repInitRange = null
                                repTemplate = null
                                repSegList = null
                            }
                            "BaseURL" -> {
                                readingBaseUrl = true
                                baseUrlText.clear()
                            }
                            "SegmentTemplate" -> {
                                val st = SegmentTemplateState(
                                    media = parser.getAttributeValue(null, "media"),
                                    initialization = parser.getAttributeValue(null, "initialization"),
                                    timescale = parser.getAttributeValue(null, "timescale")?.toLongOrNull()?.coerceAtLeast(1L) ?: 1L,
                                    duration = parser.getAttributeValue(null, "duration")?.toLongOrNull() ?: 0L,
                                    startNumber = parser.getAttributeValue(null, "startNumber")?.toLongOrNull() ?: 1L
                                )
                                activeTemplateTarget = st
                                activeTemplateTimeline = mutableListOf()
                                when (currentScope) {
                                    "PERIOD" -> periodTemplate = st
                                    "ADAPT" -> adaptTemplate = st
                                    "REP" -> repTemplate = st
                                }
                            }
                            "SegmentTimeline" -> {
                                inTimeline = true
                            }
                            "S" -> {
                                if (inTimeline) {
                                    val t = parser.getAttributeValue(null, "t")?.toLongOrNull() ?: -1L
                                    val d = parser.getAttributeValue(null, "d")?.toLongOrNull() ?: 0L
                                    val r = parser.getAttributeValue(null, "r")?.toIntOrNull() ?: 0
                                    if (d > 0L) activeTemplateTimeline.add(Triple(t, d, r))
                                }
                            }
                            "SegmentList" -> {
                                val list = SegmentListState()
                                when (currentScope) {
                                    "PERIOD" -> periodSegList = list
                                    "ADAPT" -> adaptSegList = list
                                    "REP" -> repSegList = list
                                }
                            }
                            "Initialization" -> {
                                val src = parser.getAttributeValue(null, "sourceURL")
                                val range = parser.getAttributeValue(null, "range")
                                val targetList = when (currentScope) {
                                    "REP" -> repSegList
                                    "ADAPT" -> adaptSegList
                                    else -> periodSegList
                                }
                                if (targetList != null && !src.isNullOrBlank()) {
                                    when (currentScope) {
                                        "REP" -> repSegList = targetList.copy(initialization = src)
                                        "ADAPT" -> adaptSegList = targetList.copy(initialization = src)
                                        else -> periodSegList = targetList.copy(initialization = src)
                                    }
                                } else if (currentScope == "REP") {
                                    if (!src.isNullOrBlank()) repInitUrl = src
                                    if (!range.isNullOrBlank()) repInitRange = range
                                }
                            }
                            "SegmentURL" -> {
                                val media = parser.getAttributeValue(null, "media")
                                val range = parser.getAttributeValue(null, "mediaRange")
                                if (!media.isNullOrBlank()) {
                                    val targetList = when (currentScope) {
                                        "REP" -> repSegList
                                        "ADAPT" -> adaptSegList
                                        else -> periodSegList
                                    }
                                    targetList?.mediaSegments?.add(media to range)
                                }
                            }
                        }
                    }

                    XmlPullParser.TEXT -> {
                        if (readingBaseUrl) {
                            baseUrlText.append(parser.text.orEmpty())
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        when (parser.name.substringAfter(':')) {
                            "BaseURL" -> {
                                readingBaseUrl = false
                                val resolved = resolveUrl(currentEffectiveBase(), baseUrlText.toString().trim())
                                when (currentScope) {
                                    "MPD" -> mpdBaseUrl = resolved
                                    "PERIOD" -> periodBaseUrl = resolved
                                    "ADAPT" -> adaptBaseUrl = resolved
                                    "REP" -> repBaseUrl = resolved
                                }
                            }
                            "SegmentTimeline" -> {
                                inTimeline = false
                            }
                            "SegmentTemplate" -> {
                                val updated = activeTemplateTarget?.copy(timeline = activeTemplateTimeline.toList())
                                if (updated != null) {
                                    when (currentScope) {
                                        "PERIOD" -> periodTemplate = updated
                                        "ADAPT" -> adaptTemplate = updated
                                        "REP" -> repTemplate = updated
                                    }
                                }
                                activeTemplateTarget = null
                            }
                            "Representation" -> {
                                finalizeRepresentation()
                                currentScope = "ADAPT"
                            }
                            "AdaptationSet" -> {
                                currentScope = "PERIOD"
                            }
                            "Period" -> {
                                currentScope = "MPD"
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
        }

        return ParsedDashManifest(
            baseUrl = mpdUrl,
            durationMs = totalDurationMs,
            videoReps = videoReps,
            audioReps = audioReps,
            subtitleUrls = subOptions
        )
    }

    private fun parseIso8601DurationMs(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val m = Regex("^PT(?:(\\d+(?:\\.\\d+)?)H)?(?:(\\d+(?:\\.\\d+)?)M)?(?:(\\d+(?:\\.\\d+)?)S)?$", RegexOption.IGNORE_CASE)
            .find(raw.trim()) ?: return 0L
        val hours = m.groupValues[1].toDoubleOrNull() ?: 0.0
        val mins = m.groupValues[2].toDoubleOrNull() ?: 0.0
        val secs = m.groupValues[3].toDoubleOrNull() ?: 0.0
        return ((hours * 3600.0 + mins * 60.0 + secs) * 1000.0).toLong().coerceAtLeast(0L)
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

    private fun probeStreamAndMaybeFetchManifest(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>,
        expectMpdHint: Boolean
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
                val contentType = resp.header("Content-Type")?.lowercase(Locale.US).orEmpty()
                val contentLength = resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L } ?: -1L
                if (!resp.isSuccessful) {
                    return@use StreamProbeResult(
                        kind = ProbeKind.FAILED,
                        manifestText = null,
                        finalUrl = finalUrl,
                        contentLength = -1L,
                        errorMessage = "Server returned HTTP ${resp.code}"
                    )
                }
                val body = resp.body
                    ?: return@use StreamProbeResult(ProbeKind.PROGRESSIVE, null, finalUrl, contentLength)

                val isHlsContentType = contentType.contains("mpegurl") ||
                    contentType.contains("x-mpegurl") ||
                    contentType.contains("vnd.apple")
                val isDashContentType = contentType.contains("dash+xml") ||
                    contentType.contains("application/xml") ||
                    contentType.contains("text/xml")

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

                if (looksLikeHtmlDocument(headText, contentType)) {
                    return@use StreamProbeResult(
                        kind = ProbeKind.FAILED,
                        manifestText = null,
                        finalUrl = finalUrl,
                        contentLength = -1L,
                        errorMessage = "Stream returned an invalid HTML page instead of video"
                    )
                }

                val looksLikeExtM3u = isHlsContentType || headText.startsWith("#EXTM3U", ignoreCase = true)
                val looksLikeMpd = expectMpdHint ||
                    isDashContentType && headText.contains("<MPD", ignoreCase = true) ||
                    headText.contains("<MPD", ignoreCase = true)

                if (!looksLikeExtM3u && !looksLikeMpd) {
                    return@use StreamProbeResult(ProbeKind.PROGRESSIVE, null, finalUrl, contentLength)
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
                when {
                    fullText.contains("#EXTM3U", ignoreCase = true) ->
                        StreamProbeResult(ProbeKind.HLS_PLAYLIST, fullText, finalUrl, contentLength)
                    fullText.contains("<MPD", ignoreCase = true) ->
                        StreamProbeResult(ProbeKind.DASH_MPD, fullText, finalUrl, contentLength)
                    else ->
                        StreamProbeResult(ProbeKind.PROGRESSIVE, null, finalUrl, contentLength)
                }
            }
        }.getOrElse { err ->
            StreamProbeResult(
                kind = ProbeKind.FAILED,
                manifestText = null,
                finalUrl = url,
                contentLength = -1L,
                errorMessage = err.message?.takeIf { it.isNotBlank() } ?: "Could not inspect stream"
            )
        }
    }

    private fun probeProgressiveHeader(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>
    ): Pair<Long, String?> {
        // 1. Try lightweight HEAD request
        runCatching {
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
                if (resp.isSuccessful) {
                    val ct = resp.header("Content-Type")?.lowercase(Locale.US).orEmpty()
                    if (ct.contains("text/html")) {
                        return -1L to "Stream URL returned HTML instead of a media file"
                    }
                    val len = resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L } ?: -1L
                    if (len > 0L) return len to null
                } else if (resp.code in listOf(404, 410)) {
                    return -1L to "Media file unavailable (HTTP ${resp.code})"
                }
            }
        }

        // 2. Fallback to GET Range: bytes=0-0 so servers blocking HEAD or omitting Content-Length report Content-Range
        return runCatching {
            val rangeReq = Request.Builder()
                .url(url)
                .apply {
                    headers.forEach { (k, v) ->
                        if (k.isNotBlank() && v.isNotBlank()) header(k, v)
                    }
                }
                .header("Range", "bytes=0-0")
                .get()
                .build()
            client.newCall(rangeReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return -1L to "Server returned HTTP ${resp.code}"
                }
                val ct = resp.header("Content-Type")?.lowercase(Locale.US).orEmpty()
                if (ct.contains("text/html")) {
                    return -1L to "Stream URL returned HTML instead of a media file"
                }
                val contentRange = resp.header("Content-Range")
                val totalFromRange = contentRange?.substringAfter('/')?.trim()?.toLongOrNull()?.takeIf { it > 0L }
                val len = totalFromRange ?: resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 1L } ?: -1L
                len to null
            }
        }.getOrElse { err ->
            -1L to (err.message?.takeIf { it.isNotBlank() } ?: "Could not connect to server")
        }
    }

    private fun probeContentLength(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>
    ): Long = probeProgressiveHeader(client, url, headers).first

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
