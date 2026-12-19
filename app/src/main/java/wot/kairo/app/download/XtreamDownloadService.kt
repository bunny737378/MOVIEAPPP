package wot.kairo.app.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import wot.kairo.provider.controller.ProviderController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.coroutines.coroutineContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

object DownloadManagerController {
    private val activeJobs = ConcurrentHashMap<String, Job>()

    internal fun registerJob(id: String, job: Job) {
        activeJobs[id]?.cancel()
        activeJobs[id] = job
    }

    internal fun unregisterJob(id: String) {
        activeJobs.remove(id)
    }

    fun enqueue(context: Context, item: DownloadItem) {
        val appCtx = context.applicationContext
        DownloadStore.init(appCtx)
        val itemDir = DownloadStore.createItemDirectory(appCtx, item.id)
        val prepared = item.copy(
            directoryPath = itemDir.absolutePath,
            status = DownloadStatus.QUEUED,
            errorMessage = null
        )
        DownloadStore.upsert(prepared)
        startServiceQueue(appCtx)
    }

    fun pause(id: String) {
        DownloadStore.updateItem(id, persistToDisk = true) {
            it.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L)
        }
        activeJobs.remove(id)?.cancel()
    }

    fun resume(context: Context, id: String) {
        val appCtx = context.applicationContext
        DownloadStore.updateItem(id, persistToDisk = true) {
            if (it.status == DownloadStatus.COMPLETED) it
            else it.copy(status = DownloadStatus.QUEUED, errorMessage = null, speedBytesPerSec = 0L)
        }
        startServiceQueue(appCtx)
    }

    fun delete(context: Context, id: String) {
        activeJobs.remove(id)?.cancel()
        DownloadStore.delete(context.applicationContext, id)
    }

    private fun startServiceQueue(context: Context) {
        val intent = Intent(context, XtreamDownloadService::class.java).apply {
            action = XtreamDownloadService.ACTION_PROCESS_QUEUE
        }
        runCatching {
            ContextCompat.startForegroundService(context, intent)
        }
    }
}

class XtreamDownloadService : Service() {

    companion object {
        const val ACTION_PROCESS_QUEUE = "wot.kairo.app.download.PROCESS_QUEUE"
        private const val CHANNEL_ID = "xtream_downloads"
        private const val NOTIF_ID = 9401
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var queueRunnerJob: Job? = null
    private lateinit var notificationManager: NotificationManager

    override fun onCreate() {
        super.onCreate()
        DownloadStore.init(applicationContext)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSafe(
            buildNotification(
                title = "Offline Downloads",
                text = "Preparing download...",
                progress = -1,
                indeterminate = true
            )
        )
        ensureQueueProcessing()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private val queueLock = Any()

    private fun ensureQueueProcessing() {
        synchronized(queueLock) {
            if (queueRunnerJob?.isActive == true) return
            queueRunnerJob = serviceScope.launch {
                try {
                    while (true) {
                        val next = DownloadStore.downloads.value.lastOrNull {
                            it.status == DownloadStatus.QUEUED
                        } ?: break
                        val itemJob = serviceScope.launch {
                            runDownloadItem(next)
                        }
                        DownloadManagerController.registerJob(next.id, itemJob)
                        itemJob.join()
                    }
                } finally {
                    ServiceCompat.stopForeground(this@XtreamDownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    private suspend fun runDownloadItem(initialItem: DownloadItem) {
        val id = initialItem.id

        val itemDir = File(initialItem.directoryPath.ifBlank {
            DownloadStore.createItemDirectory(applicationContext, id).absolutePath
        })
        if (!itemDir.exists()) itemDir.mkdirs()

        DownloadStore.updateItem(id, persistToDisk = true) {
            it.copy(status = DownloadStatus.DOWNLOADING, errorMessage = null)
        }

        val client = ProviderController.playbackOkHttpClient()
            .newBuilder()
            .readTimeout(45, TimeUnit.SECONDS)
            .connectTimeout(25, TimeUnit.SECONDS)
            .build()

        try {
            val savedSubtitles = downloadSubtitles(client, initialItem, itemDir)

            when {
                initialItem.isDash -> downloadDashMedia(client, initialItem, itemDir, savedSubtitles)
                initialItem.isHls -> downloadHlsMedia(client, initialItem, itemDir, savedSubtitles)
                else -> downloadProgressiveMedia(client, initialItem, itemDir, savedSubtitles)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val current = DownloadStore.getById(id)
            if (current != null && current.status != DownloadStatus.PAUSED) {
                DownloadStore.updateItem(id, persistToDisk = true) {
                    it.copy(
                        status = DownloadStatus.FAILED,
                        speedBytesPerSec = 0L,
                        errorMessage = t.message?.takeIf { m -> m.isNotBlank() } ?: "Download failed"
                    )
                }
            }
        } finally {
            DownloadManagerController.unregisterJob(id)
        }
    }

    private fun downloadSubtitles(
        client: OkHttpClient,
        item: DownloadItem,
        itemDir: File
    ): List<DownloadedSubtitle> {
        if (item.pendingSubtitles.isEmpty()) return emptyList()
        val subsDir = File(itemDir, "subs").apply { if (!exists()) mkdirs() }
        val result = mutableListOf<DownloadedSubtitle>()

        item.pendingSubtitles.forEachIndexed { idx, spec ->
            runCatching {
                val mergedHeaders = item.headers + spec.headers
                val req = Request.Builder()
                    .url(spec.url.trim())
                    .apply {
                        mergedHeaders.forEach { (k, v) ->
                            if (k.isNotBlank() && v.isNotBlank()) header(k, v)
                        }
                    }
                    .get()
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val contentType = resp.header("Content-Type")?.lowercase(Locale.US).orEmpty()
                    val rawBody = resp.body?.bytes() ?: return@use
                    val textPreview = rawBody.decodeToString(0, minOf(rawBody.size, 768))
                        .removePrefix("\uFEFF")
                    if (HlsPlaylistParser.looksLikeHtmlDocument(textPreview, contentType)) {
                        return@use
                    }

                    val ext = when {
                        spec.url.contains(".srt", ignoreCase = true) ||
                            spec.mimeType?.contains("subrip", ignoreCase = true) == true -> "srt"
                        spec.url.contains(".ass", ignoreCase = true) ||
                            spec.url.contains(".ssa", ignoreCase = true) ||
                            textPreview.contains("[Script Info]", ignoreCase = true) -> "ass"
                        spec.url.contains(".vtt", ignoreCase = true) ||
                            textPreview.contains("WEBVTT", ignoreCase = true) -> "vtt"
                        else -> "vtt"
                    }

                    val finalBytes = if (textPreview.contains("#EXTM3U") && spec.url.contains(".m3u8", ignoreCase = true)) {
                        val playlist = HlsPlaylistParser.parseMediaPlaylist(rawBody.decodeToString(), resp.request.url.toString())
                        val sb = StringBuilder("WEBVTT\n\n")
                        playlist.segments.forEach { seg ->
                            fetchSmallBytes(client, seg.url, mergedHeaders)?.decodeToString()?.let { chunk ->
                                if (!HlsPlaylistParser.looksLikeHtmlDocument(chunk)) {
                                    val cleaned = chunk.replaceFirst(Regex("^WEBVTT[^\\n]*\\n*"), "").trim()
                                    if (cleaned.isNotEmpty()) {
                                        sb.append(cleaned).append("\n\n")
                                    }
                                }
                            }
                        }
                        sb.toString().toByteArray()
                    } else {
                        rawBody
                    }

                    if (finalBytes.isNotEmpty()) {
                        val outFile = File(subsDir, "sub_$idx.$ext")
                        outFile.writeBytes(finalBytes)
                        result.add(
                            DownloadedSubtitle(
                                id = spec.id,
                                label = spec.label,
                                language = spec.language,
                                localPath = outFile.absolutePath,
                                mimeType = if (ext == "srt") "application/x-subrip" else if (ext == "ass") "text/x-ssa" else "text/vtt"
                            )
                        )
                    }
                }
            }
        }
        return result
    }

    private fun downloadProgressiveMedia(
        client: OkHttpClient,
        item: DownloadItem,
        itemDir: File,
        savedSubtitles: List<DownloadedSubtitle>
    ) {
        val ext = guessVideoExtension(item.mediaPlaylistUrl, item.mimeType)
        val targetFile = File(itemDir, "media.$ext")
        val existingBytes = if (targetFile.exists()) targetFile.length().coerceAtLeast(0L) else 0L

        val reqBuilder = Request.Builder()
            .url(item.mediaPlaylistUrl)
            .apply {
                item.headers.forEach { (k, v) ->
                    if (k.isNotBlank() && v.isNotBlank()) header(k, v)
                }
            }
            .get()

        if (existingBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("Server returned HTTP ${resp.code}")
            }
            val contentType = resp.header("Content-Type")?.lowercase(Locale.US).orEmpty()
            if (contentType.contains("text/html")) {
                error("Server returned HTML page instead of video stream")
            }

            val isResume = resp.code == 206 && existingBytes > 0L
            val contentRangeTotal = resp.header("Content-Range")
                ?.substringAfter('/')
                ?.trim()
                ?.toLongOrNull()
                ?.takeIf { it > 0L }
            val contentLen = resp.header("Content-Length")?.toLongOrNull() ?: -1L
            val totalBytes = when {
                contentRangeTotal != null -> contentRangeTotal
                isResume && contentLen > 0L -> existingBytes + contentLen
                contentLen > 0L -> contentLen
                else -> item.totalBytes
            }

            val body = resp.body ?: error("Empty response stream")
            var writtenBytes = if (isResume) existingBytes else 0L
            var lastTickMs = System.currentTimeMillis()
            var bytesSinceTick = 0L
            var lastSpeed = 0L

            FileOutputStream(targetFile, isResume).use { out ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    var checkedHeader = isResume
                    while (true) {
                        if (DownloadStore.getById(item.id)?.status != DownloadStatus.DOWNLOADING) {
                            throw CancellationException("Paused")
                        }
                        val read = input.read(buffer)
                        if (read == -1) break
                        if (!checkedHeader && read > 0) {
                            checkedHeader = true
                            val head = buffer.decodeToString(0, minOf(read, 512))
                            if (HlsPlaylistParser.looksLikeHtmlDocument(head, contentType)) {
                                error("Server returned an HTML error response")
                            }
                        }
                        out.write(buffer, 0, read)
                        writtenBytes += read
                        bytesSinceTick += read

                        val now = System.currentTimeMillis()
                        val elapsed = now - lastTickMs
                        if (elapsed >= 380L) {
                            lastSpeed = (bytesSinceTick * 1000L) / elapsed.coerceAtLeast(1L)
                            bytesSinceTick = 0L
                            lastTickMs = now
                            val frac = if (totalBytes > 0L) (writtenBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                            DownloadStore.updateItem(item.id, persistToDisk = false) {
                                it.copy(
                                    progress = frac,
                                    downloadedBytes = writtenBytes,
                                    totalBytes = totalBytes,
                                    speedBytesPerSec = lastSpeed
                                )
                            }
                            updateForegroundNotification(
                                item.title,
                                item.episodeLabel,
                                (frac * 100f).toInt(),
                                totalBytes <= 0L,
                                formatProgressSubtitle(writtenBytes, totalBytes, lastSpeed)
                            )
                        }
                    }
                }
            }

            val finalBytes = targetFile.length()
            if (finalBytes <= 0L) {
                error("Downloaded file was empty (0 bytes)")
            }
            val extractedDurationMs = extractLocalVideoDurationMs(targetFile.absolutePath)
            DownloadStore.updateItem(item.id, persistToDisk = true) {
                it.copy(
                    status = DownloadStatus.COMPLETED,
                    progress = 1f,
                    downloadedBytes = finalBytes,
                    totalBytes = finalBytes,
                    durationMs = extractedDurationMs,
                    speedBytesPerSec = 0L,
                    localMediaPath = targetFile.absolutePath,
                    subtitles = savedSubtitles,
                    errorMessage = null
                )
            }
        }
    }

    private suspend fun downloadDashMedia(
        client: OkHttpClient,
        item: DownloadItem,
        itemDir: File,
        savedSubtitles: List<DownloadedSubtitle>
    ) {
        val cleanMpdUrl = item.mediaPlaylistUrl.substringBefore(HlsPlaylistParser.DASH_REP_FRAGMENT)
        val wantedVideoRepId = item.mediaPlaylistUrl
            .substringAfter(HlsPlaylistParser.DASH_REP_FRAGMENT, "")
            .takeIf { it.isNotBlank() }
        val wantedAudioRepId = item.audioPlaylistUrl
            ?.substringAfter(HlsPlaylistParser.DASH_REP_FRAGMENT, "")
            ?.takeIf { it.isNotBlank() }

        val mpdXml = fetchSmallBytesStrict(client, cleanMpdUrl, item.headers).decodeToString()
        val manifest = HlsPlaylistParser.parseDashManifest(mpdXml, cleanMpdUrl, item.headers)
        val videoRep = manifest.videoReps.firstOrNull { it.id == wantedVideoRepId }
            ?: manifest.videoReps.maxByOrNull { it.height.toLong() * 100_000_000L + it.bandwidth }
            ?: error("No downloadable DASH video stream found in MPD")

        val audioRep = if (wantedAudioRepId != null) {
            manifest.audioReps.firstOrNull { it.id == wantedAudioRepId }
        } else {
            manifest.audioReps.firstOrNull()
        }

        val videoDir = File(itemDir, "dash_video").apply { if (!exists()) mkdirs() }
        val audioDir = if (audioRep != null) File(itemDir, "dash_audio").apply { if (!exists()) mkdirs() } else null

        val videoSegs = if (!videoRep.progressiveUrl.isNullOrBlank() && videoRep.segments.isEmpty()) {
            listOf(DashSegmentRef(0, videoRep.progressiveUrl, null))
        } else {
            videoRep.segments
        }
        val audioSegs = if (audioRep != null) {
            if (!audioRep.progressiveUrl.isNullOrBlank() && audioRep.segments.isEmpty()) {
                listOf(DashSegmentRef(0, audioRep.progressiveUrl, null))
            } else {
                audioRep.segments
            }
        } else {
            emptyList()
        }

        val totalSegments = videoSegs.size + audioSegs.size +
            (if (!videoRep.initUrl.isNullOrBlank()) 1 else 0) +
            (if (audioRep != null && !audioRep.initUrl.isNullOrBlank()) 1 else 0)

        val completedCount = AtomicInteger(0)
        val downloadedBytes = AtomicLong(0L)
        val lastTickMs = AtomicLong(System.currentTimeMillis())
        val bytesWindow = AtomicLong(0L)

        fun reportDashProgress(delta: Long) {
            val totalB = downloadedBytes.addAndGet(delta)
            val done = completedCount.incrementAndGet()
            bytesWindow.addAndGet(delta)
            val now = System.currentTimeMillis()
            val prev = lastTickMs.get()
            val elapsed = now - prev
            val frac = (done.toFloat() / totalSegments.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
            if (elapsed >= 350L && lastTickMs.compareAndSet(prev, now)) {
                val spd = (bytesWindow.getAndSet(0L) * 1000L) / elapsed.coerceAtLeast(1L)
                DownloadStore.updateItem(item.id, persistToDisk = false) {
                    it.copy(
                        progress = frac,
                        downloadedBytes = totalB,
                        completedSegments = done,
                        totalSegments = totalSegments,
                        speedBytesPerSec = spd
                    )
                }
                updateForegroundNotification(
                    item.title,
                    item.episodeLabel,
                    (frac * 100f).toInt(),
                    false,
                    "${done}/${totalSegments} segments · ${formatBytesCompact(totalB)} · ${formatSpeedCompact(spd)}"
                )
            }
        }

        val semaphore = Semaphore(3)

        suspend fun fetchRepToSingleFile(
            rep: DashRepresentationPlan,
            segs: List<DashSegmentRef>,
            dir: File,
            outFile: File
        ) {
            val initFile = File(dir, "init.bin")
            if (!rep.initUrl.isNullOrBlank()) {
                if (!initFile.exists() || initFile.length() == 0L) {
                    val b = downloadSegmentWithRetry(client, rep.initUrl, item.headers, rep.initRange)
                    initFile.writeBytes(b)
                    reportDashProgress(initFile.length())
                } else {
                    completedCount.incrementAndGet()
                    downloadedBytes.addAndGet(initFile.length())
                }
            }

            coroutineScope {
                segs.map { seg ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            if (DownloadStore.getById(item.id)?.status != DownloadStatus.DOWNLOADING) {
                                throw CancellationException("Paused")
                            }
                            val f = File(dir, String.format(Locale.US, "seg_%05d.m4s", seg.index))
                            if (!f.exists() || f.length() == 0L) {
                                val b = downloadSegmentWithRetry(client, seg.url, item.headers, seg.byteRange)
                                val tmp = File(dir, "${f.name}.tmp")
                                tmp.writeBytes(b)
                                if (f.exists()) f.delete()
                                tmp.renameTo(f)
                                reportDashProgress(f.length())
                            } else {
                                completedCount.incrementAndGet()
                                downloadedBytes.addAndGet(f.length())
                            }
                        }
                    }
                }.awaitAll()
            }

            FileOutputStream(outFile, false).use { out ->
                if (!rep.initUrl.isNullOrBlank() && initFile.exists()) {
                    initFile.inputStream().use { it.copyTo(out) }
                }
                segs.sortedBy { it.index }.forEach { seg ->
                    val f = File(dir, String.format(Locale.US, "seg_%05d.m4s", seg.index))
                    if (f.exists()) {
                        f.inputStream().use { it.copyTo(out) }
                    }
                }
            }
        }

        val videoFile = File(itemDir, "dash_video_stream.mp4")
        fetchRepToSingleFile(videoRep, videoSegs, videoDir, videoFile)

        var audioFile: File? = null
        if (audioRep != null && audioDir != null && audioSegs.isNotEmpty()) {
            audioFile = File(itemDir, "dash_audio_stream.m4a")
            fetchRepToSingleFile(audioRep, audioSegs, audioDir, audioFile)
        }

        // Clean segment staging folders once concatenated into continuous MP4 track files
        videoDir.deleteRecursively()
        audioDir?.deleteRecursively()

        val finalPlayableFile: File
        var finalIsDash = false
        var finalMime = "video/mp4"

        if (audioFile != null && audioFile.exists() && audioFile.length() > 0L) {
            val muxedTarget = File(itemDir, "media.mp4")
            val muxedOk = muxMp4Tracks(videoFile, audioFile, muxedTarget)
            if (muxedOk && muxedTarget.length() > 0L) {
                videoFile.delete()
                audioFile.delete()
                finalPlayableFile = muxedTarget
            } else {
                // Fallback: retain video + audio with a self-contained local VoD MPD
                val mpdLocal = File(itemDir, "index.mpd")
                val durIso = if (manifest.durationMs > 0L) {
                    val secs = manifest.durationMs / 1000.0
                    String.format(Locale.US, "PT%.3fS", secs)
                } else {
                    "PT0S"
                }
                mpdLocal.writeText(
                    buildString {
                        appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
                        appendLine("""<MPD xmlns="urn:mpeg:dash:schema:mpd:2011" type="static" mediaPresentationDuration="$durIso" profiles="urn:mpeg:dash:profile:isoff-on-demand:2011">""")
                        appendLine("""  <Period>""")
                        appendLine("""    <AdaptationSet mimeType="${videoRep.mimeType}" contentType="video">""")
                        appendLine("""      <Representation id="v0" bandwidth="${videoRep.bandwidth.coerceAtLeast(1000000)}">""")
                        appendLine("""        <BaseURL>${videoFile.name}</BaseURL>""")
                        appendLine("""      </Representation>""")
                        appendLine("""    </AdaptationSet>""")
                        appendLine("""    <AdaptationSet mimeType="${audioRep!!.mimeType}" contentType="audio">""")
                        appendLine("""      <Representation id="a0" bandwidth="${audioRep.bandwidth.coerceAtLeast(128000)}">""")
                        appendLine("""        <BaseURL>${audioFile.name}</BaseURL>""")
                        appendLine("""      </Representation>""")
                        appendLine("""    </AdaptationSet>""")
                        appendLine("""  </Period>""")
                        appendLine("""</MPD>""")
                    }
                )
                finalPlayableFile = mpdLocal
                finalIsDash = true
                finalMime = "application/dash+xml"
            }
        } else {
            val mediaTarget = File(itemDir, "media.mp4")
            if (mediaTarget.exists()) mediaTarget.delete()
            videoFile.renameTo(mediaTarget)
            finalPlayableFile = mediaTarget
        }

        val finalSize = calculateDirBytes(itemDir)
        val extractedDurationMs = manifest.durationMs.takeIf { it > 0L }
            ?: extractLocalVideoDurationMs(finalPlayableFile.absolutePath)

        DownloadStore.updateItem(item.id, persistToDisk = true) {
            it.copy(
                status = DownloadStatus.COMPLETED,
                progress = 1f,
                downloadedBytes = finalSize,
                totalBytes = finalSize,
                completedSegments = totalSegments,
                totalSegments = totalSegments,
                durationMs = extractedDurationMs,
                isDash = finalIsDash,
                mimeType = finalMime,
                speedBytesPerSec = 0L,
                localMediaPath = finalPlayableFile.absolutePath,
                subtitles = savedSubtitles,
                errorMessage = null
            )
        }
    }

    private fun muxMp4Tracks(videoFile: File, audioFile: File, outFile: File): Boolean {
        var videoExtractor: MediaExtractor? = null
        var audioExtractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        return runCatching {
            videoExtractor = MediaExtractor().apply { setDataSource(videoFile.absolutePath) }
            audioExtractor = MediaExtractor().apply { setDataSource(audioFile.absolutePath) }

            val vIdx = (0 until videoExtractor!!.trackCount).firstOrNull {
                videoExtractor!!.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return false
            val aIdx = (0 until audioExtractor!!.trackCount).firstOrNull {
                audioExtractor!!.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return false

            videoExtractor!!.selectTrack(vIdx)
            audioExtractor!!.selectTrack(aIdx)

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxVideoTrack = muxer!!.addTrack(videoExtractor!!.getTrackFormat(vIdx))
            val muxAudioTrack = muxer!!.addTrack(audioExtractor!!.getTrackFormat(aIdx))
            muxer!!.start()

            val bufSize = 1024 * 1024
            val buffer = ByteBuffer.allocate(bufSize)
            val info = MediaCodec.BufferInfo()

            fun copyTrack(extractor: MediaExtractor, outTrack: Int) {
                while (true) {
                    val sampleSize = extractor.readSampleData(buffer, 0)
                    if (sampleSize < 0) break
                    info.offset = 0
                    info.size = sampleSize
                    info.presentationTimeUs = extractor.sampleTime
                    info.flags = extractor.sampleFlags
                    muxer!!.writeSampleData(outTrack, buffer, info)
                    extractor.advance()
                }
            }

            copyTrack(videoExtractor!!, muxVideoTrack)
            copyTrack(audioExtractor!!, muxAudioTrack)
            true
        }.getOrDefault(false).also { ok ->
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { videoExtractor?.release() }
            runCatching { audioExtractor?.release() }
            if (!ok) runCatching { outFile.delete() }
        }
    }

    private suspend fun downloadHlsMedia(
        client: OkHttpClient,
        item: DownloadItem,
        itemDir: File,
        savedSubtitles: List<DownloadedSubtitle>
    ) {
        val videoText = fetchSmallBytesStrict(client, item.mediaPlaylistUrl, item.headers).decodeToString()
        if (!videoText.contains("#EXTM3U", ignoreCase = true)) {
            error("Server returned invalid HLS playlist")
        }
        val videoPlaylist = HlsPlaylistParser.parseMediaPlaylist(videoText, item.mediaPlaylistUrl)
        if (videoPlaylist.segments.isEmpty()) {
            error("Playlist contains zero segments")
        }

        val audioPlaylist = item.audioPlaylistUrl?.takeIf { it.isNotBlank() }?.let { aUrl ->
            fetchSmallBytes(client, aUrl, item.headers)?.decodeToString()?.let { aText ->
                HlsPlaylistParser.parseMediaPlaylist(aText, aUrl)
            }?.takeIf { it.segments.isNotEmpty() }
        }

        val videoDir = File(itemDir, "video").apply { if (!exists()) mkdirs() }
        val audioDir = if (audioPlaylist != null) File(itemDir, "audio").apply { if (!exists()) mkdirs() } else null

        val totalSegments = videoPlaylist.segments.size + (audioPlaylist?.segments?.size ?: 0)
        val completedCount = AtomicInteger(0)
        val downloadedBytes = AtomicLong(0L)

        videoPlaylist.segments.forEach { seg ->
            val segFile = File(videoDir, segmentFileName(seg.index, seg.url, "ts"))
            if (segFile.exists() && segFile.length() > 0L) {
                completedCount.incrementAndGet()
                downloadedBytes.addAndGet(segFile.length())
            }
        }
        audioPlaylist?.segments?.forEach { seg ->
            val segFile = File(audioDir!!, segmentFileName(seg.index, seg.url, "aac"))
            if (segFile.exists() && segFile.length() > 0L) {
                completedCount.incrementAndGet()
                downloadedBytes.addAndGet(segFile.length())
            }
        }

        val videoKeyMap = ConcurrentHashMap<String, String>()
        val videoInitMap = ConcurrentHashMap<String, String>()
        downloadAuxiliaryHlsAssets(client, item.headers, videoPlaylist, videoDir, videoKeyMap, videoInitMap)

        val audioKeyMap = ConcurrentHashMap<String, String>()
        val audioInitMap = ConcurrentHashMap<String, String>()
        if (audioPlaylist != null && audioDir != null) {
            downloadAuxiliaryHlsAssets(client, item.headers, audioPlaylist, audioDir, audioKeyMap, audioInitMap)
        }

        val lastTickMs = AtomicLong(System.currentTimeMillis())
        val bytesWindow = AtomicLong(0L)

        fun reportHlsProgress(deltaBytes: Long) {
            val totalB = downloadedBytes.addAndGet(deltaBytes)
            val done = completedCount.incrementAndGet()
            bytesWindow.addAndGet(deltaBytes)

            val now = System.currentTimeMillis()
            val prev = lastTickMs.get()
            val elapsed = now - prev
            val frac = (done.toFloat() / totalSegments.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

            if (elapsed >= 350L && lastTickMs.compareAndSet(prev, now)) {
                val spd = (bytesWindow.getAndSet(0L) * 1000L) / elapsed.coerceAtLeast(1L)
                DownloadStore.updateItem(item.id, persistToDisk = false) {
                    it.copy(
                        progress = frac,
                        downloadedBytes = totalB,
                        completedSegments = done,
                        totalSegments = totalSegments,
                        speedBytesPerSec = spd
                    )
                }
                updateForegroundNotification(
                    item.title,
                    item.episodeLabel,
                    (frac * 100f).toInt(),
                    false,
                    "${done}/${totalSegments} segments · ${formatBytesCompact(totalB)} · ${formatSpeedCompact(spd)}"
                )
            }
        }

        val semaphore = Semaphore(3)

        coroutineScope {
            val videoJobs = videoPlaylist.segments.map { seg ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        if (DownloadStore.getById(item.id)?.status != DownloadStatus.DOWNLOADING) {
                            throw CancellationException("Paused")
                        }
                        val outFile = File(videoDir, segmentFileName(seg.index, seg.url, "ts"))
                        if (!outFile.exists() || outFile.length() == 0L) {
                            val bytes = downloadSegmentWithRetry(client, seg.url, item.headers, seg.byteRange)
                            val tmp = File(videoDir, "${outFile.name}.tmp")
                            tmp.writeBytes(bytes)
                            if (outFile.exists()) outFile.delete()
                            tmp.renameTo(outFile)
                            reportHlsProgress(outFile.length())
                        }
                    }
                }
            }
            videoJobs.awaitAll()

            if (audioPlaylist != null && audioDir != null) {
                val audioJobs = audioPlaylist.segments.map { seg ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            if (DownloadStore.getById(item.id)?.status != DownloadStatus.DOWNLOADING) {
                                throw CancellationException("Paused")
                            }
                            val outFile = File(audioDir, segmentFileName(seg.index, seg.url, "aac"))
                            if (!outFile.exists() || outFile.length() == 0L) {
                                val bytes = downloadSegmentWithRetry(client, seg.url, item.headers, seg.byteRange)
                                val tmp = File(audioDir, "${outFile.name}.tmp")
                                tmp.writeBytes(bytes)
                                if (outFile.exists()) outFile.delete()
                                tmp.renameTo(outFile)
                                reportHlsProgress(outFile.length())
                            }
                        }
                    }
                }
                audioJobs.awaitAll()
            }
        }

        val entryPlaylistFile: File
        if (audioPlaylist != null && audioDir != null) {
            val videoM3u8 = File(videoDir, "video.m3u8")
            videoM3u8.writeText(
                buildRewrittenMediaPlaylist(
                    playlist = videoPlaylist,
                    keyFileNames = videoKeyMap,
                    initFileNames = videoInitMap,
                    defaultExt = "ts"
                )
            )
            val audioM3u8 = File(audioDir, "audio.m3u8")
            audioM3u8.writeText(
                buildRewrittenMediaPlaylist(
                    playlist = audioPlaylist,
                    keyFileNames = audioKeyMap,
                    initFileNames = audioInitMap,
                    defaultExt = "aac"
                )
            )
            entryPlaylistFile = File(itemDir, "index.m3u8")
            val audLabel = item.audioLabel?.replace("\"", "") ?: "Audio"
            entryPlaylistFile.writeText(
                buildString {
                    appendLine("#EXTM3U")
                    appendLine("#EXT-X-VERSION:4")
                    appendLine("#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"aud\",NAME=\"$audLabel\",DEFAULT=YES,AUTOSELECT=YES,URI=\"audio/audio.m3u8\"")
                    appendLine("#EXT-X-STREAM-INF:BANDWIDTH=4000000,AUDIO=\"aud\"")
                    appendLine("video/video.m3u8")
                }
            )
        } else {
            val mediaPlaylistFile = File(videoDir, "index.m3u8")
            mediaPlaylistFile.writeText(
                buildRewrittenMediaPlaylist(
                    playlist = videoPlaylist,
                    keyFileNames = videoKeyMap,
                    initFileNames = videoInitMap,
                    defaultExt = "ts"
                )
            )
            entryPlaylistFile = mediaPlaylistFile
        }

        val finalSize = calculateDirBytes(itemDir)
        DownloadStore.updateItem(item.id, persistToDisk = true) {
            it.copy(
                status = DownloadStatus.COMPLETED,
                progress = 1f,
                downloadedBytes = finalSize,
                totalBytes = finalSize,
                completedSegments = totalSegments,
                totalSegments = totalSegments,
                durationMs = videoPlaylist.totalDurationMs,
                speedBytesPerSec = 0L,
                localMediaPath = entryPlaylistFile.absolutePath,
                subtitles = savedSubtitles,
                errorMessage = null
            )
        }
    }

    private fun downloadAuxiliaryHlsAssets(
        client: OkHttpClient,
        headers: Map<String, String>,
        playlist: ParsedHlsMediaPlaylist,
        targetDir: File,
        keyMap: MutableMap<String, String>,
        initMap: MutableMap<String, String>
    ) {
        val uniqueKeys = playlist.segments.mapNotNull { it.keyUrl }.distinct()
        uniqueKeys.forEachIndexed { idx, keyUrl ->
            val fname = "key_$idx.key"
            val f = File(targetDir, fname)
            if (!f.exists() || f.length() == 0L) {
                val bytes = fetchSmallBytes(client, keyUrl, headers)
                if (bytes != null && bytes.isNotEmpty()) {
                    f.writeBytes(bytes)
                }
            }
            if (f.exists() && f.length() > 0L) {
                keyMap[keyUrl] = fname
            }
        }

        val uniqueInits = playlist.segments.mapNotNull { it.initMapUrl }.distinct()
        uniqueInits.forEachIndexed { idx, initUrl ->
            val fname = "init_$idx.mp4"
            val f = File(targetDir, fname)
            if (!f.exists() || f.length() == 0L) {
                val bytes = fetchSmallBytes(client, initUrl, headers)
                if (bytes != null && bytes.isNotEmpty()) {
                    f.writeBytes(bytes)
                }
            }
            if (f.exists() && f.length() > 0L) {
                initMap[initUrl] = fname
            }
        }
    }

    private fun buildRewrittenMediaPlaylist(
        playlist: ParsedHlsMediaPlaylist,
        keyFileNames: Map<String, String>,
        initFileNames: Map<String, String>,
        defaultExt: String
    ): String {
        val sb = StringBuilder()
        sb.appendLine("#EXTM3U")
        sb.appendLine("#EXT-X-VERSION:${playlist.version}")
        sb.appendLine("#EXT-X-TARGETDURATION:${playlist.targetDuration}")
        sb.appendLine("#EXT-X-MEDIA-SEQUENCE:${playlist.mediaSequence}")
        sb.appendLine("#EXT-X-PLAYLIST-TYPE:VOD")

        var lastKeyUrl: String? = null
        var lastInitUrl: String? = null

        playlist.segments.forEach { seg ->
            if (seg.isDiscontinuity) {
                sb.appendLine("#EXT-X-DISCONTINUITY")
            }
            val keyUrl = seg.keyUrl
            if (keyUrl != null && keyUrl != lastKeyUrl) {
                val localKey = keyFileNames[keyUrl]
                if (localKey != null) {
                    val ivAttr = seg.keyIv?.let { ",IV=$it" }.orEmpty()
                    sb.appendLine("#EXT-X-KEY:METHOD=${seg.keyMethod ?: "AES-128"},URI=\"$localKey\"$ivAttr")
                }
                lastKeyUrl = keyUrl
            }
            val initUrl = seg.initMapUrl
            if (initUrl != null && initUrl != lastInitUrl) {
                val localInit = initFileNames[initUrl]
                if (localInit != null) {
                    sb.appendLine("#EXT-X-MAP:URI=\"$localInit\"")
                }
                lastInitUrl = initUrl
            }
            sb.appendLine(seg.titleLine)
            sb.appendLine(segmentFileName(seg.index, seg.url, defaultExt))
        }

        sb.appendLine("#EXT-X-ENDLIST")
        return sb.toString()
    }

    private fun downloadSegmentWithRetry(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>,
        byteRange: String?
    ): ByteArray {
        var lastErr: Throwable? = null
        repeat(2) {
            try {
                val reqBuilder = Request.Builder()
                    .url(url)
                    .apply {
                        headers.forEach { (k, v) ->
                            if (k.isNotBlank() && v.isNotBlank()) header(k, v)
                        }
                        if (!byteRange.isNullOrBlank()) {
                            parseHlsOrDashByteRange(byteRange)?.let { (len, offset) ->
                                header("Range", "bytes=$offset-${offset + len - 1}")
                            }
                        }
                    }
                    .get()
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("Segment HTTP ${resp.code}")
                    }
                    return resp.body?.bytes() ?: error("Empty segment")
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                lastErr = t
            }
        }
        throw lastErr ?: IllegalStateException("Segment download failed")
    }

    private fun parseHlsOrDashByteRange(raw: String): Pair<Long, Long>? {
        return if (raw.contains('-')) {
            val parts = raw.split('-')
            val start = parts.getOrNull(0)?.trim()?.toLongOrNull() ?: return null
            val end = parts.getOrNull(1)?.trim()?.toLongOrNull() ?: return null
            if (end < start) return null
            (end - start + 1L) to start
        } else {
            val parts = raw.split('@')
            val len = parts.getOrNull(0)?.trim()?.toLongOrNull() ?: return null
            val off = parts.getOrNull(1)?.trim()?.toLongOrNull() ?: 0L
            len to off
        }
    }

    private fun fetchSmallBytesStrict(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>
    ): ByteArray {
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
            if (!resp.isSuccessful) error("Manifest returned HTTP ${resp.code}")
            val bytes = resp.body?.bytes() ?: error("Empty manifest response")
            if (bytes.isEmpty()) error("Empty manifest response")
            val head = bytes.decodeToString(0, minOf(bytes.size, 512))
            if (HlsPlaylistParser.looksLikeHtmlDocument(head, resp.header("Content-Type").orEmpty())) {
                error("Server returned an HTML error page instead of manifest")
            }
            return bytes
        }
    }

    private fun fetchSmallBytes(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>
    ): ByteArray? {
        return runCatching {
            fetchSmallBytesStrict(client, url, headers)
        }.getOrNull()
    }

    private fun segmentFileName(index: Int, url: String, defaultExt: String): String {
        val clean = url.substringBefore('?').substringBefore('#')
        val ext = clean.substringAfterLast('.', "").lowercase(Locale.US)
            .takeIf { it.length in 2..4 && it.all { ch -> ch.isLetterOrDigit() } }
            ?: defaultExt
        return String.format(Locale.US, "seg_%05d.%s", index, ext)
    }

    private fun guessVideoExtension(url: String, mimeType: String?): String {
        val clean = url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        return when {
            clean.endsWith(".mkv") || mimeType?.contains("matroska", true) == true -> "mkv"
            clean.endsWith(".webm") || mimeType?.contains("webm", true) == true -> "webm"
            clean.endsWith(".mov") -> "mov"
            clean.endsWith(".ts") -> "ts"
            else -> "mp4"
        }
    }

    private fun calculateDirBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private fun extractLocalVideoDurationMs(path: String): Long {
        val retriever = android.media.MediaMetadataRetriever()
        return runCatching {
            retriever.setDataSource(path)
            retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L
        }.getOrDefault(0L).also {
            runCatching { retriever.release() }
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Offline Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows progress for active media downloads"
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(ch)
        }
    }

    private fun startForegroundSafe(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun updateForegroundNotification(
        title: String,
        episodeLabel: String?,
        progressPct: Int,
        indeterminate: Boolean,
        detail: String
    ) {
        val header = if (!episodeLabel.isNullOrBlank()) "$title · $episodeLabel" else title
        val notif = buildNotification(
            title = header,
            text = detail,
            progress = progressPct,
            indeterminate = indeterminate
        )
        runCatching { notificationManager.notify(NOTIF_ID, notif) }
    }

    private fun buildNotification(
        title: String,
        text: String,
        progress: Int,
        indeterminate: Boolean
    ): Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
        if (progress in 0..100 || indeterminate) {
            builder.setProgress(100, progress.coerceIn(0, 100), indeterminate)
        }
        return builder.build()
    }

    private fun formatProgressSubtitle(downloaded: Long, total: Long, speed: Long): String {
        val d = formatBytesCompact(downloaded)
        val t = if (total > 0L) " / ${formatBytesCompact(total)}" else ""
        val s = if (speed > 0L) " · ${formatSpeedCompact(speed)}" else ""
        return "$d$t$s"
    }
}

fun formatBytesCompact(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        else -> String.format(Locale.US, "%.0f KB", kb)
    }
}

fun formatSpeedCompact(bytesPerSec: Long): String {
    if (bytesPerSec <= 0L) return "0 KB/s"
    val kb = bytesPerSec / 1024.0
    val mb = kb / 1024.0
    return if (mb >= 1.0) String.format(Locale.US, "%.1f MB/s", mb)
    else String.format(Locale.US, "%.0f KB/s", kb)
}
