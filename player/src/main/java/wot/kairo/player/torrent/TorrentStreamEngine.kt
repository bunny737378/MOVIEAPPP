package wot.kairo.player.torrent

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionManager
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
import java.util.concurrent.atomic.AtomicLong

data class TorrentResolvedStream(
    val localHttpUrl: String,
    val mimeType: String,
    val fileName: String,
    val fileSize: Long
)

class TorrentStreamEngine(context: Context) {

    companion object {
        private const val TAG = "TorrentStreamEngine"
        private val VIDEO_EXTENSIONS = setOf("mkv", "mp4", "m4v", "webm", "avi", "mov", "ts", "flv")
        private val DEFAULT_TRACKERS = listOf(
            "udp://tracker.opentrackr.org:1337/announce",
            "udp://open.stealth.si:80/announce",
            "udp://tracker.torrent.eu.org:451/announce",
            "udp://exodus.desync.com:6969/announce",
            "wss://tracker.openwebtorrent.com"
        )

        fun buildMagnetUri(
            rawStreamUrl: String,
            infoHash: String?,
            sources: List<String> = emptyList(),
            title: String? = null
        ): String? {
            val trimmed = rawStreamUrl.trim()
            if (trimmed.startsWith("magnet:", ignoreCase = true)) {
                return appendMissingTrackers(trimmed, sources)
            }
            val cleanHash = infoHash?.trim()?.lowercase(Locale.ENGLISH)
                ?.removePrefix("btih:")
                ?.takeIf { it.length == 40 || it.length == 32 }
                ?: return null
            val sb = StringBuilder("magnet:?xt=urn:btih:$cleanHash")
            if (!title.isNullOrBlank()) {
                sb.append("&dn=").append(URLEncoder.encode(title, "UTF-8"))
            }
            val trackers = normalizeTrackers(sources).ifEmpty { DEFAULT_TRACKERS }
            trackers.distinct().forEach { tr ->
                sb.append("&tr=").append(URLEncoder.encode(tr, "UTF-8"))
            }
            return sb.toString()
        }

        private fun normalizeTrackers(sources: List<String>): List<String> {
            return sources.mapNotNull { raw ->
                val t = raw.trim()
                when {
                    t.startsWith("tracker:", ignoreCase = true) -> t.substringAfter(':').trim()
                    t.startsWith("udp://", ignoreCase = true) ||
                        t.startsWith("http://", ignoreCase = true) ||
                        t.startsWith("https://", ignoreCase = true) ||
                        t.startsWith("wss://", ignoreCase = true) -> t
                    else -> null
                }
            }.filter { it.isNotBlank() }
        }

        private fun appendMissingTrackers(magnet: String, sources: List<String>): String {
            val extra = (normalizeTrackers(sources) + DEFAULT_TRACKERS).distinct()
            val sb = StringBuilder(magnet)
            extra.forEach { tr ->
                val encoded = URLEncoder.encode(tr, "UTF-8")
                if (!magnet.contains(encoded, ignoreCase = true) && !magnet.contains(tr, ignoreCase = true)) {
                    sb.append("&tr=").append(encoded)
                }
            }
            return sb.toString()
        }
    }

    private val appContext = context.applicationContext
    private val tmpRoot = File(appContext.cacheDir, "torrent_tmp")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessionLock = Any()

    private var sessionManager: SessionManager? = null
    private var activeHandle: TorrentHandle? = null
    private var activeSaveDir: File? = null
    private var activeJob: Job? = null
    private var statusJob: Job? = null
    private var httpServer: ServerSocket? = null
    private val httpRunning = AtomicBoolean(false)
    private val httpExecutor = Executors.newCachedThreadPool { r -> Thread(r, "TorrentHttpBridge") }
    private val sessionSeq = AtomicLong(0L)

    fun startTorrentStream(
        magnetUri: String,
        preferredFileIdx: Int?,
        onStatus: (String) -> Unit,
        onReady: (TorrentResolvedStream) -> Unit,
        onError: (String) -> Unit
    ) {
        val currentSeq = sessionSeq.incrementAndGet()
        activeJob?.cancel()
        statusJob?.cancel()
        stopActiveTorrentInternal(clearTempRoot = false)

        activeJob = scope.launch {
            try {
                onStatus("Starting peer discovery...")
                val sm = ensureSessionStarted()

                val workDir = File(tmpRoot, "t_$currentSeq").apply { mkdirs() }
                activeSaveDir = workDir

                onStatus("Fetching torrent metadata...")
                val magnetBytes = sm.fetchMagnet(magnetUri, 28, workDir)
                if (!isActive || sessionSeq.get() != currentSeq) return@launch

                if (magnetBytes == null || magnetBytes.isEmpty()) {
                    onError("Could not find peers or fetch torrent metadata. Try another server.")
                    return@launch
                }

                val torrentInfo = TorrentInfo.bdecode(magnetBytes)
                if (!torrentInfo.isValid || torrentInfo.numFiles() <= 0) {
                    onError("Invalid torrent metadata.")
                    return@launch
                }

                val files = torrentInfo.files()
                val numFiles = files.numFiles()
                val selectedFileIdx = resolveTargetFileIndex(files, numFiles, preferredFileIdx)
                val fileSize = files.fileSize(selectedFileIdx)
                val relPath = files.filePath(selectedFileIdx)
                val fileName = files.fileName(selectedFileIdx)
                if (fileSize <= 0L) {
                    onError("Torrent video file has zero size.")
                    return@launch
                }

                val filePriorities = Priority.array(Priority.IGNORE, numFiles)
                filePriorities[selectedFileIdx] = Priority.DEFAULT

                sm.download(
                    torrentInfo,
                    workDir,
                    null,
                    filePriorities,
                    null,
                    TorrentFlags.SEQUENTIAL_DOWNLOAD
                )

                val handle = sm.find(torrentInfo.infoHash())
                if (handle == null || !handle.isValid) {
                    onError("Unable to start torrent stream.")
                    return@launch
                }
                activeHandle = handle

                // Prioritize header & footer pieces first so container probing & playback start fast
                val fileOffset = files.fileOffset(selectedFileIdx)
                val pieceLen = torrentInfo.pieceLength().toLong().coerceAtLeast(16384L)
                val firstPiece = (fileOffset / pieceLen).toInt().coerceIn(0, torrentInfo.numPieces() - 1)
                val lastPiece = ((fileOffset + fileSize - 1L) / pieceLen).toInt().coerceIn(firstPiece, torrentInfo.numPieces() - 1)

                for (p in firstPiece..minOf(firstPiece + 5, lastPiece)) {
                    runCatching {
                        handle.piecePriority(p, Priority.TOP_PRIORITY)
                        handle.setPieceDeadline(p, (p - firstPiece) * 150)
                    }
                }
                for (p in maxOf(firstPiece, lastPiece - 1)..lastPiece) {
                    runCatching {
                        handle.piecePriority(p, Priority.TOP_PRIORITY)
                        handle.setPieceDeadline(p, 300)
                    }
                }

                onStatus("Buffering torrent header...")
                val deadlineMs = System.currentTimeMillis() + 30_000L
                while (isActive && sessionSeq.get() == currentSeq) {
                    if (handle.havePiece(firstPiece)) break
                    val st = runCatching { handle.status() }.getOrNull()
                    if (st != null) {
                        val peers = st.numPeers()
                        val kbps = st.downloadPayloadRate() / 1024
                        onStatus(
                            if (peers > 0) "Buffering torrent • $peers peers (${kbps} KB/s)"
                            else "Connecting to torrent peers..."
                        )
                    }
                    if (System.currentTimeMillis() > deadlineMs) break
                    delay(250L)
                }

                if (!isActive || sessionSeq.get() != currentSeq) return@launch

                val targetFile = File(workDir, relPath)
                val port = startHttpBridgeServer(
                    seq = currentSeq,
                    handle = handle,
                    torrentInfo = torrentInfo,
                    selectedFileIdx = selectedFileIdx,
                    targetFile = targetFile,
                    fileOffset = fileOffset,
                    fileSize = fileSize,
                    mimeType = guessMimeType(fileName)
                )

                val encodedName = URLEncoder.encode(fileName.ifBlank { "stream.mkv" }, "UTF-8")
                val localUrl = "http://127.0.0.1:$port/$encodedName"

                startStatusMonitor(currentSeq, handle, onStatus)
                onReady(
                    TorrentResolvedStream(
                        localHttpUrl = localUrl,
                        mimeType = guessMimeType(fileName),
                        fileName = fileName,
                        fileSize = fileSize
                    )
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Torrent stream failed", t)
                if (sessionSeq.get() == currentSeq) {
                    onError("Torrent playback error: ${t.localizedMessage ?: "unknown error"}")
                }
            }
        }
    }

    private fun startStatusMonitor(
        seq: Long,
        handle: TorrentHandle,
        onStatus: (String) -> Unit
    ) {
        statusJob?.cancel()
        statusJob = scope.launch {
            while (isActive && sessionSeq.get() == seq) {
                val st = runCatching { handle.status() }.getOrNull()
                if (st != null && !st.isFinished) {
                    val pct = (st.progress() * 100f).toInt().coerceIn(0, 100)
                    val peers = st.numPeers()
                    val rateKb = st.downloadPayloadRate() / 1024
                    val speedStr = if (rateKb >= 1024) {
                        String.format(Locale.US, "%.1f MB/s", rateKb / 1024f)
                    } else {
                        "${rateKb} KB/s"
                    }
                    onStatus("Torrent $pct% • $peers peers ($speedStr)")
                } else if (st?.isFinished == true) {
                    onStatus("")
                    break
                }
                delay(1_200L)
            }
        }
    }

    private fun ensureSessionStarted(): SessionManager {
        synchronized(sessionLock) {
            val existing = sessionManager
            if (existing != null && existing.isRunning) return existing
            tmpRoot.mkdirs()
            return SessionManager().apply {
                start()
                if (!isDhtRunning) {
                    runCatching { startDht() }
                }
                sessionManager = this
            }
        }
    }

    private fun resolveTargetFileIndex(
        files: org.libtorrent4j.FileStorage,
        numFiles: Int,
        preferredIdx: Int?
    ): Int {
        if (preferredIdx != null && preferredIdx in 0 until numFiles && !files.padFileAt(preferredIdx)) {
            return preferredIdx
        }
        var bestVideoIdx = -1
        var bestVideoSize = -1L
        var largestIdx = 0
        var largestSize = -1L
        for (i in 0 until numFiles) {
            if (files.padFileAt(i)) continue
            val size = files.fileSize(i)
            val ext = files.fileName(i).substringAfterLast('.', "").lowercase(Locale.ENGLISH)
            if (ext in VIDEO_EXTENSIONS && size > bestVideoSize) {
                bestVideoSize = size
                bestVideoIdx = i
            }
            if (size > largestSize) {
                largestSize = size
                largestIdx = i
            }
        }
        return if (bestVideoIdx >= 0) bestVideoIdx else largestIdx
    }

    private fun startHttpBridgeServer(
        seq: Long,
        handle: TorrentHandle,
        torrentInfo: TorrentInfo,
        selectedFileIdx: Int,
        targetFile: File,
        fileOffset: Long,
        fileSize: Long,
        mimeType: String
    ): Int {
        stopHttpServer()
        val ss = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        httpServer = ss
        httpRunning.set(true)
        val pieceLen = torrentInfo.pieceLength().toLong().coerceAtLeast(16384L)
        val numPieces = torrentInfo.numPieces()

        httpExecutor.submit {
            while (httpRunning.get() && sessionSeq.get() == seq) {
                val client: Socket = try {
                    ss.accept()
                } catch (_: Throwable) {
                    break
                }
                httpExecutor.submit {
                    serveClientSocket(
                        socket = client,
                        seq = seq,
                        handle = handle,
                        targetFile = targetFile,
                        fileOffset = fileOffset,
                        fileSize = fileSize,
                        pieceLen = pieceLen,
                        numPieces = numPieces,
                        mimeType = mimeType
                    )
                }
            }
        }
        return ss.localPort
    }

    private fun serveClientSocket(
        socket: Socket,
        seq: Long,
        handle: TorrentHandle,
        targetFile: File,
        fileOffset: Long,
        fileSize: Long,
        pieceLen: Long,
        numPieces: Int,
        mimeType: String
    ) {
        socket.use { sock ->
            sock.soTimeout = 30_000
            val input = BufferedInputStream(sock.getInputStream())
            val output = BufferedOutputStream(sock.getOutputStream())
            val requestLine = readAsciiLine(input) ?: return
            val parts = requestLine.split(' ')
            val method = parts.getOrNull(0)?.uppercase(Locale.ENGLISH) ?: "GET"

            var rangeStart = 0L
            var rangeEnd = fileSize - 1L
            var isRangeRequest = false

            while (true) {
                val line = readAsciiLine(input) ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Range:", ignoreCase = true)) {
                    val spec = line.substringAfter(':').trim().removePrefix("bytes=")
                    val dashIdx = spec.indexOf('-')
                    if (dashIdx >= 0) {
                        val sStr = spec.substring(0, dashIdx).trim()
                        val eStr = spec.substring(dashIdx + 1).trim()
                        val sVal = sStr.toLongOrNull()
                        val eVal = eStr.toLongOrNull()
                        if (sVal != null) {
                            rangeStart = sVal.coerceIn(0L, fileSize - 1L)
                            rangeEnd = (eVal ?: (fileSize - 1L)).coerceIn(rangeStart, fileSize - 1L)
                            isRangeRequest = true
                        } else if (eVal != null && eVal > 0L) {
                            rangeStart = (fileSize - eVal).coerceIn(0L, fileSize - 1L)
                            rangeEnd = fileSize - 1L
                            isRangeRequest = true
                        }
                    }
                }
            }

            val contentLen = (rangeEnd - rangeStart + 1L).coerceAtLeast(0L)
            val statusLine = if (isRangeRequest) "HTTP/1.1 206 Partial Content" else "HTTP/1.1 200 OK"
            val headers = buildString {
                append(statusLine).append("\r\n")
                append("Content-Type: ").append(mimeType).append("\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Content-Length: ").append(contentLen).append("\r\n")
                if (isRangeRequest) {
                    append("Content-Range: bytes ").append(rangeStart).append('-').append(rangeEnd)
                        .append('/').append(fileSize).append("\r\n")
                }
                append("Connection: close\r\n\r\n")
            }
            output.write(headers.toByteArray(Charsets.US_ASCII))
            output.flush()

            if (method == "HEAD" || contentLen == 0L) return

            val buf = ByteArray(64 * 1024)
            var cursor = rangeStart
            var raf: RandomAccessFile? = null
            try {
                while (cursor <= rangeEnd && httpRunning.get() && sessionSeq.get() == seq) {
                    val absByte = fileOffset + cursor
                    val pieceIdx = (absByte / pieceLen).toInt().coerceIn(0, numPieces - 1)
                    if (!waitForPiece(seq, handle, pieceIdx, numPieces)) break

                    if (raf == null) {
                        var tries = 0
                        while (!targetFile.exists() && tries < 25 && httpRunning.get() && sessionSeq.get() == seq) {
                            Thread.sleep(60)
                            tries++
                        }
                        if (!targetFile.exists()) break
                        raf = RandomAccessFile(targetFile, "r")
                    }

                    val pieceEndFileOffset = (((pieceIdx + 1).toLong() * pieceLen) - fileOffset).coerceAtMost(rangeEnd + 1L)
                    val availInPiece = (pieceEndFileOffset - cursor).coerceAtLeast(1L)
                    val toRead = minOf(buf.size.toLong(), rangeEnd - cursor + 1L, availInPiece).toInt()

                    raf.seek(cursor)
                    val read = raf.read(buf, 0, toRead)
                    if (read <= 0) {
                        Thread.sleep(40)
                        continue
                    }
                    output.write(buf, 0, read)
                    cursor += read
                }
                output.flush()
            } catch (_: Throwable) {
                // Socket closed cleanly when player seeks or closes
            } finally {
                runCatching { raf?.close() }
            }
        }
    }

    private fun waitForPiece(
        seq: Long,
        handle: TorrentHandle,
        pieceIdx: Int,
        numPieces: Int
    ): Boolean {
        if (!handle.isValid) return false
        if (!handle.havePiece(pieceIdx)) {
            val windowEnd = minOf(numPieces - 1, pieceIdx + 6)
            for (p in pieceIdx..windowEnd) {
                runCatching {
                    handle.piecePriority(p, Priority.TOP_PRIORITY)
                    handle.setPieceDeadline(p, (p - pieceIdx) * 120)
                }
            }
        }
        val waitStart = System.currentTimeMillis()
        while (!handle.havePiece(pieceIdx)) {
            if (!httpRunning.get() || sessionSeq.get() != seq || !handle.isValid) return false
            if (System.currentTimeMillis() - waitStart > 45_000L) return false
            Thread.sleep(60)
        }
        return true
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        var ch = input.read()
        if (ch < 0) return null
        while (ch >= 0) {
            if (ch == '\n'.code) break
            if (ch != '\r'.code) sb.append(ch.toChar())
            ch = input.read()
        }
        return sb.toString()
    }

    private fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ENGLISH)
        return when (ext) {
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mp4", "m4v" -> "video/mp4"
            "ts" -> "video/mp2t"
            else -> "video/*"
        }
    }

    private fun stopHttpServer() {
        httpRunning.set(false)
        runCatching { httpServer?.close() }
        httpServer = null
    }

    private fun stopActiveTorrentInternal(clearTempRoot: Boolean) {
        stopHttpServer()
        val handle = activeHandle
        activeHandle = null
        if (handle != null && handle.isValid) {
            runCatching {
                sessionManager?.remove(handle)
            }
        }
        val oldDir = activeSaveDir
        activeSaveDir = null
        if (oldDir != null && oldDir.exists()) {
            runCatching { oldDir.deleteRecursively() }
        }
        if (clearTempRoot && tmpRoot.exists()) {
            runCatching { tmpRoot.deleteRecursively() }
        }
    }

    fun stopSession() {
        sessionSeq.incrementAndGet()
        activeJob?.cancel()
        statusJob?.cancel()
        activeJob = null
        statusJob = null
        stopActiveTorrentInternal(clearTempRoot = false)
    }

    fun release() {
        stopSession()
        synchronized(sessionLock) {
            runCatching { sessionManager?.stop() }
            sessionManager = null
        }
        stopActiveTorrentInternal(clearTempRoot = true)
        runCatching { httpExecutor.shutdownNow() }
    }
}
