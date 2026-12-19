package wot.kairo.app.download

import android.content.Context
import android.os.Environment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File

object DownloadStore {
    private const val FILE_NAME = "downloads_v1.json"
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val lock = Any()
    private var storageFile: File? = null

    private val _downloads = MutableStateFlow<List<DownloadItem>>(emptyList())
    val downloads: StateFlow<List<DownloadItem>> = _downloads.asStateFlow()

    fun init(context: Context) {
        val appCtx = context.applicationContext
        synchronized(lock) {
            if (storageFile != null) return
            storageFile = File(appCtx.filesDir, FILE_NAME)
            val loaded = readFromDisk()
            // Interrupted transfers from a terminated process become paused so user can resume cleanly
            val normalized = loaded.map { item ->
                if (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.QUEUED) {
                    item.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L)
                } else {
                    item
                }
            }
            _downloads.value = normalized
            if (normalized != loaded) {
                writeToDisk(normalized)
            }
        }
    }

    fun getDownloadsRootDir(context: Context): File {
        val appCtx = context.applicationContext
        val base = appCtx.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: appCtx.filesDir
        val dir = File(base, "XtreamDownloads")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun createItemDirectory(context: Context, downloadId: String): File {
        val dir = File(getDownloadsRootDir(context), downloadId)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getById(id: String): DownloadItem? = _downloads.value.firstOrNull { it.id == id }

    fun upsert(item: DownloadItem) {
        synchronized(lock) {
            val current = _downloads.value.toMutableList()
            val idx = current.indexOfFirst { it.id == item.id }
            if (idx >= 0) {
                current[idx] = item
            } else {
                current.add(0, item)
            }
            _downloads.value = current
            writeToDisk(current)
        }
    }

    fun updateItem(id: String, persistToDisk: Boolean = false, transform: (DownloadItem) -> DownloadItem) {
        synchronized(lock) {
            val current = _downloads.value.toMutableList()
            val idx = current.indexOfFirst { it.id == id }
            if (idx < 0) return
            val updated = transform(current[idx])
            current[idx] = updated
            _downloads.value = current
            if (persistToDisk) {
                writeToDisk(current)
            }
        }
    }

    fun delete(context: Context, id: String) {
        val targetDirPath: String?
        synchronized(lock) {
            val current = _downloads.value.toMutableList()
            val existing = current.firstOrNull { it.id == id }
            targetDirPath = existing?.directoryPath
            current.removeAll { it.id == id }
            _downloads.value = current
            writeToDisk(current)
        }
        runCatching {
            val rootDir = getDownloadsRootDir(context)
            val dir = if (!targetDirPath.isNullOrBlank()) File(targetDirPath)
            else File(rootDir, id)
            if (dir.exists() && dir.canonicalPath != rootDir.canonicalPath) {
                dir.deleteRecursively()
            }
        }
    }

    private fun readFromDisk(): List<DownloadItem> {
        val f = storageFile ?: return emptyList()
        if (!f.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<DownloadItem>>(f.readText())
        }.getOrDefault(emptyList())
    }

    private fun writeToDisk(list: List<DownloadItem>) {
        val f = storageFile ?: return
        runCatching {
            val temp = File(f.parentFile, "${FILE_NAME}.tmp")
            temp.writeText(json.encodeToString(list))
            if (f.exists()) f.delete()
            temp.renameTo(f)
        }
    }
}
