package com.xtsream.app.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.xtsream.provider.controller.ProviderController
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
        const val ACTION_PROCESS_QUEUE = "com.xtsream.app.download.PROCESS_QUEUE"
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

    private fun ensureQueueProcessing() {
        if (queueRunnerJob?.isActive == true) return
        queueRunnerJob = serviceScope.launch {
            try {
                while (true) {
                    val next = DownloadStore.downloads.value.lastOrNull {
                        it.status == DownloadStatus.QUEUED
                    } ?: break
                    runDownloadItem(next)
                }
            } finally {
                ServiceCompat.stopForeground(this@XtreamDownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private suspend fun runDownloadItem(initialItem: DownloadItem) {
        val id = initialItem.id
        val job = coroutineContext[Job]
        if (job != null) {
            DownloadManagerController.registerJob(id, job)
        }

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

            if (initialItem.isHls) {
                downloadHlsMedia(client, initialItem, itemDir, savedSubtitles)
            } else {
                downloadProgressiveMedia(client, initialItem, itemDir, savedSubtitles)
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
                    .url(spec.url)
                    .apply {
                        mergedHeaders.forEach { (k, v) ->
                            if (k.isNotBlank() && v.isNotBlank()) header(k, v)
                        }
                    }
                    .get()
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val rawBody = resp.body?.bytes() ?: return@use
                    val textPreview = rawBody.decodeToString(0, minOf(rawBody.size, 512))
                    val ext = when {
                        spec.url.contains(".srt", ignoreCase = true) ||
                            spec.mimeType?.contains("subrip", ignoreCase = true) == true -> "srt"
                        spec.url.contains(".ass", ignoreCase = true) -> "ass"
                        spec.url.contains(".vtt", ignoreCase = true) ||
                            textPreview.contains("WEBVTT", ignoreCase = true) -> "vtt"
                        else -> "vtt"
                    }

                    val finalBytes = if (textPreview.contains("#EXTM3U") && spec.url.contains(".m3u8", ignoreCase = true)) {
                        val playlist = HlsPlaylistParser.parseMediaPlaylist(rawBody.decodeToString(), resp.request.url.toString())
                        val sb = StringBuilder("WEBVTT\n\n")
                        playlist.segments.forEach { seg ->
                            fetchSmallBytes(client, seg.url, mergedHeaders)?.decodeToString()?.let { chunk ->
                                val cleaned = chunk.replaceFirst(Regex("^WEBVTT[^\\n]*\\n*"), "").trim()
                                if (cleaned.isNotEmpty()) {
                                    sb.append(cleaned).append("\n\n")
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
            val isResume = resp.code == 206 && existingBytes > 0L
            val contentLen = resp.header("Content-Length")?.toLongOrNull() ?: -1L
            val totalBytes = when {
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
                    while (true) {
                        if (DownloadStore.getById(item.id)?.status != DownloadStatus.DOWNLOADING) {
                            throw CancellationException("Paused")
                        }
                        val read = input.read(buffer)
                        if (read == -1) break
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

            val extractedDurationMs = extractLocalVideoDurationMs(targetFile.absolutePath)
            val finalBytes = targetFile.length()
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

    private suspend fun downloadHlsMedia(
        client: OkHttpClient,
        item: DownloadItem,
        itemDir: File,
        savedSubtitles: List<DownloadedSubtitle>
    ) {
        val videoText = fetchSmallBytes(client, item.mediaPlaylistUrl, item.headers)?.decodeToString()
            ?: error("Could not download HLS playlist")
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

        // Pre-count completed segments if resuming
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
        val speedHold = AtomicLong(0L)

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
                speedHold.set(spd)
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
                            parseHlsByteRange(byteRange)?.let { (len, offset) ->
                                header("Range", "bytes=$offset-${offset + len - 1}")
                            }
                        }
                    }
                    .get()
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("Segment HTTP ${resp.code}")
                    }
                    return resp.body?.bytes() ?: ByteArray(0)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                lastErr = t
            }
        }
        throw lastErr ?: IllegalStateException("Segment download failed")
    }

    private fun parseHlsByteRange(raw: String): Pair<Long, Long>? {
        val parts = raw.split('@')
        val len = parts.getOrNull(0)?.trim()?.toLongOrNull() ?: return null
        val off = parts.getOrNull(1)?.trim()?.toLongOrNull() ?: 0L
        return len to off
    }

    private fun fetchSmallBytes(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String>
    ): ByteArray? {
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
                resp.body?.bytes()
            }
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
