package wot.kairo.player.engine

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionManager
import org.libtorrent4j.SessionParams
import org.libtorrent4j.SettingsPack
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class TorrentStreamSession(
    val localStreamUrl: String,
    val mimeType: String?,
    val fileName: String,
    val fileSize: Long
)

class TorrentStreamManager(
    context: Context,
    private val onStatusUpdate: (String?) -> Unit
) {
    companion object {
        private const val TAG = "TorrentStreamManager"
        private val VIDEO_EXTENSIONS = setOf("mkv", "mp4", "m4v", "webm", "avi", "mov", "ts")
        private val DEFAULT_TRACKERS = listOf(
            "udp://tracker.opentrackr.org:1337/announce",
            "udp://open.stealth.si:80/announce",
            "udp://tracker.torrent.eu.org:451/announce",
            "udp://exodus.desync.com:6969/announce",
            "udp://tracker.moeking.me:6969/announce",
            "http://tracker.opentrackr.org:1337/announce"
        )
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clientExecutor = Executors.newCachedThreadPool { r ->
        Thread(r, "TorrentHttpClient").apply { isDaemon = true }
    }

    private var sessionManager: SessionManager? = null
    private var activeHandle: TorrentHandle? = null
    private var activeTorrentInfo: TorrentInfo? = null
    private var activeFileIndex: Int = 0
    private var activeDiskFile: File? = null
    private var activeFileSize: Long = 0L
    private var activeMimeType: String? = null
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private var monitorJob: Job? = null
    private val sessionSeq = AtomicInteger(0)
    private val isStopped = AtomicBoolean(false)

    private val torrentWorkDir: File
        get() = File(appContext.cacheDir, "torrent_tmp").apply { mkdirs() }

    suspend fun startStream(
        streamUrl: String,
        infoHash: String?,
        fileIdx: Int?,
        sources: List<String>
    ): Result<TorrentStreamSession> = withContext(Dispatchers.IO) {
        val currentSeq = sessionSeq.incrementAndGet()
        stopActiveStreamOnly()
        isStopped.set(false)

        val magnet = buildMagnetUri(streamUrl, infoHash, sources)
            ?: return@withContext Result.failure(IllegalArgumentException("Missing valid torrent magnet or infoHash."))

        return@withContext runCatching {
            val session = ensureSessionStarted()
            onStatusUpdate("Fetching torrent metadata...")

            val metaBytes = session.fetchMagnet(magnet, 28, torrentWorkDir)
            if (isStopped.get() || sessionSeq.get() != currentSeq) {
                error("Torrent stream cancelled")
            }
            if (metaBytes == null || metaBytes.isEmpty()) {
                error("No torrent metadata received from peers or DHT.")
            }

            val ti = TorrentInfo.bdecode(metaBytes)
            val chosenIdx = pickTargetFileIndex(ti, fileIdx)
            val files = ti.files()
            val filePath = files.filePath(chosenIdx)
            val fileSize = files.fileSize(chosenIdx).coerceAtLeast(1L)
            val ext = filePath.substringAfterLast('.', "").lowercase(Locale.ENGLISH)
            val mime = guessMimeType(ext)

            val torrentDir = File(torrentWorkDir, ti.infoHash().toHex()).apply { mkdirs() }
            session.download(ti, torrentDir)

            val handle = session.find(ti.infoHash())
                ?: error("Failed to attach torrent download handle.")

            val filePriorities = Array(files.numFiles()) { idx ->
                if (idx == chosenIdx) Priority.DEFAULT else Priority.IGNORE
            }
            handle.prioritizeFiles(filePriorities)
            handle.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)

            // Prioritize header & footer pieces immediately for container probing (MOOV/EBML Cues)
            val firstPiece = ti.mapFile(chosenIdx, 0L, 1).piece()
            val lastOffset = (fileSize - 1L).coerceAtLeast(0L)
            val lastPiece = ti.mapFile(chosenIdx, lastOffset, 1).piece()
            val headCount = minOf(4, (lastPiece - firstPiece + 1).coerceAtLeast(1))
            for (p in firstPiece until (firstPiece + headCount)) {
                handle.piecePriority(p, Priority.TOP_PRIORITY)
                handle.setPieceDeadline(p, 0)
            }
            if (lastPiece > firstPiece + headCount) {
                handle.piecePriority(lastPiece, Priority.TOP_PRIORITY)
                handle.setPieceDeadline(lastPiece, 150)
                if (lastPiece - 1 > firstPiece + headCount) {
                    handle.piecePriority(lastPiece - 1, Priority.SIX)
                }
            }

            val diskFile = File(torrentDir, filePath)
            activeHandle = handle
            activeTorrentInfo = ti
            activeFileIndex = chosenIdx
            activeDiskFile = diskFile
            activeFileSize = fileSize
            activeMimeType = mime

            // Start loopback HTTP range proxy
            val socket = ServerSocket(0, 24, InetAddress.getByName("127.0.0.1"))
            serverSocket = socket
            val port = socket.localPort
            startServerLoop(socket, currentSeq)

            // Pre-buffer initial piece window so ExoPlayer/FFmpeg opens cleanly
            onStatusUpdate("Connecting to torrent peers...")
            val warmStartDeadline = System.currentTimeMillis() + 18_000L
            while (System.currentTimeMillis() < warmStartDeadline &&
                !isStopped.get() &&
                sessionSeq.get() == currentSeq
            ) {
                if (handle.havePiece(firstPiece)) break
                val st = handle.status()
                onStatusUpdate(
                    "Buffering torrent (${st.numPeers()} peers, ${formatSpeed(st.downloadRate())})..."
                )
                delay(250L)
            }

            startMonitorLoop(currentSeq, handle)

            val safeName = filePath.substringAfterLast('/').ifBlank { "video.$ext" }
            val localUrl = "http://127.0.0.1:$port/${URLEncoder.encode(safeName, "UTF-8")}"
            TorrentStreamSession(
                localStreamUrl = localUrl,
                mimeType = mime,
                fileName = safeName,
                fileSize = fileSize
            )
        }.onFailure { err ->
            Log.e(TAG, "Torrent stream start failed", err)
            stopActiveStreamOnly()
        }
    }

    fun stop() {
        sessionSeq.incrementAndGet()
        isStopped.set(true)
        stopActiveStreamOnly()
    }

    fun release() {
        stop()
        runCatching { sessionManager?.stop() }
        sessionManager = null
        runCatching { clientExecutor.shutdownNow() }
        cleanupTempFiles()
    }

    fun cleanupTempFiles() {
        runCatching {
            val dir = File(appContext.cacheDir, "torrent_tmp")
            if (dir.exists()) dir.deleteRecursively()
        }
    }

    private fun ensureSessionStarted(): SessionManager {
        sessionManager?.let { existing ->
            if (existing.isRunning) return existing
        }
        val settings = SettingsPack().apply {
            connectionsLimit(120)
            activeDownloads(4)
            activeSeeds(0)
            uploadRateLimit(32 * 1024)
        }
        return SessionManager().apply {
            start(SessionParams(settings))
        }.also { sessionManager = it }
    }

    private fun stopActiveStreamOnly() {
        monitorJob?.cancel()
        monitorJob = null
        serverJob?.cancel()
        serverJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null

        val handle = activeHandle
        val session = sessionManager
        activeHandle = null
        activeTorrentInfo = null
        activeDiskFile = null
        activeFileSize = 0L
        activeMimeType = null

        if (handle != null && session != null && handle.isValid) {
            runCatching { session.remove(handle) }
        }
        onStatusUpdate(null)
    }

    private fun startMonitorLoop(seq: Int, handle: TorrentHandle) {
        monitorJob?.cancel()
        monitorJob = scope.launch {
            while (isActive && !isStopped.get() && sessionSeq.get() == seq) {
                if (!handle.isValid) break
                val st = handle.status()
                val pct = (st.progress() * 100f).toInt().coerceIn(0, 100)
                if (pct < 100) {
                    onStatusUpdate(
                        "Torrent: ${st.numPeers()} peers • ${formatSpeed(st.downloadRate())} ($pct%)"
                    )
                } else {
                    onStatusUpdate(null)
                    break
                }
                delay(1_200L)
            }
        }
    }

    private fun startServerLoop(socket: ServerSocket, seq: Int) {
        serverJob?.cancel()
        serverJob = scope.launch {
            while (isActive && !isStopped.get() && sessionSeq.get() == seq && !socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                clientExecutor.execute {
                    handleHttpClient(client, seq)
                }
            }
        }
    }

    private fun handleHttpClient(client: Socket, seq: Int) {
        client.use { sock ->
            runCatching {
                sock.soTimeout = 15_000
                val reader = sock.getInputStream().bufferedReader()
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(' ')
                val method = parts.getOrNull(0)?.uppercase(Locale.ENGLISH) ?: return

                var rangeHeader: String? = null
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) break
                    if (line.startsWith("Range:", ignoreCase = true)) {
                        rangeHeader = line.substringAfter(':').trim()
                    }
                }

                val ti = activeTorrentInfo ?: return
                val handle = activeHandle ?: return
                val totalSize = activeFileSize
                if (totalSize <= 0L) return

                var rangeStart = 0L
                var rangeEnd = totalSize - 1L
                var isPartial = false

                if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=", ignoreCase = true)) {
                    val spec = rangeHeader.substringAfter("bytes=").substringBefore(',').trim()
                    val dashIdx = spec.indexOf('-')
                    if (dashIdx >= 0) {
                        val sStr = spec.substring(0, dashIdx).trim()
                        val eStr = spec.substring(dashIdx + 1).trim()
                        if (sStr.isEmpty() && eStr.isNotEmpty()) {
                            val suffix = eStr.toLongOrNull() ?: 0L
                            rangeStart = (totalSize - suffix).coerceAtLeast(0L)
                            isPartial = true
                        } else {
                            val s = sStr.toLongOrNull()
                            val e = eStr.toLongOrNull()
                            if (s != null) {
                                rangeStart = s.coerceIn(0L, totalSize - 1L)
                                rangeEnd = (e ?: (totalSize - 1L)).coerceIn(rangeStart, totalSize - 1L)
                                isPartial = true
                            }
                        }
                    }
                }

                val contentLength = (rangeEnd - rangeStart + 1L).coerceAtLeast(0L)
                val out = BufferedOutputStream(sock.getOutputStream(), 64 * 1024)
                val statusLine = if (isPartial) "HTTP/1.1 206 Partial Content" else "HTTP/1.1 200 OK"
                val headerSb = StringBuilder()
                    .append(statusLine).append("\r\n")
                    .append("Content-Type: ").append(activeMimeType ?: "video/x-matroska").append("\r\n")
                    .append("Accept-Ranges: bytes\r\n")
                    .append("Content-Length: ").append(contentLength).append("\r\n")
                if (isPartial) {
                    headerSb.append("Content-Range: bytes ")
                        .append(rangeStart).append("-").append(rangeEnd).append("/").append(totalSize)
                        .append("\r\n")
                }
                headerSb.append("Connection: close\r\n\r\n")
                out.write(headerSb.toString().toByteArray(Charsets.US_ASCII))
                out.flush()

                if (method == "HEAD") return

                streamByteRange(
                    ti = ti,
                    handle = handle,
                    seq = seq,
                    start = rangeStart,
                    end = rangeEnd,
                    out = out
                )
            }.onFailure { err ->
                val msg = err.message.orEmpty()
                if (!msg.contains("Broken pipe", ignoreCase = true) &&
                    !msg.contains("Connection reset", ignoreCase = true) &&
                    !msg.contains("Socket closed", ignoreCase = true)
                ) {
                    Log.w(TAG, "Torrent HTTP proxy client closed: $msg")
                }
            }
        }
    }

    private fun streamByteRange(
        ti: TorrentInfo,
        handle: TorrentHandle,
        seq: Int,
        start: Long,
        end: Long,
        out: BufferedOutputStream
    ) {
        val pieceLen = ti.pieceLength().toLong().coerceAtLeast(16_384L)
        val firstFilePiece = ti.mapFile(activeFileIndex, 0L, 1).piece()
        val lastFilePiece = ti.mapFile(activeFileIndex, (activeFileSize - 1L).coerceAtLeast(0L), 1).piece()

        var pos = start
        val buf = ByteArray(64 * 1024)
        var raf: RandomAccessFile? = null

        try {
            while (pos <= end && !isStopped.get() && sessionSeq.get() == seq && handle.isValid) {
                val req = ti.mapFile(activeFileIndex, pos, 1)
                val pieceIdx = req.piece()
                val pieceEndByteInFile = minOf(
                    end,
                    pos + (pieceLen - req.start().toLong()) - 1L
                )

                prioritizePieceWindow(handle, pieceIdx, firstFilePiece, lastFilePiece)

                var waitAttempts = 0
                while (!handle.havePiece(pieceIdx) && !isStopped.get() && sessionSeq.get() == seq && handle.isValid) {
                    if (waitAttempts % 10 == 0) {
                        prioritizePieceWindow(handle, pieceIdx, firstFilePiece, lastFilePiece)
                    }
                    Thread.sleep(60L)
                    waitAttempts++
                    if (waitAttempts > 600) {
                        return
                    }
                }

                if (isStopped.get() || sessionSeq.get() != seq || !handle.isValid) return

                val diskFile = activeDiskFile ?: return
                if (raf == null) {
                    var existsWait = 0
                    while ((!diskFile.exists() || diskFile.length() <= pos) && existsWait < 40) {
                        Thread.sleep(50L)
                        existsWait++
                    }
                    if (!diskFile.exists()) return
                    raf = RandomAccessFile(diskFile, "r")
                }

                raf.seek(pos)
                var remainingInPiece = (pieceEndByteInFile - pos + 1L).coerceAtLeast(0L)
                while (remainingInPiece > 0L && !isStopped.get() && sessionSeq.get() == seq) {
                    val toRead = minOf(buf.size.toLong(), remainingInPiece).toInt()
                    val read = raf.read(buf, 0, toRead)
                    if (read <= 0) {
                        Thread.sleep(40L)
                        continue
                    }
                    out.write(buf, 0, read)
                    pos += read
                    remainingInPiece -= read
                }
                out.flush()
            }
        } finally {
            runCatching { raf?.close() }
        }
    }

    private fun prioritizePieceWindow(
        handle: TorrentHandle,
        currentPiece: Int,
        minPiece: Int,
        maxPiece: Int
    ) {
        val windowEnd = minOf(maxPiece, currentPiece + 14)
        for (p in currentPiece..windowEnd) {
            if (p < minPiece || handle.havePiece(p)) continue
            val offset = p - currentPiece
            val prio = when {
                offset <= 1 -> Priority.TOP_PRIORITY
                offset <= 5 -> Priority.SIX
                else -> Priority.DEFAULT
            }
            handle.piecePriority(p, prio)
            if (offset <= 6) {
                handle.setPieceDeadline(p, offset * 250)
            }
        }
    }

    private fun pickTargetFileIndex(ti: TorrentInfo, requestedIdx: Int?): Int {
        val files = ti.files()
        val count = files.numFiles()
        if (requestedIdx != null && requestedIdx in 0 until count) {
            return requestedIdx
        }
        var bestVideoIdx = -1
        var bestVideoSize = -1L
        var largestIdx = 0
        var largestSize = -1L
        for (i in 0 until count) {
            val size = files.fileSize(i)
            val ext = files.filePath(i).substringAfterLast('.', "").lowercase(Locale.ENGLISH)
            if (size > largestSize) {
                largestSize = size
                largestIdx = i
            }
            if (ext in VIDEO_EXTENSIONS && size > bestVideoSize) {
                bestVideoSize = size
                bestVideoIdx = i
            }
        }
        return if (bestVideoIdx >= 0) bestVideoIdx else largestIdx
    }

    private fun buildMagnetUri(
        streamUrl: String,
        infoHash: String?,
        sources: List<String>
    ): String? {
        val trimmedUrl = streamUrl.trim()
        val hash = infoHash?.trim()?.takeIf { it.isNotBlank() }
        val trackers = (sources.mapNotNull { raw ->
            val t = raw.trim()
            when {
                t.startsWith("tracker:", ignoreCase = true) -> t.removePrefix("tracker:").trim()
                t.startsWith("http://", ignoreCase = true) ||
                    t.startsWith("https://", ignoreCase = true) ||
                    t.startsWith("udp://", ignoreCase = true) -> t
                else -> null
            }
        } + DEFAULT_TRACKERS).distinct()

        return when {
            trimmedUrl.startsWith("magnet:", ignoreCase = true) -> {
                val sb = StringBuilder(trimmedUrl)
                trackers.forEach { tr ->
                    val encoded = URLEncoder.encode(tr, "UTF-8")
                    if (!trimmedUrl.contains(encoded, ignoreCase = true)) {
                        sb.append("&tr=").append(encoded)
                    }
                }
                sb.toString()
            }
            hash != null -> {
                val sb = StringBuilder("magnet:?xt=urn:btih:").append(hash)
                trackers.forEach { tr ->
                    sb.append("&tr=").append(URLEncoder.encode(tr, "UTF-8"))
                }
                sb.toString()
            }
            else -> null
        }
    }

    private fun guessMimeType(ext: String): String? = when (ext) {
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "avi" -> "video/x-msvideo"
        "ts" -> "video/mp2t"
        else -> null
    }

    private fun formatSpeed(bytesPerSec: Int): String {
        val kbps = bytesPerSec / 1024f
        return if (kbps >= 1024f) {
            String.format(Locale.US, "%.1f MB/s", kbps / 1024f)
        } else {
            String.format(Locale.US, "%.0f KB/s", kbps)
        }
    }
}
