package com.quarkbox.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.math.abs

/**
 * Shared rate-limiter + bounded retry executor for keyless public metadata APIs
 * (iTunes Search, Bangumi, TVmaze). All failures degrade silently and never crash scraping.
 */
internal class ThrottledPublicApiHelper(
    private val minIntervalMs: Long,
    private val maxRetries: Int = 2,
    private val baseRetryDelayMs: Long = 700L,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val sleeper: suspend (Long) -> Unit = { delay(it) }
) {
    private val mutex = Mutex()
    private var lastRequestAtMs: Long = 0L

    suspend fun fetchText(http: OkHttpClient, request: Request): String? = withContext(Dispatchers.IO) {
        var attempt = 0
        while (attempt <= maxRetries) {
            mutex.withLock {
                val wait = lastRequestAtMs + minIntervalMs - nowMs()
                if (wait > 0L) sleeper(wait)
                lastRequestAtMs = nowMs()
            }
            val result = runCatching {
                http.newCall(request).execute().use { res ->
                    when {
                        res.isSuccessful -> FetchOutcome.Success(res.body?.string().orEmpty())
                        res.code == 429 || res.code in 500..599 -> FetchOutcome.Retryable
                        else -> FetchOutcome.Terminal
                    }
                }
            }.getOrElse { FetchOutcome.Retryable }

            when (result) {
                is FetchOutcome.Success -> return@withContext result.body
                FetchOutcome.Terminal -> return@withContext null
                FetchOutcome.Retryable -> {
                    attempt++
                    if (attempt <= maxRetries) {
                        sleeper(baseRetryDelayMs * attempt)
                    }
                }
            }
        }
        null
    }

    private sealed interface FetchOutcome {
        data class Success(val body: String) : FetchOutcome
        data object Retryable : FetchOutcome
        data object Terminal : FetchOutcome
    }
}

data class ItunesArtworkCandidate(
    val trackId: String,
    val title: String,
    val year: Int?,
    val isTv: Boolean,
    val posterUrl: String,
    val isSquare: Boolean,
    val country: String,
    val genre: String = "",
    val intro: String = "",
    val artistName: String = ""
)

data class BangumiPosterCandidate(
    val id: String,
    val name: String,
    val nameCn: String,
    val year: Int?,
    val posterUrl: String,
    val rating: Double = 0.0
)

data class TvmazePosterCandidate(
    val id: String,
    val name: String,
    val year: Int?,
    val posterUrl: String,
    val rating: Double = 0.0
)

/**
 * Keyless iTunes Search API client with explicit storefront country fallback.
 *
 * - Movies (`media=movie&entity=movie`): artwork is portrait (2:3), upgraded to `600x900bb`.
 * - TV shows (`media=tvShow&entity=tvSeason`): artwork is usually 1:1 square (`600x600bb`),
 *   marked `isSquare = true` so callers only use it as a last-resort fallback when no portrait
 *   poster exists from any other source.
 */
class ItunesPosterClient(
    private val http: OkHttpClient,
    private val apiBase: String = "https://itunes.apple.com",
    minIntervalMs: Long = 350L,
    maxRetries: Int = 2,
    baseRetryDelayMs: Long = 600L
) {
    private val throttle = ThrottledPublicApiHelper(
        minIntervalMs = minIntervalMs,
        maxRetries = maxRetries,
        baseRetryDelayMs = baseRetryDelayMs
    )

    companion object {
        private val SIZE_SUFFIX_REGEX = Regex("""/\d+x\d+(?:bb)?\.(jpg|jpeg|png|webp)$""", RegexOption.IGNORE_CASE)

        /**
         * Upgrades iTunes artwork URL resolution and classifies whether it is 1:1 square.
         * Movies on iTunes use 2:3 vertical posters (`600x900bb`); TV seasons default to 1:1 square
         * (`600x600bb`) unless the URL itself advertises a portrait ratio.
         */
        fun normalizeArtwork(rawUrl: String, isTv: Boolean): Pair<String, Boolean> {
            val trimmed = rawUrl.trim()
            if (trimmed.isBlank()) return "" to isTv
            val dimMatch = Regex("""/(\d+)x(\d+)(?:bb)?\.(jpg|jpeg|png|webp)$""", RegexOption.IGNORE_CASE)
                .find(trimmed)
            val rawW = dimMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 100
            val rawH = dimMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 100
            val urlSuggestsPortrait = rawH > rawW && (rawW.toDouble() / rawH.toDouble()) in 0.55..0.78
            val isSquare = if (!isTv) {
                false
            } else {
                !urlSuggestsPortrait
            }
            val targetSuffix = if (isSquare) "/600x600bb.jpg" else "/600x900bb.jpg"
            val upgraded = if (SIZE_SUFFIX_REGEX.containsMatchIn(trimmed)) {
                SIZE_SUFFIX_REGEX.replace(trimmed, targetSuffix)
            } else {
                trimmed
            }
            return upgraded to isSquare
        }
    }

    suspend fun searchWithCountryFallback(
        queries: List<String>,
        isTv: Boolean,
        countries: List<String>,
        yearHint: Int?,
        titleScorer: (candTitle: String, candOrig: String) -> Double
    ): ItunesArtworkCandidate? {
        val cleanQueries = queries.map { it.trim() }.filter { it.length >= 2 }.distinct().take(3)
        val cleanCountries = countries.map { it.trim().lowercase() }.filter { it.length == 2 }.distinct()
        if (cleanQueries.isEmpty() || cleanCountries.isEmpty()) return null

        var bestSquareFallback: Pair<Double, ItunesArtworkCandidate>? = null
        for (country in cleanCountries) {
            for (q in cleanQueries) {
                val items = searchSingle(q, isTv, country)
                val scored = pickBest(items, yearHint, titleScorer)
                if (scored != null) {
                    val (score, cand) = scored
                    if (!cand.isSquare) {
                        return cand
                    }
                    if (bestSquareFallback == null || score > bestSquareFallback.first) {
                        bestSquareFallback = scored
                    }
                }
            }
        }
        return bestSquareFallback?.second
    }

    private suspend fun searchSingle(query: String, isTv: Boolean, country: String): List<ItunesArtworkCandidate> {
        val media = if (isTv) "tvShow" else "movie"
        val entity = if (isTv) "tvSeason" else "movie"
        val url = "$apiBase/search?term=${URLEncoder.encode(query, "UTF-8")}&country=$country&media=$media&entity=$entity&limit=8"
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", QuarkClient.WEB_UA)
            .get()
            .build()
        val body = throttle.fetchText(http, req) ?: return emptyList()
        return runCatching {
            val results = JSONObject(body).optJSONArray("results") ?: JSONArray()
            buildList {
                for (i in 0 until results.length()) {
                    val o = results.optJSONObject(i) ?: continue
                    val rawTitle = if (isTv) {
                        o.optString("collectionName").ifBlank { o.optString("artistName") }
                    } else {
                        o.optString("trackName").ifBlank { o.optString("collectionName") }
                    }.trim()
                    if (rawTitle.isBlank()) continue
                    val rawArt = o.optString("artworkUrl100").ifBlank { o.optString("artworkUrl60") }.trim()
                    val (artUrl, isSq) = normalizeArtwork(rawArt, isTv)
                    if (artUrl.isBlank()) continue
                    val dateStr = o.optString("releaseDate")
                    val yr = Regex("""(19|20)\d{2}""").find(dateStr)?.value?.toIntOrNull()
                    val id = o.optString("trackId").ifBlank { o.optString("collectionId") }.ifBlank { "${country}_$i" }
                    add(
                        ItunesArtworkCandidate(
                            trackId = id,
                            title = rawTitle,
                            year = yr,
                            isTv = isTv,
                            posterUrl = artUrl,
                            isSquare = isSq,
                            country = country,
                            genre = o.optString("primaryGenreName").trim(),
                            intro = o.optString("longDescription").ifBlank { o.optString("shortDescription") }.trim(),
                            artistName = o.optString("artistName").trim()
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun pickBest(
        items: List<ItunesArtworkCandidate>,
        yearHint: Int?,
        titleScorer: (String, String) -> Double
    ): Pair<Double, ItunesArtworkCandidate>? {
        var best: Pair<Double, ItunesArtworkCandidate>? = null
        for (c in items) {
            val sim = titleScorer(c.title, c.artistName)
            if (sim < 0.52) continue
            if (yearHint != null && c.year != null && abs(yearHint - c.year) > 3 && sim < 0.90) continue
            var score = sim * 100.0
            if (yearHint != null && c.year != null) {
                val diff = abs(yearHint - c.year)
                score += when {
                    diff == 0 -> 20.0
                    diff == 1 -> 10.0
                    else -> -diff * 4.0
                }
            }
            if (!c.isSquare) score += 8.0
            if (best == null || score > best.first) {
                best = score to c
            }
        }
        return best
    }
}

/**
 * Keyless Bangumi public API client for anime posters (`type=2`), with throttling + bounded retry.
 */
class BangumiPosterClient(
    private val http: OkHttpClient,
    private val apiBase: String = "https://api.bgm.tv",
    minIntervalMs: Long = 600L,
    maxRetries: Int = 2,
    baseRetryDelayMs: Long = 800L
) {
    private val throttle = ThrottledPublicApiHelper(
        minIntervalMs = minIntervalMs,
        maxRetries = maxRetries,
        baseRetryDelayMs = baseRetryDelayMs
    )

    suspend fun searchBestPoster(
        queries: List<String>,
        yearHint: Int?,
        titleScorer: (candTitle: String, candOrig: String) -> Double
    ): BangumiPosterCandidate? {
        val cleanQueries = queries.map { it.trim() }.filter { it.length >= 2 }.distinct().take(3)
        for (q in cleanQueries) {
            val items = searchSingle(q)
            val best = pickBest(items, yearHint, titleScorer)
            if (best != null) return best
        }
        return null
    }

    private suspend fun searchSingle(query: String): List<BangumiPosterCandidate> {
        val encoded = URLEncoder.encode(query, "UTF-8").replace("+", "%20")
        val url = "$apiBase/search/subject/$encoded?type=2&responseGroup=medium&max_results=8"
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "QPlayer/1.0 (Android TV Media Player)")
            .get()
            .build()
        val body = throttle.fetchText(http, req) ?: return emptyList()
        return runCatching {
            val list = JSONObject(body).optJSONArray("list") ?: JSONArray()
            buildList {
                for (i in 0 until list.length()) {
                    val o = list.optJSONObject(i) ?: continue
                    val id = o.optInt("id", 0)
                    if (id <= 0) continue
                    val images = o.optJSONObject("images") ?: continue
                    val rawUrl = images.optString("large").ifBlank { images.optString("common") }.trim()
                    if (rawUrl.isBlank()) continue
                    val safeUrl = if (rawUrl.startsWith("http://")) "https://${rawUrl.removePrefix("http://")}" else rawUrl
                    val airDate = o.optString("air_date")
                    val yr = Regex("""(19|20)\d{2}""").find(airDate)?.value?.toIntOrNull()
                    add(
                        BangumiPosterCandidate(
                            id = id.toString(),
                            name = o.optString("name").trim(),
                            nameCn = o.optString("name_cn").trim(),
                            year = yr,
                            posterUrl = safeUrl,
                            rating = o.optJSONObject("rating")?.optDouble("score", 0.0) ?: 0.0
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun pickBest(
        items: List<BangumiPosterCandidate>,
        yearHint: Int?,
        titleScorer: (String, String) -> Double
    ): BangumiPosterCandidate? {
        var best: Pair<Double, BangumiPosterCandidate>? = null
        for (c in items) {
            val sim = titleScorer(c.nameCn.ifBlank { c.name }, c.name)
            if (sim < 0.50) continue
            if (yearHint != null && c.year != null && abs(yearHint - c.year) > 3 && sim < 0.90) continue
            var score = sim * 100.0
            if (yearHint != null && c.year != null) {
                val diff = abs(yearHint - c.year)
                score += when {
                    diff == 0 -> 20.0
                    diff == 1 -> 10.0
                    else -> -diff * 4.0
                }
            }
            if (best == null || score > best.first) best = score to c
        }
        return best?.second
    }
}

/**
 * Keyless TVmaze public API client for Western TV posters, with throttling + bounded retry.
 */
class TvmazePosterClient(
    private val http: OkHttpClient,
    private val apiBase: String = "https://api.tvmaze.com",
    minIntervalMs: Long = 550L,
    maxRetries: Int = 2,
    baseRetryDelayMs: Long = 900L
) {
    private val throttle = ThrottledPublicApiHelper(
        minIntervalMs = minIntervalMs,
        maxRetries = maxRetries,
        baseRetryDelayMs = baseRetryDelayMs
    )

    suspend fun searchBestPoster(
        queries: List<String>,
        yearHint: Int?,
        titleScorer: (candTitle: String, candOrig: String) -> Double
    ): TvmazePosterCandidate? {
        val cleanQueries = queries.map { it.trim() }.filter { it.length >= 2 }.distinct().take(3)
        for (q in cleanQueries) {
            val items = searchSingle(q)
            val best = pickBest(items, yearHint, titleScorer)
            if (best != null) return best
        }
        return null
    }

    private suspend fun searchSingle(query: String): List<TvmazePosterCandidate> {
        val url = "$apiBase/search/shows?q=${URLEncoder.encode(query, "UTF-8")}"
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "QPlayer/1.0 (Android TV Media Player)")
            .get()
            .build()
        val body = throttle.fetchText(http, req) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(body)
            buildList {
                for (i in 0 until arr.length()) {
                    val show = arr.optJSONObject(i)?.optJSONObject("show") ?: continue
                    val id = show.optInt("id", 0)
                    if (id <= 0) continue
                    val img = show.optJSONObject("image") ?: continue
                    val rawUrl = img.optString("original").ifBlank { img.optString("medium") }.trim()
                    if (rawUrl.isBlank()) continue
                    val safeUrl = if (rawUrl.startsWith("http://")) "https://${rawUrl.removePrefix("http://")}" else rawUrl
                    val premiered = show.optString("premiered")
                    val yr = Regex("""(19|20)\d{2}""").find(premiered)?.value?.toIntOrNull()
                    add(
                        TvmazePosterCandidate(
                            id = id.toString(),
                            name = show.optString("name").trim(),
                            year = yr,
                            posterUrl = safeUrl,
                            rating = show.optJSONObject("rating")?.optDouble("average", 0.0) ?: 0.0
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun pickBest(
        items: List<TvmazePosterCandidate>,
        yearHint: Int?,
        titleScorer: (String, String) -> Double
    ): TvmazePosterCandidate? {
        var best: Pair<Double, TvmazePosterCandidate>? = null
        for (c in items) {
            val sim = titleScorer(c.name, "")
            if (sim < 0.55) continue
            if (yearHint != null && c.year != null && abs(yearHint - c.year) > 3 && sim < 0.90) continue
            var score = sim * 100.0
            if (yearHint != null && c.year != null) {
                val diff = abs(yearHint - c.year)
                score += when {
                    diff == 0 -> 20.0
                    diff == 1 -> 10.0
                    else -> -diff * 4.0
                }
            }
            if (best == null || score > best.first) best = score to c
        }
        return best?.second
    }
}
