package wot.kairo.provider.data

import android.util.Log
import com.lagradost.cloudstream3.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object AniSkipClient {
    private const val TAG = "AniSkipClient"
    private val malIdCache = ConcurrentHashMap<String, Int>()
    private val skipCache = ConcurrentHashMap<String, List<SkipSegmentInfo>>()

    suspend fun fetchSkipSegments(
        title: String,
        episodeNumber: Int,
        year: Int? = null,
        metaUrl: String? = null,
        isAnimeLike: Boolean = true
    ): List<SkipSegmentInfo> = withContext(Dispatchers.IO) {
        if (!isAnimeLike || episodeNumber <= 0) return@withContext emptyList()
        val cacheKey = "${title.lowercase().trim()}_${year ?: 0}_$episodeNumber"
        skipCache[cacheKey]?.let { return@withContext it }

        val malId = resolveMalId(title = title, year = year, metaUrl = metaUrl)
            ?: return@withContext emptyList()

        val epKey = "${malId}_$episodeNumber"
        skipCache[epKey]?.let {
            skipCache[cacheKey] = it
            return@withContext it
        }

        val apiUrl = "https://api.aniskip.com/v2/skip-times/$malId/$episodeNumber" +
            "?types=op&types=ed&types=mixed-op&types=mixed-ed&types=recap&episodeLength=0"

        val parsed = runCatching {
            val raw = withTimeoutOrNull(8_000L) {
                app.get(
                    url = apiUrl,
                    cacheTime = 60,
                    cacheUnit = TimeUnit.MINUTES
                ).text.trim()
            } ?: return@runCatching emptyList()
            parseSkipTimesJson(raw)
        }.getOrElse {
            Log.d(TAG, "AniSkip request failed for mal=$malId ep=$episodeNumber: ${it.message}")
            emptyList()
        }

        skipCache[epKey] = parsed
        skipCache[cacheKey] = parsed
        parsed
    }

    internal fun parseSkipTimesJson(rawJson: String): List<SkipSegmentInfo> {
        if (!rawJson.startsWith("{")) return emptyList()
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        if (!root.optBoolean("found", false)) return emptyList()
        val results = root.optJSONArray("results") ?: return emptyList()
        return buildList {
            for (i in 0 until results.length()) {
                val obj = results.optJSONObject(i) ?: continue
                val type = obj.optString("skipType", "").trim().lowercase()
                val interval = obj.optJSONObject("interval") ?: continue
                val startSec = interval.optDouble("startTime", -1.0)
                val endSec = interval.optDouble("endTime", -1.0)
                if (startSec < 0.0 || endSec <= startSec) continue
                val label = when (type) {
                    "op", "mixed-op" -> "Skip Intro"
                    "ed", "mixed-ed" -> "Skip Outro"
                    "recap" -> "Skip Recap"
                    else -> "Skip"
                }
                add(
                    SkipSegmentInfo(
                        type = type,
                        label = label,
                        startMs = (startSec * 1000.0).toLong(),
                        endMs = (endSec * 1000.0).toLong()
                    )
                )
            }
        }.sortedBy { it.startMs }
    }

    private suspend fun resolveMalId(
        title: String,
        year: Int?,
        metaUrl: String?
    ): Int? {
        if (!metaUrl.isNullOrBlank()) {
            Regex("""(?:myanimelist\.net/anime/|mal:)(\d+)""", RegexOption.IGNORE_CASE)
                .find(metaUrl)
                ?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?.let { return it }

            Regex("""kitsu:(\d+)""", RegexOption.IGNORE_CASE)
                .find(metaUrl)
                ?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?.let { kitsuId ->
                    malIdCache["kitsu:$kitsuId"]?.let { return it }
                    val mapped = fetchMalIdFromKitsu(kitsuId)
                    if (mapped != null) {
                        malIdCache["kitsu:$kitsuId"] = mapped
                        return mapped
                    }
                }
        }

        val cleanTitle = cleanAnimeTitleForSearch(title)
        if (cleanTitle.isBlank()) return null
        val titleKey = "${cleanTitle.lowercase()}_${year ?: 0}"
        malIdCache[titleKey]?.let { return it }

        val encodedQuery = URLEncoder.encode(cleanTitle, "UTF-8")
        val jikanUrl = "https://api.jikan.moe/v4/anime?q=$encodedQuery&limit=5"
        val found = runCatching {
            val raw = withTimeoutOrNull(8_000L) {
                app.get(url = jikanUrl, cacheTime = 120, cacheUnit = TimeUnit.MINUTES).text.trim()
            } ?: return@runCatching null
            if (!raw.startsWith("{")) return@runCatching null
            val data = JSONObject(raw).optJSONArray("data") ?: return@runCatching null
            val normTarget = normalizeCompareTitle(cleanTitle)
            var bestId: Int? = null
            var bestScore = Int.MIN_VALUE
            for (i in 0 until data.length()) {
                val entry = data.optJSONObject(i) ?: continue
                val id = entry.optInt("mal_id", -1)
                if (id <= 0) continue
                val mainTitle = entry.optString("title", "")
                val enTitle = entry.optString("title_english", "")
                val entryYear = entry.optInt("year", 0).takeIf { it > 0 }
                    ?: entry.optJSONObject("aired")?.optJSONObject("prop")?.optJSONObject("from")?.optInt("year", 0)
                        ?.takeIf { it > 0 }
                var score = 0
                if (normalizeCompareTitle(mainTitle) == normTarget || normalizeCompareTitle(enTitle) == normTarget) {
                    score += 10
                } else if (normalizeCompareTitle(mainTitle).contains(normTarget) || normalizeCompareTitle(enTitle).contains(normTarget)) {
                    score += 4
                }
                if (year != null && entryYear != null && year == entryYear) score += 4
                if (score > bestScore) {
                    bestScore = score
                    bestId = id
                }
            }
            bestId
        }.getOrNull()

        if (found != null) {
            malIdCache[titleKey] = found
        }
        return found
    }

    private suspend fun fetchMalIdFromKitsu(kitsuId: Int): Int? = runCatching {
        val raw = withTimeoutOrNull(7_000L) {
            app.get(
                url = "https://kitsu.io/api/edge/anime/$kitsuId/mappings",
                cacheTime = 120,
                cacheUnit = TimeUnit.MINUTES
            ).text.trim()
        } ?: return@runCatching null
        if (!raw.startsWith("{")) return@runCatching null
        val data = JSONObject(raw).optJSONArray("data") ?: return@runCatching null
        for (i in 0 until data.length()) {
            val attrs = data.optJSONObject(i)?.optJSONObject("attributes") ?: continue
            val site = attrs.optString("externalSite", "")
            if (site.equals("myanimelist/anime", ignoreCase = true)) {
                return@runCatching attrs.optString("externalId", "").toIntOrNull()
            }
        }
        null
    }.getOrNull()

    private fun cleanAnimeTitleForSearch(raw: String): String =
        raw.replace(Regex("""\((?:Dub|Sub|TV|Uncensored)\)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+Season\s+\d+$""", RegexOption.IGNORE_CASE), "")
            .trim()

    private fun normalizeCompareTitle(raw: String): String =
        raw.lowercase().replace(Regex("""[^a-z0-9]"""), "")
}
