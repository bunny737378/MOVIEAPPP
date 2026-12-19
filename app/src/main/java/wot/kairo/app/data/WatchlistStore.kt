package wot.kairo.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import wot.kairo.provider.data.MediaCardItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class RecentPlaybackItem(
    val mediaKey: String,
    val cardItem: MediaCardItem,
    val episodeData: String? = null,
    val episodeNumber: Int? = null,
    val seasonNumber: Int? = null,
    val episodeTitle: String? = null,
    val thumbnailUrl: String? = null,
    val runtimeMinutes: Int? = null,
    val score: String? = null,
    val hasSub: Boolean = false,
    val hasDub: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

object WatchlistStore {
    private const val PREFS_NAME = "movieappp_library_prefs"
    private const val KEY_WATCHLIST = "watchlist_items"
    private const val KEY_RECENT_VIEWED = "recent_viewed_items"
    private const val KEY_RECENT_PLAYBACKS = "recent_playback_items_v1"
    private const val KEY_RECENT_SEARCHES = "recent_searches"

    private var prefs: SharedPreferences? = null

    private val _watchlist = MutableStateFlow<List<MediaCardItem>>(emptyList())
    val watchlist: StateFlow<List<MediaCardItem>> = _watchlist.asStateFlow()

    private val _recentlyViewed = MutableStateFlow<List<MediaCardItem>>(emptyList())
    val recentlyViewed: StateFlow<List<MediaCardItem>> = _recentlyViewed.asStateFlow()

    private val _recentPlaybacks = MutableStateFlow<List<RecentPlaybackItem>>(emptyList())
    val recentPlaybacks: StateFlow<List<RecentPlaybackItem>> = _recentPlaybacks.asStateFlow()

    private val _recentSearches = MutableStateFlow<List<String>>(emptyList())
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _watchlist.value = loadMediaList(KEY_WATCHLIST)
        _recentlyViewed.value = loadMediaList(KEY_RECENT_VIEWED)
        _recentPlaybacks.value = loadRecentPlaybacks()
        _recentSearches.value = loadStringList(KEY_RECENT_SEARCHES)
    }

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        return runCatching {
            val uri = android.net.Uri.parse(trimmed)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()
            if (!scheme.isNullOrBlank() && !host.isNullOrBlank()) {
                val path = (uri.encodedPath ?: "").trimEnd('/')
                val query = uri.encodedQuery?.let { "?$it" }.orEmpty()
                val port = if (uri.port > 0) ":${uri.port}" else ""
                "$scheme://$host$port$path$query"
            } else {
                trimmed.trimEnd('/')
            }
        }.getOrElse { trimmed.trimEnd('/') }
    }

    fun urlsMatch(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        return normalizeUrl(a) == normalizeUrl(b)
    }

    fun isInWatchlist(url: String, alternateUrl: String? = null): Boolean =
        _watchlist.value.any {
            urlsMatch(it.url, url) || (alternateUrl != null && urlsMatch(it.url, alternateUrl))
        }

    fun toggleWatchlist(item: MediaCardItem, alternateUrl: String? = null): Boolean {
        val current = _watchlist.value.toMutableList()
        val existingIdx = current.indexOfFirst {
            urlsMatch(it.url, item.url) || (alternateUrl != null && urlsMatch(it.url, alternateUrl))
        }
        val added: Boolean
        if (existingIdx >= 0) {
            current.removeAt(existingIdx)
            added = false
        } else {
            current.add(0, item)
            added = true
        }
        _watchlist.value = current
        saveMediaList(KEY_WATCHLIST, current)
        return added
    }

    fun removeFromWatchlist(url: String) {
        val updated = _watchlist.value.filterNot { urlsMatch(it.url, url) }
        _watchlist.value = updated
        saveMediaList(KEY_WATCHLIST, updated)
    }

    fun recordViewed(item: MediaCardItem) {
        val current = _recentlyViewed.value.filterNot { urlsMatch(it.url, item.url) }.toMutableList()
        current.add(0, item)
        val trimmed = current.take(30)
        _recentlyViewed.value = trimmed
        saveMediaList(KEY_RECENT_VIEWED, trimmed)
    }

    fun clearRecentlyViewed() {
        _recentlyViewed.value = emptyList()
        saveMediaList(KEY_RECENT_VIEWED, emptyList())
    }

    fun recordPlaybackRecent(item: RecentPlaybackItem) {
        val clean = item.copy(updatedAtMs = System.currentTimeMillis())
        val updated = buildList {
            add(clean)
            _recentPlaybacks.value.forEach { existing ->
                val sameKey = existing.mediaKey == clean.mediaKey
                val sameShowAndEp = urlsMatch(existing.cardItem.url, clean.cardItem.url) &&
                    existing.episodeData == clean.episodeData &&
                    existing.episodeNumber == clean.episodeNumber
                if (!sameKey && !sameShowAndEp) {
                    add(existing)
                }
            }
        }.take(40)
        _recentPlaybacks.value = updated
        saveRecentPlaybacks(updated)
    }

    fun clearRecentPlaybacks() {
        _recentPlaybacks.value = emptyList()
        saveRecentPlaybacks(emptyList())
    }

    fun addRecentSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        val current = _recentSearches.value.filterNot { it.equals(trimmed, ignoreCase = true) }.toMutableList()
        current.add(0, trimmed)
        val updated = current.take(15)
        _recentSearches.value = updated
        saveStringList(KEY_RECENT_SEARCHES, updated)
    }

    fun removeRecentSearch(query: String) {
        val updated = _recentSearches.value.filterNot { it == query }
        _recentSearches.value = updated
        saveStringList(KEY_RECENT_SEARCHES, updated)
    }

    fun clearRecentSearches() {
        _recentSearches.value = emptyList()
        saveStringList(KEY_RECENT_SEARCHES, emptyList())
    }

    private fun MediaCardItem.toJson(): JSONObject = JSONObject().apply {
        put("title", title)
        put("url", url)
        put("apiName", apiName)
        put("apiKey", apiKey)
        put("posterUrl", posterUrl ?: "")
        put("type", type)
        put("shortType", shortType)
        put("quality", quality ?: "")
        put("score", score ?: "")
        put("year", year ?: 0)
        put("hasSub", hasSub)
        put("hasDub", hasDub)
        put("subEpisodes", subEpisodes ?: 0)
        put("dubEpisodes", dubEpisodes ?: 0)
        put("episodeCount", episodeCount ?: 0)
        val hObj = JSONObject()
        posterHeaders.forEach { (k, v) -> hObj.put(k, v) }
        put("headers", hObj)
    }

    private fun JSONObject.toMediaCardItem(): MediaCardItem {
        val headers = mutableMapOf<String, String>()
        optJSONObject("headers")?.let { hObj ->
            val keys = hObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                headers[k] = hObj.optString(k, "")
            }
        }
        return MediaCardItem(
            title = optString("title", ""),
            url = optString("url", ""),
            apiName = optString("apiName", ""),
            apiKey = optString("apiKey", ""),
            posterUrl = optString("posterUrl", "").takeIf { it.isNotBlank() },
            posterHeaders = headers,
            type = optString("type", ""),
            shortType = optString("shortType", ""),
            quality = optString("quality", "").takeIf { it.isNotBlank() },
            score = optString("score", "").takeIf { it.isNotBlank() },
            year = optInt("year", 0).takeIf { it > 0 },
            hasSub = optBoolean("hasSub", false),
            hasDub = optBoolean("hasDub", false),
            subEpisodes = optInt("subEpisodes", 0).takeIf { it > 0 },
            dubEpisodes = optInt("dubEpisodes", 0).takeIf { it > 0 },
            episodeCount = optInt("episodeCount", 0).takeIf { it > 0 }
        )
    }

    private fun saveMediaList(key: String, list: List<MediaCardItem>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs?.edit()?.putString(key, arr.toString())?.apply()
    }

    private fun loadMediaList(key: String): List<MediaCardItem> {
        val raw = prefs?.getString(key, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    add(arr.getJSONObject(i).toMediaCardItem())
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveRecentPlaybacks(list: List<RecentPlaybackItem>) {
        val arr = JSONArray()
        list.forEach { item ->
            val obj = JSONObject().apply {
                put("mediaKey", item.mediaKey)
                put("cardItem", item.cardItem.toJson())
                put("episodeData", item.episodeData ?: "")
                put("episodeNumber", item.episodeNumber ?: -1)
                put("seasonNumber", item.seasonNumber ?: -1)
                put("episodeTitle", item.episodeTitle ?: "")
                put("thumbnailUrl", item.thumbnailUrl ?: "")
                put("runtimeMinutes", item.runtimeMinutes ?: -1)
                put("score", item.score ?: "")
                put("hasSub", item.hasSub)
                put("hasDub", item.hasDub)
                put("updatedAtMs", item.updatedAtMs)
            }
            arr.put(obj)
        }
        prefs?.edit()?.putString(KEY_RECENT_PLAYBACKS, arr.toString())?.apply()
    }

    private fun loadRecentPlaybacks(): List<RecentPlaybackItem> {
        val raw = prefs?.getString(KEY_RECENT_PLAYBACKS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val cardObj = obj.optJSONObject("cardItem") ?: continue
                    add(
                        RecentPlaybackItem(
                            mediaKey = obj.optString("mediaKey", ""),
                            cardItem = cardObj.toMediaCardItem(),
                            episodeData = obj.optString("episodeData", "").takeIf { it.isNotBlank() },
                            episodeNumber = obj.optInt("episodeNumber", -1).takeIf { it >= 0 },
                            seasonNumber = obj.optInt("seasonNumber", -1).takeIf { it >= 0 },
                            episodeTitle = obj.optString("episodeTitle", "").takeIf { it.isNotBlank() },
                            thumbnailUrl = obj.optString("thumbnailUrl", "").takeIf { it.isNotBlank() },
                            runtimeMinutes = obj.optInt("runtimeMinutes", -1).takeIf { it > 0 },
                            score = obj.optString("score", "").takeIf { it.isNotBlank() },
                            hasSub = obj.optBoolean("hasSub", false),
                            hasDub = obj.optBoolean("hasDub", false),
                            updatedAtMs = obj.optLong("updatedAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveStringList(key: String, list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        prefs?.edit()?.putString(key, arr.toString())?.apply()
    }

    private fun loadStringList(key: String): List<String> {
        val raw = prefs?.getString(key, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i, "")
                    if (s.isNotBlank()) add(s)
                }
            }
        }.getOrDefault(emptyList())
    }
}
