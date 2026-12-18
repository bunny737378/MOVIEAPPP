package wot.kairo.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class WatchProgressEntry(
    val mediaKey: String,
    val seriesUrl: String,
    val episodeData: String? = null,
    val episodeNumber: Int? = null,
    val seasonNumber: Int? = null,
    val episodeTitle: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val fraction: Float = 0f,
    val updatedAtMs: Long = System.currentTimeMillis()
)

object WatchProgressStore {
    private const val FILE_NAME = "watch_progress_v1.json"
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()
    private var storageFile: File? = null
    private var lastPersistMs = 0L

    private val _progressByMediaKey = MutableStateFlow<Map<String, WatchProgressEntry>>(emptyMap())
    val progressByMediaKey: StateFlow<Map<String, WatchProgressEntry>> = _progressByMediaKey.asStateFlow()

    private val _seriesLastWatched = MutableStateFlow<Map<String, WatchProgressEntry>>(emptyMap())
    val seriesLastWatched: StateFlow<Map<String, WatchProgressEntry>> = _seriesLastWatched.asStateFlow()

    fun init(context: Context) {
        val appCtx = context.applicationContext
        synchronized(lock) {
            if (storageFile != null) return
            storageFile = File(appCtx.filesDir, FILE_NAME)
            val entries = readFromDisk()
            rebuildState(entries)
        }
    }

    fun episodeMediaKey(seriesUrl: String, episodeData: String): String =
        "ep::${WatchlistStore.normalizeUrl(seriesUrl)}::$episodeData"

    fun movieMediaKey(seriesUrl: String): String =
        "movie::${WatchlistStore.normalizeUrl(seriesUrl)}"

    fun getSeriesLastWatched(seriesUrl: String): WatchProgressEntry? {
        val norm = WatchlistStore.normalizeUrl(seriesUrl)
        return _seriesLastWatched.value[norm]
    }

    fun recordProgress(
        seriesUrl: String,
        mediaKey: String,
        episodeData: String? = null,
        episodeNumber: Int? = null,
        seasonNumber: Int? = null,
        episodeTitle: String? = null,
        positionMs: Long,
        durationMs: Long,
        forcePersist: Boolean = false
    ) {
        if (seriesUrl.isBlank() || mediaKey.isBlank()) return
        if (positionMs < 1500L && durationMs <= 0L) return
        val safePos = positionMs.coerceAtLeast(0L)
        val safeDur = durationMs.coerceAtLeast(0L)
        val fraction = if (safeDur > 0L) {
            val raw = (safePos.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)
            if (raw >= 0.94f) 1f else raw
        } else {
            0f
        }
        val normSeries = WatchlistStore.normalizeUrl(seriesUrl)
        val entry = WatchProgressEntry(
            mediaKey = mediaKey,
            seriesUrl = normSeries,
            episodeData = episodeData,
            episodeNumber = episodeNumber,
            seasonNumber = seasonNumber,
            episodeTitle = episodeTitle,
            positionMs = safePos,
            durationMs = safeDur,
            fraction = fraction,
            updatedAtMs = System.currentTimeMillis()
        )
        synchronized(lock) {
            val nextMap = _progressByMediaKey.value.toMutableMap()
            nextMap[mediaKey] = entry
            val trimmed = if (nextMap.size > 400) {
                nextMap.values
                    .sortedByDescending { it.updatedAtMs }
                    .take(350)
                    .associateBy { it.mediaKey }
            } else {
                nextMap
            }
            rebuildState(trimmed.values.toList())

            val now = System.currentTimeMillis()
            if (forcePersist || now - lastPersistMs >= 4500L) {
                lastPersistMs = now
                writeToDisk(trimmed.values.toList())
            }
        }
    }

    fun flushToDisk() {
        synchronized(lock) {
            lastPersistMs = System.currentTimeMillis()
            writeToDisk(_progressByMediaKey.value.values.toList())
        }
    }

    private fun rebuildState(entries: List<WatchProgressEntry>) {
        _progressByMediaKey.value = entries.associateBy { it.mediaKey }
        val bySeries = linkedMapOf<String, WatchProgressEntry>()
        entries.sortedByDescending { it.updatedAtMs }.forEach { entry ->
            val key = WatchlistStore.normalizeUrl(entry.seriesUrl)
            if (key.isNotBlank() && !bySeries.containsKey(key)) {
                bySeries[key] = entry
            }
        }
        _seriesLastWatched.value = bySeries
    }

    private fun readFromDisk(): List<WatchProgressEntry> {
        val f = storageFile ?: return emptyList()
        if (!f.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<WatchProgressEntry>>(f.readText())
        }.getOrDefault(emptyList())
    }

    private fun writeToDisk(list: List<WatchProgressEntry>) {
        val f = storageFile ?: return
        runCatching {
            val temp = File(f.parentFile, "$FILE_NAME.tmp")
            temp.writeText(json.encodeToString(list))
            if (f.exists()) f.delete()
            temp.renameTo(f)
        }
    }
}
