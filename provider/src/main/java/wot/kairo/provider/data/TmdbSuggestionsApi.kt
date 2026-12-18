package wot.kairo.provider.data

import com.lagradost.cloudstream3.app
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class TmdbSuggestion(
    val title: String,
    val mediaType: String, // "movie" or "tv"
    val year: String? = null
)

/**
 * Tokenless multi-source suggestion & metadata resolver.
 * Uses direct official public endpoints/web pages across:
 * 1. TMDB public web search (themoviedb.org)
 * 2. AniList open GraphQL API (graphql.anilist.co)
 * 3. MyAnimeList public prefix autocomplete (myanimelist.net)
 * 4. Simkl public search (simkl.com)
 * 5. Trakt public search (trakt.tv)
 * ZERO API keys and ZERO third-party proxies.
 */
object TmdbSuggestionsApi {
    private val webHeaders = mapOf(
        "User-Agent" to "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
        "Accept" to "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8",
        "Accept-Language" to "en-US,en;q=0.9"
    )

    private val cache = ConcurrentHashMap<String, List<TmdbSuggestion>>()

    private data class Candidate(
        val title: String,
        val mediaType: String,
        val year: String?,
        val popularity: Double,
        val sourceWeight: Double
    )

    suspend fun suggest(rawQuery: String, limit: Int = 8): List<TmdbSuggestion> {
        val query = rawQuery.trim()
        if (query.length < 2) return emptyList()

        val cacheKey = query.lowercase()
        cache[cacheKey]?.let { return it.take(limit) }

        val encoded = runCatching { URLEncoder.encode(query, "UTF-8") }.getOrNull() ?: return emptyList()

        val allCandidates = coroutineScope {
            val jobs = listOf(
                async(Dispatchers.IO) { withTimeoutOrNull(4500L) { fetchFromTmdbWeb(encoded) }.orEmpty() },
                async(Dispatchers.IO) { withTimeoutOrNull(4500L) { fetchFromAniList(query) }.orEmpty() },
                async(Dispatchers.IO) { withTimeoutOrNull(4500L) { fetchFromMalPrefix(encoded) }.orEmpty() },
                async(Dispatchers.IO) { withTimeoutOrNull(4500L) { fetchFromSimklWeb(encoded) }.orEmpty() },
                async(Dispatchers.IO) { withTimeoutOrNull(4500L) { fetchFromTraktWeb(encoded) }.orEmpty() }
            )
            jobs.awaitAll().flatten()
        }

        if (allCandidates.isEmpty()) return emptyList()

        val normalizedQuery = query.lowercase()
        data class Merged(
            val title: String,
            val mediaType: String,
            var year: String?,
            var score: Double,
            var hitCount: Int
        )

        val mergedMap = LinkedHashMap<String, Merged>()
        for (cand in allCandidates) {
            val cleanTitle = cand.title.trim()
            if (cleanTitle.isBlank()) continue
            val key = "${cleanTitle.lowercase().replace(Regex("[^a-z0-9\\s]"), "").trim()}|${cand.mediaType}"
            val lower = cleanTitle.lowercase()
            val prefixBonus = when {
                lower == normalizedQuery -> 500.0
                lower.startsWith(normalizedQuery) -> 220.0
                lower.contains(normalizedQuery) -> 80.0
                else -> 0.0
            }
            val itemScore = cand.sourceWeight + (cand.popularity.coerceAtMost(500.0) * 0.25) + prefixBonus
            val existing = mergedMap[key]
            if (existing == null) {
                mergedMap[key] = Merged(
                    title = cleanTitle,
                    mediaType = cand.mediaType,
                    year = cand.year,
                    score = itemScore,
                    hitCount = 1
                )
            } else {
                existing.hitCount += 1
                existing.score += cand.sourceWeight * 0.65
                if (existing.year.isNullOrBlank() && !cand.year.isNullOrBlank()) {
                    existing.year = cand.year
                }
            }
        }

        val ranked = mergedMap.values
            .sortedWith(
                compareByDescending<Merged> { it.hitCount > 1 }
                    .thenByDescending { it.score }
            )
            .take(limit)
            .map { TmdbSuggestion(title = it.title, mediaType = it.mediaType, year = it.year) }

        if (ranked.isNotEmpty()) {
            if (cache.size > 140) cache.clear()
            cache[cacheKey] = ranked
        }
        return ranked
    }

    private suspend fun fetchFromTmdbWeb(encodedQuery: String): List<Candidate> {
        return try {
            val url = "https://www.themoviedb.org/search?query=$encodedQuery"
            val html = app.get(
                url = url,
                headers = webHeaders,
                timeout = 6L,
                cacheTime = 15,
                cacheUnit = TimeUnit.MINUTES
            ).text
            if (html.isBlank()) return emptyList()

            val doc = Jsoup.parse(html)
            val cards = doc.select("div.card.v4.tight, div.search_results div.card")
            val results = ArrayList<Candidate>(12)
            cards.forEachIndexed { idx, card ->
                val link = card.selectFirst("a.result[href], div.title a[href]") ?: return@forEachIndexed
                val href = link.attr("href")
                val mediaType = when {
                    href.contains("/movie/") -> "movie"
                    href.contains("/tv/") -> "tv"
                    else -> return@forEachIndexed
                }
                val title = card.selectFirst("h2")?.text()?.trim()
                    ?: link.text().trim()
                if (title.isBlank()) return@forEachIndexed
                val rawDate = card.selectFirst("span.release_date")?.text()?.trim().orEmpty()
                val year = Regex("\\b(19\\d{2}|20\\d{2})\\b").find(rawDate)?.groupValues?.getOrNull(1)
                results.add(
                    Candidate(
                        title = title,
                        mediaType = mediaType,
                        year = year,
                        popularity = (100.0 - idx * 5.0).coerceAtLeast(10.0),
                        sourceWeight = 120.0
                    )
                )
            }
            results
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private suspend fun fetchFromAniList(query: String): List<Candidate> {
        return try {
            val gql = """
                query (${"$"}s: String, ${"$"}n: Int) {
                  Page(perPage: ${"$"}n) {
                    media(search: ${"$"}s, type: ANIME, sort: [SEARCH_MATCH, POPULARITY_DESC]) {
                      title { english romaji }
                      format
                      startDate { year }
                      popularity
                    }
                  }
                }
            """.trimIndent()
            val payload = JSONObject().apply {
                put("query", gql)
                put("variables", JSONObject().apply {
                    put("s", query)
                    put("n", 8)
                })
            }.toString()

            val req = Request.Builder()
                .url("https://graphql.anilist.co")
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .header("User-Agent", webHeaders["User-Agent"]!!)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            val body = app.baseClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                resp.body?.string().orEmpty()
            }
            if (body.isBlank()) return emptyList()

            val mediaArr = JSONObject(body)
                .optJSONObject("data")
                ?.optJSONObject("Page")
                ?.optJSONArray("media") ?: return emptyList()

            buildList {
                for (i in 0 until mediaArr.length()) {
                    val m = mediaArr.optJSONObject(i) ?: continue
                    val titleObj = m.optJSONObject("title") ?: continue
                    val english = titleObj.optString("english", "").trim().takeIf { it.isNotBlank() && it != "null" }
                    val romaji = titleObj.optString("romaji", "").trim().takeIf { it.isNotBlank() && it != "null" }
                    val title = english ?: romaji ?: continue
                    val format = m.optString("format", "").uppercase()
                    val mediaType = if (format == "MOVIE") "movie" else "tv"
                    val year = m.optJSONObject("startDate")
                        ?.optInt("year", 0)
                        ?.takeIf { it in 1920..2035 }
                        ?.toString()
                    val pop = m.optInt("popularity", 0).toDouble() / 1000.0
                    add(
                        Candidate(
                            title = title,
                            mediaType = mediaType,
                            year = year,
                            popularity = pop,
                            sourceWeight = 95.0
                        )
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private suspend fun fetchFromMalPrefix(encodedQuery: String): List<Candidate> {
        return try {
            val url = "https://myanimelist.net/search/prefix.json?type=anime&keyword=$encodedQuery&v=1"
            val text = app.get(
                url = url,
                headers = webHeaders + ("Accept" to "application/json"),
                timeout = 5L,
                cacheTime = 15,
                cacheUnit = TimeUnit.MINUTES
            ).text
            if (!text.trimStart().startsWith("{")) return emptyList()
            val categories = JSONObject(text).optJSONArray("categories") ?: return emptyList()
            val results = ArrayList<Candidate>(8)
            for (c in 0 until categories.length()) {
                val cat = categories.optJSONObject(c) ?: continue
                val items = cat.optJSONArray("items") ?: continue
                for (i in 0 until items.length()) {
                    val obj = items.optJSONObject(i) ?: continue
                    val name = obj.optString("name", "").trim()
                    if (name.isBlank()) continue
                    val payload = obj.optJSONObject("payload")
                    val rawMediaType = payload?.optString("media_type", "").orEmpty()
                    val mediaType = if (rawMediaType.equals("Movie", ignoreCase = true)) "movie" else "tv"
                    val aired = payload?.optString("aired", "").orEmpty()
                    val year = Regex("\\b(19\\d{2}|20\\d{2})\\b").find(aired)?.groupValues?.getOrNull(1)
                    results.add(
                        Candidate(
                            title = name,
                            mediaType = mediaType,
                            year = year,
                            popularity = (60.0 - i * 4.0).coerceAtLeast(10.0),
                            sourceWeight = 85.0
                        )
                    )
                }
            }
            results
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private suspend fun fetchFromSimklWeb(encodedQuery: String): List<Candidate> {
        return try {
            val url = "https://simkl.com/search/?type=all&q=$encodedQuery"
            val html = app.get(
                url = url,
                headers = webHeaders,
                timeout = 5L,
                cacheTime = 15,
                cacheUnit = TimeUnit.MINUTES
            ).text
            if (html.isBlank()) return emptyList()
            val doc = Jsoup.parse(html)
            val cards = doc.select("a[href*=/movies/], a[href*=/tv/], a[href*=/anime/]")
            val results = ArrayList<Candidate>(10)
            val seen = HashSet<String>()
            cards.forEachIndexed { idx, el ->
                val href = el.attr("href")
                val mediaType = when {
                    href.contains("/movies/") -> "movie"
                    href.contains("/tv/") || href.contains("/anime/") -> "tv"
                    else -> return@forEachIndexed
                }
                val title = el.attr("title").ifBlank {
                    el.selectFirst(".SimklSearchPosterTitle, .title, h3, span")?.text().orEmpty()
                }.ifBlank { el.text() }.trim()
                if (title.length < 2 || title.startsWith("http")) return@forEachIndexed
                val cleanTitle = title.replace(Regex("\\s*\\(\\d{4}\\)$"), "").trim()
                if (!seen.add("${cleanTitle.lowercase()}|$mediaType")) return@forEachIndexed
                val year = Regex("\\b(19\\d{2}|20\\d{2})\\b").find(title + " " + el.parent()?.text().orEmpty())
                    ?.groupValues?.getOrNull(1)
                results.add(
                    Candidate(
                        title = cleanTitle,
                        mediaType = mediaType,
                        year = year,
                        popularity = (55.0 - idx * 3.0).coerceAtLeast(10.0),
                        sourceWeight = 75.0
                    )
                )
            }
            results.take(8)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private suspend fun fetchFromTraktWeb(encodedQuery: String): List<Candidate> {
        return try {
            val url = "https://trakt.tv/search?query=$encodedQuery"
            val html = app.get(
                url = url,
                headers = webHeaders,
                timeout = 5L,
                cacheTime = 15,
                cacheUnit = TimeUnit.MINUTES
            ).text
            if (html.isBlank()) return emptyList()
            val doc = Jsoup.parse(html)
            val items = doc.select("div.grid-item[data-type]")
            val results = ArrayList<Candidate>(10)
            items.forEachIndexed { idx, item ->
                val rawType = item.attr("data-type").lowercase()
                val mediaType = when (rawType) {
                    "movie" -> "movie"
                    "show" -> "tv"
                    else -> return@forEachIndexed
                }
                val title = item.selectFirst("h3.ellipsify, a[title], .titles h3")?.text()?.trim().orEmpty()
                if (title.isBlank()) return@forEachIndexed
                val yearText = item.selectFirst("span.year, .titles .year")?.text().orEmpty()
                val year = Regex("\\b(19\\d{2}|20\\d{2})\\b").find(yearText)?.groupValues?.getOrNull(1)
                results.add(
                    Candidate(
                        title = title,
                        mediaType = mediaType,
                        year = year,
                        popularity = (70.0 - idx * 4.0).coerceAtLeast(10.0),
                        sourceWeight = 88.0
                    )
                )
            }
            results.take(8)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            emptyList()
        }
    }
}
