package wot.kairo.provider.stremio

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import wot.kairo.provider.engine.PluginIconCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object StremioRepository {
    private const val TAG = "StremioRepository"
    private const val PREF_NAME = "stremio_addons_store"
    private const val KEY_ADDONS = "addons_v1"

    const val BUILT_IN_CINEMETA_ID = "com.linvo.cinemeta"
    const val BUILT_IN_CINEMETA_URL = "https://v3-cinemeta.strem.io/manifest.json"
    private const val BUILT_IN_CINEMETA_BASE = "https://v3-cinemeta.strem.io"

    const val BUILT_IN_TORRENTIO_ID = "com.stremio.torrentio.addon"
    const val BUILT_IN_TORRENTIO_URL = "https://torrentio.strem.fun/manifest.json"
    private const val BUILT_IN_TORRENTIO_BASE = "https://torrentio.strem.fun"

    const val BUILT_IN_OPENSUBTITLES_ID = "org.stremio.opensubtitlesv3"
    const val BUILT_IN_OPENSUBTITLES_URL = "https://opensubtitles-v3.strem.io/manifest.json"
    private const val BUILT_IN_OPENSUBTITLES_BASE = "https://opensubtitles-v3.strem.io"

    private var prefs: SharedPreferences? = null

    private val _addons = MutableStateFlow<List<StremioAddonRecord>>(emptyList())
    val addons: StateFlow<List<StremioAddonRecord>> = _addons.asStateFlow()

    fun isBuiltInAddon(record: StremioAddonRecord): Boolean =
        record.isBuiltIn ||
            isBuiltInId(record.manifest.id) ||
            isBuiltInUrl(record.manifestUrl)

    private fun isBuiltInId(id: String): Boolean =
        id.equals(BUILT_IN_CINEMETA_ID, ignoreCase = true) ||
            id.equals(BUILT_IN_TORRENTIO_ID, ignoreCase = true) ||
            id.equals(BUILT_IN_OPENSUBTITLES_ID, ignoreCase = true)

    private fun isBuiltInUrl(manifestUrl: String): Boolean {
        val norm = manifestUrl.trim().lowercase().substringBefore('?')
        return norm == BUILT_IN_CINEMETA_URL.lowercase() ||
            norm == "$BUILT_IN_CINEMETA_BASE/manifest.json" ||
            norm == BUILT_IN_TORRENTIO_URL.lowercase() ||
            norm == "$BUILT_IN_TORRENTIO_BASE/manifest.json" ||
            norm == BUILT_IN_OPENSUBTITLES_URL.lowercase() ||
            norm == "$BUILT_IN_OPENSUBTITLES_BASE/manifest.json"
    }

    fun isBuiltInCinemetaUrl(manifestUrl: String): Boolean {
        val norm = manifestUrl.trim().lowercase().substringBefore('?')
        return norm == BUILT_IN_CINEMETA_URL.lowercase() ||
            norm == "$BUILT_IN_CINEMETA_BASE/manifest.json"
    }

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val diskList = loadFromDisk().map { rec ->
            if (isBuiltInId(rec.manifest.id) || isBuiltInUrl(rec.manifestUrl)) {
                rec.copy(isBuiltIn = true)
            } else rec
        }.toMutableList()

        val builtInSeeds = listOf(
            createBuiltInCinemetaRecord(),
            createBuiltInTorrentioRecord(),
            createBuiltInOpenSubtitlesRecord()
        )
        var modified = false
        builtInSeeds.forEach { seed ->
            if (diskList.none { it.manifest.id.equals(seed.manifest.id, ignoreCase = true) || isBuiltInUrl(it.manifestUrl) && it.manifestUrl.equals(seed.manifestUrl, ignoreCase = true) }) {
                diskList.add(seed)
                modified = true
            }
        }
        val ordered = diskList.sortedWith(compareByDescending<StremioAddonRecord> { it.isBuiltIn }.thenBy { it.addedAt })
        if (modified) {
            saveToDisk(ordered)
        }
        _addons.value = ordered
    }

    suspend fun addAddon(context: Context, rawUrl: String): Result<StremioAddonRecord> = withContext(Dispatchers.IO) {
        init(context)
        val fetched = StremioClient.fetchManifest(rawUrl)
        val rawRecord = fetched.getOrElse { return@withContext Result.failure(it) }
        val builtInFlag = isBuiltInId(rawRecord.manifest.id) ||
            isBuiltInUrl(rawRecord.manifestUrl)
        val existingBuiltInState = _addons.value.firstOrNull {
            it.manifest.id.equals(rawRecord.manifest.id, ignoreCase = true)
        }?.enabled ?: true
        val record = rawRecord.copy(
            isBuiltIn = builtInFlag,
            enabled = if (builtInFlag) existingBuiltInState else true
        )

        PluginIconCache.cacheIcon(context, record.manifest.logo)

        val updated = (_addons.value.filterNot {
            it.manifestUrl.equals(record.manifestUrl, ignoreCase = true) ||
                it.manifest.id.equals(record.manifest.id, ignoreCase = true)
        } + record).sortedWith(compareByDescending<StremioAddonRecord> { it.isBuiltIn }.thenBy { it.addedAt })
        _addons.value = updated
        saveToDisk(updated)
        Result.success(record)
    }

    suspend fun refreshAddon(context: Context, manifestUrl: String): Result<StremioAddonRecord> =
        addAddon(context, manifestUrl)

    fun toggleEnabled(context: Context, manifestUrl: String): Boolean {
        init(context)
        var newState = true
        val updated = _addons.value.map { rec ->
            if (rec.manifestUrl == manifestUrl) {
                newState = !rec.enabled
                rec.copy(enabled = newState)
            } else rec
        }
        _addons.value = updated
        saveToDisk(updated)
        return newState
    }

    fun removeAddon(context: Context, manifestUrl: String) {
        init(context)
        val target = _addons.value.firstOrNull { it.manifestUrl == manifestUrl }
        if (target != null && isBuiltInAddon(target)) return
        if (isBuiltInUrl(manifestUrl)) return
        val updated = _addons.value.filterNot { it.manifestUrl == manifestUrl && !isBuiltInAddon(it) }
        _addons.value = updated
        saveToDisk(updated)
    }

    fun getEnabledAddons(): List<StremioAddonRecord> = _addons.value.filter { it.enabled }

    private fun createBuiltInCinemetaRecord(): StremioAddonRecord {
        val defaultGenres = listOf(
            "Action", "Adventure", "Animation", "Biography", "Comedy", "Crime",
            "Documentary", "Drama", "Family", "Fantasy", "History", "Horror",
            "Mystery", "Romance", "Sci-Fi", "Thriller", "War", "Western"
        )
        val manifest = StremioManifest(
            id = BUILT_IN_CINEMETA_ID,
            name = "Cinemeta",
            version = "3.0.13",
            description = "The official addon for movie and series catalogs",
            logo = "https://v3-cinemeta.strem.io/logo.png",
            background = null,
            types = listOf("movie", "series"),
            idPrefixes = listOf("tt"),
            resources = listOf(
                StremioResourceSpec(name = "catalog", types = listOf("movie", "series")),
                StremioResourceSpec(name = "meta", types = listOf("movie", "series"), idPrefixes = listOf("tt")),
                StremioResourceSpec(name = "addon_catalog", types = listOf("movie", "series"))
            ),
            catalogs = listOf(
                StremioCatalogDef(
                    type = "movie",
                    id = "top",
                    name = "Popular",
                    extra = listOf(
                        StremioExtraProp(name = "genre", isRequired = false, options = defaultGenres),
                        StremioExtraProp(name = "search", isRequired = false),
                        StremioExtraProp(name = "skip", isRequired = false)
                    )
                ),
                StremioCatalogDef(
                    type = "series",
                    id = "top",
                    name = "Popular",
                    extra = listOf(
                        StremioExtraProp(name = "genre", isRequired = false, options = defaultGenres),
                        StremioExtraProp(name = "search", isRequired = false),
                        StremioExtraProp(name = "skip", isRequired = false)
                    )
                ),
                StremioCatalogDef(
                    type = "movie",
                    id = "imdbRating",
                    name = "Featured",
                    extra = listOf(
                        StremioExtraProp(name = "genre", isRequired = false, options = defaultGenres),
                        StremioExtraProp(name = "skip", isRequired = false)
                    )
                ),
                StremioCatalogDef(
                    type = "series",
                    id = "imdbRating",
                    name = "Featured",
                    extra = listOf(
                        StremioExtraProp(name = "genre", isRequired = false, options = defaultGenres),
                        StremioExtraProp(name = "skip", isRequired = false)
                    )
                )
            ),
            configurable = false,
            configurationRequired = false
        )
        return StremioAddonRecord(
            manifestUrl = BUILT_IN_CINEMETA_URL,
            baseUrl = BUILT_IN_CINEMETA_BASE,
            manifest = manifest,
            enabled = true,
            addedAt = 0L,
            isBuiltIn = true
        )
    }

    private fun createBuiltInTorrentioRecord(): StremioAddonRecord {
        val manifest = StremioManifest(
            id = BUILT_IN_TORRENTIO_ID,
            name = "Torrentio",
            version = "0.0.15",
            description = "Provides torrent streams from public trackers",
            logo = "https://torrentio.strem.fun/images/logo_v1.png",
            background = null,
            types = listOf("movie", "series", "anime"),
            idPrefixes = listOf("tt", "kitsu"),
            resources = listOf(
                StremioResourceSpec(name = "stream", types = listOf("movie", "series", "anime"), idPrefixes = listOf("tt", "kitsu"))
            ),
            catalogs = emptyList(),
            configurable = true,
            configurationRequired = false
        )
        return StremioAddonRecord(
            manifestUrl = BUILT_IN_TORRENTIO_URL,
            baseUrl = BUILT_IN_TORRENTIO_BASE,
            manifest = manifest,
            enabled = true,
            addedAt = 1L,
            isBuiltIn = true
        )
    }

    private fun createBuiltInOpenSubtitlesRecord(): StremioAddonRecord {
        val manifest = StremioManifest(
            id = BUILT_IN_OPENSUBTITLES_ID,
            name = "OpenSubtitles v3",
            version = "1.0.0",
            description = "Multi-language subtitles from OpenSubtitles",
            logo = "https://opensubtitles-v3.strem.io/logo.png",
            background = null,
            types = listOf("movie", "series", "anime"),
            idPrefixes = listOf("tt"),
            resources = listOf(
                StremioResourceSpec(name = "subtitles", types = listOf("movie", "series", "anime"), idPrefixes = listOf("tt"))
            ),
            catalogs = emptyList(),
            configurable = false,
            configurationRequired = false
        )
        return StremioAddonRecord(
            manifestUrl = BUILT_IN_OPENSUBTITLES_URL,
            baseUrl = BUILT_IN_OPENSUBTITLES_BASE,
            manifest = manifest,
            enabled = true,
            addedAt = 2L,
            isBuiltIn = true
        )
    }

    private fun saveToDisk(list: List<StremioAddonRecord>) {
        val p = prefs ?: return
        try {
            val arr = JSONArray()
            list.forEach { rec ->
                arr.put(serializeRecord(rec))
            }
            p.edit().putString(KEY_ADDONS, arr.toString()).apply()
        } catch (t: Throwable) {
            Log.w(TAG, "Failed saving Stremio addons", t)
        }
    }

    private fun loadFromDisk(): List<StremioAddonRecord> {
        val raw = prefs?.getString(KEY_ADDONS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    deserializeRecord(obj)?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeRecord(rec: StremioAddonRecord): JSONObject {
        val m = rec.manifest
        val mObj = JSONObject().apply {
            put("id", m.id)
            put("name", m.name)
            put("version", m.version)
            put("description", m.description)
            put("logo", m.logo ?: JSONObject.NULL)
            put("background", m.background ?: JSONObject.NULL)
            put("types", JSONArray(m.types))
            if (m.idPrefixes != null) put("idPrefixes", JSONArray(m.idPrefixes))
            put("resources", JSONArray().apply {
                m.resources.forEach { r ->
                    put(JSONObject().apply {
                        put("name", r.name)
                        put("types", JSONArray(r.types))
                        if (r.idPrefixes != null) put("idPrefixes", JSONArray(r.idPrefixes))
                    })
                }
            })
            put("catalogs", serializeCatalogs(m.catalogs))
            put("addonCatalogs", serializeCatalogs(m.addonCatalogs))
            put("behaviorHints", JSONObject().apply {
                put("configurable", m.configurable)
                put("configurationRequired", m.configurationRequired)
            })
        }
        return JSONObject().apply {
            put("manifestUrl", rec.manifestUrl)
            put("baseUrl", rec.baseUrl)
            put("enabled", rec.enabled)
            put("addedAt", rec.addedAt)
            put("isBuiltIn", rec.isBuiltIn)
            put("manifest", mObj)
        }
    }

    private fun serializeCatalogs(catalogs: List<StremioCatalogDef>): JSONArray = JSONArray().apply {
        catalogs.forEach { cat ->
            put(JSONObject().apply {
                put("type", cat.type)
                put("id", cat.id)
                put("name", cat.name)
                put("extra", JSONArray().apply {
                    cat.extra.forEach { ex ->
                        put(JSONObject().apply {
                            put("name", ex.name)
                            put("isRequired", ex.isRequired)
                            put("options", JSONArray(ex.options))
                            put("optionsLimit", ex.optionsLimit)
                        })
                    }
                })
            })
        }
    }

    private fun deserializeRecord(obj: JSONObject): StremioAddonRecord? {
        val manifestUrl = obj.optString("manifestUrl", "").trim()
        val baseUrl = obj.optString("baseUrl", "").trim()
        val manifestObj = obj.optJSONObject("manifest") ?: return null
        val manifest = StremioClient.parseManifest(manifestObj) ?: return null
        if (manifestUrl.isBlank() || baseUrl.isBlank()) return null
        val builtIn = obj.optBoolean("isBuiltIn", false) ||
            manifest.id.equals(BUILT_IN_CINEMETA_ID, ignoreCase = true) ||
            isBuiltInCinemetaUrl(manifestUrl)
        return StremioAddonRecord(
            manifestUrl = manifestUrl,
            baseUrl = baseUrl,
            manifest = manifest,
            enabled = obj.optBoolean("enabled", true),
            addedAt = obj.optLong("addedAt", System.currentTimeMillis()),
            isBuiltIn = builtIn
        )
    }
}
