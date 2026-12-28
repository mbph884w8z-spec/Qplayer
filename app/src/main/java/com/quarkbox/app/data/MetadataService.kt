package com.quarkbox.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.quarkbox.app.ui.components.ClearLogoCache
import com.quarkbox.app.ui.components.ClearLogoPixelHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 3-tier HD Poster & Metadata Engine v3 with Cross-Engine Original-Title Fusion,
 * Wildcard Anti-Censorship Mask Matching & Strict Confidence Guard.
 */
class MetadataService(
    private val store: AppStore,
    private val tmdbApiKeyProvider: () -> String? = { TmdbKeyStore.getKey(store.appContext) },
    private val omdbApiKeyProvider: () -> String? = { OmdbService.getKey(store.appContext) },
    private val tmdbApiBase: String = TMDB_API_BASE,
    private val tmdbImgBase: String = TMDB_IMG_BASE,
    httpClient: OkHttpClient? = null,
    itunesApiBase: String = "https://itunes.apple.com",
    bangumiApiBase: String = "https://api.bgm.tv",
    tvmazeApiBase: String = "https://api.tvmaze.com",
    freeApiMinIntervalMs: Long? = null
) {

    private val http: OkHttpClient = httpClient ?: OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    internal val itunesClient = ItunesPosterClient(
        http = http,
        apiBase = itunesApiBase,
        minIntervalMs = freeApiMinIntervalMs ?: 350L
    )
    internal val bangumiClient = BangumiPosterClient(
        http = http,
        apiBase = bangumiApiBase,
        minIntervalMs = freeApiMinIntervalMs ?: 600L
    )
    internal val tvmazeClient = TvmazePosterClient(
        http = http,
        apiBase = tvmazeApiBase,
        minIntervalMs = freeApiMinIntervalMs ?: 550L
    )

    /** 当前是否已在本机设置页配置有效 TMDB API Key。 */
    fun hasTmdbApiKey(): Boolean = !resolveTmdbApiKey().isNullOrBlank()

    private fun resolveTmdbApiKey(): String? =
        runCatching { tmdbApiKeyProvider()?.trim() }.getOrNull()?.takeIf { it.isNotBlank() }

    companion object {
        private const val TAG = "QuarkBoxMeta"

        private const val TMDB_API_BASE = "https://api.tmdb.org/3"
        private const val TMDB_IMG_BASE = "https://image.tmdb.org/t/p"
        // H19/v3：logo 选择规则版本，写入 .lang 标记；v3 优先原生透明 PNG 并避开实心黑底矩形
        private const val LOGO_RULE_VERSION = "v3:"
        // 海报规则版本：v3 起严格 TMDB 中文海报优先（zh-CN > 其他中文 > 英文/无字）并静默升级旧缓存
        const val POSTER_FILE_PREFIX = "tmdb_v3_"
        // 五源海报缓存前缀（Bangumi / iTunes / TVmaze 命中结果同样走现有 coverDir 缓存，不重复请求）
        const val FIVE_SOURCE_POSTER_PREFIX = "poster_v5_"
        // 横版背景规则版本：v72 起优先 TMDB original 档（失败回退 w1280）并静默升级旧低清剧照
        const val BACKDROP_FILE_PREFIX = "tmdb_hd_"
        // H20：简介语言回退顺序（简体优先，繁体次之，英文兜底）
        private val OVERVIEW_LANG_FALLBACK = listOf("zh-CN", "zh-TW", "zh-HK", "en-US")

        fun logoLangRank(lang: String, country: String): Int {
            val l = lang.trim().lowercase()
            val c = country.trim().uppercase()
            return when {
                l == "zh" && c == "CN" -> 0
                l == "zh" && c != "TW" && c != "HK" -> 1
                l == "zh" -> 2
                l == "en" -> 3
                else -> 4
            }
        }

        private data class TmdbPosterEntry(
            val path: String,
            val lang: String,
            val country: String,
            val avg: Double,
            val votes: Int,
            val width: Int
        )

        private fun parseValidTmdbPosters(posters: JSONArray?): List<TmdbPosterEntry> {
            if (posters == null || posters.length() == 0) return emptyList()
            val all = ArrayList<TmdbPosterEntry>()
            for (i in 0 until posters.length()) {
                val p = posters.optJSONObject(i) ?: continue
                val fp = p.optString("file_path").orEmpty()
                if (fp.isBlank()) continue
                val ratio = p.optDouble("aspect_ratio", 0.667)
                val w = p.optInt("width", 500)
                if (ratio !in 0.55..0.78 || w < 400) continue
                val lang = p.optString("iso_639_1").trim().lowercase()
                    .let { if (it == "null" || it == "xx") "" else it }
                val country = p.optString("iso_3166_1").trim().uppercase()
                all.add(
                    TmdbPosterEntry(
                        path = fp,
                        lang = lang,
                        country = country,
                        avg = p.optDouble("vote_average", 0.0),
                        votes = p.optInt("vote_count", 0),
                        width = w
                    )
                )
            }
            return all
        }

        /** 仅挑选 TMDB 中文竖版海报（简体 zh-CN > 其他中文），无中文海报返回空串。 */
        fun selectBestZhPosterPath(posters: JSONArray?): String {
            val all = parseValidTmdbPosters(posters)
            if (all.isEmpty()) return ""

            val tier0ZhCn = all.filter { it.lang == "zh" && it.country == "CN" }
                .sortedWith(
                    compareByDescending<TmdbPosterEntry> { it.avg }
                        .thenByDescending { it.votes }
                        .thenByDescending { it.width }
                )
            if (tier0ZhCn.isNotEmpty()) return tier0ZhCn.first().path

            val tier1OtherZh = all.filter { it.lang == "zh" }
                .sortedWith(
                    compareByDescending<TmdbPosterEntry> { it.country != "TW" && it.country != "HK" }
                        .thenByDescending { it.avg }
                        .thenByDescending { it.votes }
                        .thenByDescending { it.width }
                )
            if (tier1OtherZh.isNotEmpty()) return tier1OtherZh.first().path
            return ""
        }

        /** 挑选 TMDB 英文/无字/其余合格竖版海报（供欧美片在 iTunes/TVmaze 未命中后回退）。 */
        fun selectBestEnOrTextlessPosterPath(posters: JSONArray?, fallbackPosterPath: String = ""): String {
            val all = parseValidTmdbPosters(posters)
            if (all.isEmpty()) return fallbackPosterPath

            val tier2EnOrTextless = all.filter { it.lang == "en" || it.lang.isEmpty() }
                .sortedWith(
                    compareByDescending<TmdbPosterEntry> { it.votes >= 5 }
                        .thenByDescending { it.avg }
                        .thenByDescending { it.votes }
                        .thenByDescending { it.width }
                )
            if (tier2EnOrTextless.isNotEmpty()) return tier2EnOrTextless.first().path

            return all.filter { it.lang != "zh" }
                .maxWithOrNull(compareBy<TmdbPosterEntry> { it.avg }.thenBy { it.votes }.thenBy { it.width })?.path
                ?: fallbackPosterPath
        }

        /**
         * 纯 JVM 可测的海报严格中文优先择优逻辑（现行顺序不变）：
         *  - 过滤竖版比例（0.55..0.78）与分辨率（width >= 400）；
         *  - Tier 0：简体中文海报（zh-CN），按评分 > 票数 > 宽度排序；
         *  - Tier 1：其他中文海报（generic zh 优先于 zh-TW/zh-HK），按评分 > 票数 > 宽度排序；
         *  - Tier 2：英文或无字官方主海报（en / blank / xx / null）；
         *  - Tier 3：其余任意合格竖版 -> fallbackPosterPath。
         */
        fun selectBestPosterPath(posters: JSONArray?, fallbackPosterPath: String = ""): String {
            val zh = selectBestZhPosterPath(posters)
            if (zh.isNotBlank()) return zh
            return selectBestEnOrTextlessPosterPath(posters, fallbackPosterPath)
        }

        /**
         * 纯 JVM 可测的 TMDB 横版背景图择优逻辑：
         *  - 过滤标准横版比例（1.45..2.10）且宽度 >= 1000；
         *  - 优先无字剧照（iso_639_1 为空/null/xx），再优先 1920+ 原图档、高评分、高票数、大宽度；
         *  - 否则回退 fallbackBackdropPath。
         */
        fun selectBestBackdropPath(backdrops: JSONArray?, fallbackBackdropPath: String = ""): String {
            if (backdrops == null || backdrops.length() == 0) return fallbackBackdropPath
            data class BEntry(
                val path: String,
                val isTextless: Boolean,
                val isFullHd: Boolean,
                val avg: Double,
                val votes: Int,
                val width: Int
            )
            val all = ArrayList<BEntry>()
            for (i in 0 until backdrops.length()) {
                val b = backdrops.optJSONObject(i) ?: continue
                val fp = b.optString("file_path").orEmpty()
                if (fp.isBlank()) continue
                val ratio = b.optDouble("aspect_ratio", 1.778)
                val w = b.optInt("width", 1280)
                if (ratio !in 1.45..2.10 || w < 1000) continue
                val lang = b.optString("iso_639_1").trim().lowercase()
                val textless = lang.isEmpty() || lang == "null" || lang == "xx"
                all.add(
                    BEntry(
                        path = fp,
                        isTextless = textless,
                        isFullHd = w >= 1920,
                        avg = b.optDouble("vote_average", 0.0),
                        votes = b.optInt("vote_count", 0),
                        width = w
                    )
                )
            }
            if (all.isEmpty()) return fallbackBackdropPath
            return all.sortedWith(
                compareByDescending<BEntry> { it.isTextless }
                    .thenByDescending { it.isFullHd }
                    .thenByDescending { it.avg }
                    .thenByDescending { it.votes }
                    .thenByDescending { it.width }
            ).first().path
        }

        data class LogoCandidateInfo(
            val path: String,
            val langTag: String,
            val rank: Int,
            val avg: Double,
            val votes: Int,
            val isPng: Boolean
        )

        /** 排序 TMDB Logo 候选：PNG 优先 > 语言优先级 > 评分 > 票数。 */
        fun sortLogoCandidates(logos: JSONArray?): List<LogoCandidateInfo> {
            if (logos == null || logos.length() == 0) return emptyList()
            val list = ArrayList<LogoCandidateInfo>()
            for (i in 0 until logos.length()) {
                val lo = logos.optJSONObject(i) ?: continue
                val fp = lo.optString("file_path").orEmpty()
                if (fp.isBlank()) continue
                val lang = lo.optString("iso_639_1").orEmpty()
                val country = lo.optString("iso_3166_1").orEmpty()
                val votes = lo.optInt("vote_count", 0)
                val avg = lo.optDouble("vote_average", 0.0)
                val rank = logoLangRank(lang, country)
                val isPng = fp.endsWith(".png", ignoreCase = true)
                val langTag = when {
                    lang.isBlank() || lang.equals("xx", ignoreCase = true) -> "none"
                    country.isBlank() -> lang.lowercase()
                    else -> "${lang.lowercase()}-${country.uppercase()}"
                }
                list.add(LogoCandidateInfo(fp, langTag, rank, avg, votes, isPng))
            }
            return list.sortedWith(
                compareByDescending<LogoCandidateInfo> { it.isPng }
                    .thenBy { it.rank }
                    .thenByDescending { it.avg }
                    .thenByDescending { it.votes }
            )
        }
    }

    @Volatile
    private var doubanBlockedUntil: Long = 0L

    @Volatile
    private var lastDoubanAt: Long = 0L

    @Volatile
    private var lastWmdbAt: Long = 0L

    private val legitTrailingAcronyms = setOf(
        "FA", "TV", "HD", "4K", "2K", "3D", "SP", "OVA", "OAD", "OST", "EX", "DX", "GT", "GX", "II", "III", "IV", "VI", "AI", "VR", "AR", "VIP"
    )

    data class MaskedCjkInfo(
        val demaskedQuery: String,
        val anchoredRegex: Regex,
        val anchorCount: Int
    )

    fun extractMaskedCjk(rawTitle: String): MaskedCjkInfo? {
        val s = stripSeasonSuffix(rawTitle).trim()
        if (!MediaParser.hasCjk(s)) return null
        val tokens = Regex("""[\u4e00-\u9fa5\d]+|[A-Z]{1,3}""").findAll(s).map { it.value }.toList()
        if (tokens.size < 2) return null

        val sbQuery = StringBuilder()
        val sbRegex = StringBuilder("^")
        var maskCount = 0
        var cjkChars = 0
        var anchorCount = 0

        for (i in tokens.indices) {
            val tok = tokens[i]
            val isUpperLetters = tok.all { it in 'A'..'Z' }
            val isTrailing = i == tokens.lastIndex
            val prevIsCjk = i > 0 && MediaParser.hasCjk(tokens[i - 1])
            val nextIsCjk = i + 1 < tokens.size && MediaParser.hasCjk(tokens[i + 1])

            if (isUpperLetters && (prevIsCjk || nextIsCjk) && !(isTrailing && tok in legitTrailingAcronyms)) {
                maskCount++
                val maxSpan = minOf(4, tok.length + 2)
                sbRegex.append(".{0,$maxSpan}")
            } else {
                val normTok = MediaParser.normalizeKey(tok)
                sbQuery.append(tok)
                sbRegex.append(Regex.escape(normTok))
                cjkChars += tok.count { it in '\u4E00'..'\u9FFF' }
                anchorCount += normTok.length
            }
        }
        if (maskCount == 0 || cjkChars < 2 || anchorCount < 2) return null
        sbRegex.append("$")
        val dq = sbQuery.toString().trim()
        if (dq.length < 2) return null
        return MaskedCjkInfo(dq, Regex(sbRegex.toString(), RegexOption.IGNORE_CASE), anchorCount)
    }

    fun matchesWildcardMask(maskedLocalTitle: String, candTitle: String): Boolean {
        val info = extractMaskedCjk(maskedLocalTitle) ?: return false
        val normCand = MediaParser.normalizeKey(stripSeasonSuffix(candTitle))
        if (normCand.length < info.anchorCount + 1) return false
        return info.anchoredRegex.matches(normCand)
    }

    fun buildQueryVariants(rawTitle: String, altTitle: String = ""): List<String> {
        val list = ArrayList<String>()
        val seen = HashSet<String>()
        fun add(q: String) {
            val t = Regex("""\s{2,}""").replace(q.trim(' ', '-', '_', '.', ':', '：', '/', '|'), " ")
            if (t.length >= 2 && seen.add(t.lowercase())) list.add(t)
        }

        val baseQ = rawTitle.trim()
        var clean = Regex("""\[[^\]]*]|【[^】]*】|「[^」]*」|『[^』]*』|\([^)]*\)|（[^）]*）""").replace(baseQ, " ")
        clean = Regex(
            """(限定版|加长版|导演剪辑版|未删减版?|重映版|修复版|珍藏版|国英双语|国粤双语|中英双字|特效字幕)""",
            RegexOption.IGNORE_CASE
        ).replace(clean, " ")
        clean = MediaParser.collapseSpacedCjk(Regex("""\s{2,}""").replace(clean, " ").trim())

        extractMaskedCjk(clean)?.let { add(it.demaskedQuery) }
        add(clean)

        Regex("""^([\u4e00-\u9fa5][\u4e00-\u9fa5\d：:·\-\s]{1,32})\s+[A-Za-z]""").find(clean)?.let {
            add(it.groupValues[1])
        }
        val colonIdx = clean.indexOfAny(charArrayOf(':', '：'))
        if (colonIdx > 1) {
            add(clean.substring(0, colonIdx))
            add(clean.replace(':', ' ').replace('：', ' '))
        }
        if (altTitle.isNotBlank()) add(altTitle)
        Regex("""([A-Za-z][A-Za-z0-9\s:'\-]{3,})""").find(clean)?.let { m ->
            val en = m.groupValues[1].trim()
            add(en)
            val words = Regex("""[A-Za-z0-9]+""").findAll(en).map { it.value }.toList()
            if (words.size >= 3) {
                val prefix2 = "${words[0]} ${words[1]}"
                if (prefix2.length >= 5) add(prefix2)
            }
        }
        add(baseQ)
        return list
    }

    suspend fun search(query: String, altTitle: String = ""): List<MetaSearchResult> = withContext(Dispatchers.IO) {
        val variants = buildQueryVariants(query, altTitle)
        val collected = ArrayList<MetaSearchResult>()
        val seen = HashSet<String>()

        fun absorb(items: List<MetaSearchResult>) {
            for (r in items) {
                val k = "${r.source}:${r.id}:${MediaParser.normalizeKey(r.title)}"
                if (seen.add(k)) collected.add(r)
            }
        }

        for (q in variants) {
            val needCrossLangEnrich = !MediaParser.hasCjk(q) || altTitle.isNotBlank()

            // Tier 1: Douban Rexxar
            var douban = emptyList<MetaSearchResult>()
            if (System.currentTimeMillis() > doubanBlockedUntil) {
                douban = runCatching { searchDouban(q) }.getOrDefault(emptyList())
                absorb(douban)
            }
            Log.d(TAG, "search '$q' -> douban=${douban.size}")

            // Tier 2: Maoyan (always fuse when cross-language or when Douban returned empty / weak lexical match)
            val hasStrongDirect = collected.any { titleSimilarity(query, altTitle, it.title, it.originalTitle) >= 0.78 }
            if (douban.isEmpty() || needCrossLangEnrich || !hasStrongDirect) {
                val maoyan = runCatching { searchMaoyan(q) }.getOrDefault(emptyList())
                absorb(maoyan)
                Log.d(TAG, "search '$q' -> maoyan=${maoyan.size}, 累计=${collected.size}")
            }

            crossEnrichOriginalTitles(collected)

            if (collected.any { titleSimilarity(query, altTitle, it.title, it.originalTitle) >= 0.78 }) {
                return@withContext collected
            }

            // Tier 3: WMDB fallback when both Douban & Maoyan returned nothing
            if (collected.isEmpty()) {
                val wmdb = runCatching { searchWmdb(q) }.getOrDefault(emptyList())
                absorb(wmdb)
                crossEnrichOriginalTitles(collected)
                Log.d(TAG, "search '$q' -> wmdb=${wmdb.size}")
            }
        }
        collected
    }

    private fun crossEnrichOriginalTitles(list: MutableList<MetaSearchResult>) {
        val origByTitleYear = HashMap<String, String>()
        val origByTitle = HashMap<String, String>()
        for (r in list) {
            if (r.originalTitle.isBlank()) continue
            val nt = MediaParser.normalizeKey(stripSeasonSuffix(r.title))
            if (nt.isEmpty()) continue
            if (r.year != null) origByTitleYear.putIfAbsent("$nt:${r.year}", r.originalTitle)
            origByTitle.putIfAbsent(nt, r.originalTitle)
        }
        for (i in list.indices) {
            val r = list[i]
            if (r.originalTitle.isNotBlank()) continue
            val nt = MediaParser.normalizeKey(stripSeasonSuffix(r.title))
            if (nt.isEmpty()) continue
            val found = (if (r.year != null) origByTitleYear["$nt:${r.year}"] else null) ?: origByTitle[nt]
            if (!found.isNullOrBlank()) {
                list[i] = r.copy(originalTitle = found)
            }
        }
    }

    private suspend fun waitDoubanSlot() {
        val wait = lastDoubanAt + 780L - System.currentTimeMillis()
        if (wait > 0L) delay(wait)
        lastDoubanAt = System.currentTimeMillis()
    }

    private fun upgradeDoubanPosterUrl(url: String): String {
        if (url.isBlank()) return ""
        return Regex("""/h/\d+/""").replace(url, "/h/800/")
    }

    private suspend fun searchDouban(query: String): List<MetaSearchResult> {
        val url = "https://m.douban.com/rexxar/api/v2/search?q=${enc(query)}&count=12"
        for (attempt in 0..1) {
            waitDoubanSlot()
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", QuarkClient.WEB_UA)
                .header("Referer", "https://m.douban.com/search/")
                .header("Accept", "application/json")
                .get()
                .build()
            http.newCall(req).execute().use { res ->
                if (res.code == 403 || res.code == 429) {
                    if (attempt == 0) {
                        delay(1500L)
                        return@use
                    }
                    doubanBlockedUntil = System.currentTimeMillis() + 20_000L
                    return emptyList()
                }
                if (!res.isSuccessful) {
                    Log.w(TAG, "searchDouban '$query' HTTP ${res.code}")
                    return emptyList()
                }
                val json = JSONObject(res.body?.string().orEmpty())
                val items = json.optJSONObject("subjects")?.optJSONArray("items") ?: JSONArray()
                val out = ArrayList<MetaSearchResult>()
                for (i in 0 until items.length()) {
                    val it = items.optJSONObject(i) ?: continue
                    val tt = it.optString("target_type")
                    if (tt != "movie" && tt != "tv") continue
                    val target = it.optJSONObject("target") ?: continue
                    val rating = target.optJSONObject("rating")
                    val parsedSub = parseCardSubtitle(target.optString("card_subtitle"))
                    out.add(
                        MetaSearchResult(
                            id = target.optString("id"),
                            title = target.optString("title"),
                            year = target.optString("year").toIntOrNull(),
                            img = upgradeDoubanPosterUrl(target.optString("cover_url")),
                            isTv = tt == "tv",
                            rating = rating?.optDouble("value", 0.0) ?: 0.0,
                            ratingCount = rating?.optInt("count", 0) ?: 0,
                            countries = parsedSub.countries,
                            genres = parsedSub.genres,
                            directors = parsedSub.directors,
                            actors = parsedSub.actors,
                            episodesCount = target.optInt("episodes_count", 0),
                            source = "douban"
                        )
                    )
                }
                return out
            }
        }
        return emptyList()
    }

    private suspend fun enrichDoubanDetail(r: MetaSearchResult): MetaSearchResult {
        if (r.source != "douban" || r.id.isBlank()) return r
        if (System.currentTimeMillis() <= doubanBlockedUntil) return r
        return runCatching {
            waitDoubanSlot()
            val endpoint = if (r.isTv) "tv" else "movie"
            val url = "https://m.douban.com/rexxar/api/v2/$endpoint/${enc(r.id)}"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", QuarkClient.WEB_UA)
                .header("Referer", "https://m.douban.com/movie/subject/${r.id}/")
                .header("Accept", "application/json")
                .get()
                .build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching r
                val d = JSONObject(res.body?.string().orEmpty())
                val intro = d.optString("intro").trim().ifBlank { r.intro }
                val orig = d.optString("original_title").trim().ifBlank { r.originalTitle }
                val largePic = d.optJSONObject("pic")?.optString("large").orEmpty().ifBlank { r.img }
                val genres = d.optJSONArray("genres").toStringList().ifEmpty { r.genres }
                val countries = d.optJSONArray("countries").toStringList().ifEmpty { r.countries }
                val durations = d.optJSONArray("durations").toStringList().ifEmpty { r.durations }
                val eps = d.optInt("episodes_count", 0).let { if (it > 0) it else r.episodesCount }
                val dirs = extractDoubanPeople(d.optJSONArray("directors"), 5).ifEmpty { r.directors }
                val acts = extractDoubanPeople(d.optJSONArray("actors"), 12).ifEmpty { r.actors }
                r.copy(
                    intro = intro,
                    originalTitle = orig,
                    img = largePic,
                    genres = genres,
                    countries = countries,
                    durations = durations,
                    episodesCount = eps,
                    directors = dirs,
                    actors = acts
                )
            }
        }.getOrDefault(r)
    }

    private fun extractDoubanPeople(arr: JSONArray?, max: Int): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val name = arr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                if (name.isNotEmpty() && size < max) add(name)
            }
        }
    }

    private data class CardSubtitleParts(
        val countries: List<String>,
        val genres: List<String>,
        val directors: List<String>,
        val actors: List<String>
    )

    private fun parseCardSubtitle(card: String): CardSubtitleParts {
        if (card.isBlank()) return CardSubtitleParts(emptyList(), emptyList(), emptyList(), emptyList())
        val parts = card.split(" / ")
        fun splitWords(i: Int) = parts.getOrNull(i)?.split(' ')?.filter { it.isNotBlank() }.orEmpty()
        return CardSubtitleParts(
            countries = splitWords(0),
            genres = splitWords(1),
            directors = splitWords(2),
            actors = splitWords(3)
        )
    }

    private fun searchMaoyan(query: String): List<MetaSearchResult> {
        val url = "https://m.maoyan.com/ajax/search?kw=${enc(query)}&cityId=1&stype=-1"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", QuarkClient.WEB_UA)
            .header("Referer", "https://m.maoyan.com/")
            .header("Accept", "application/json")
            .get()
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return emptyList()
            val json = JSONObject(res.body?.string().orEmpty())
            val list = json.optJSONObject("movies")?.optJSONArray("list") ?: JSONArray()
            val out = ArrayList<MetaSearchResult>()
            for (i in 0 until list.length()) {
                val m = list.optJSONObject(i) ?: continue
                val nm = m.optString("nm").trim()
                if (nm.isEmpty()) continue
                val img = m.optString("img").replace("/w.h/", "/464.644/")
                val rt = m.optString("rt").ifBlank { m.optString("pubDesc") }
                val yr = Regex("""(19|20)\d{2}""").find(rt)?.value?.toIntOrNull()
                val dur = m.optInt("dur", 0)
                val pubDesc = m.optString("pubDesc")
                val isTv = pubDesc.contains("开播") || m.optInt("type", 0) == 2 || Regex("""第[一二三四五六七八九十\d]+季""").containsMatchIn(nm)
                fun splitMeta(s: String, limit: Int = 10) =
                    s.split(',', '，', '/').map { it.trim() }.filter { it.isNotEmpty() }.take(limit)

                out.add(
                    MetaSearchResult(
                        id = "my_${m.optString("id")}",
                        title = nm,
                        originalTitle = m.optString("enm"),
                        year = yr,
                        img = img,
                        isTv = isTv,
                        rating = m.optDouble("sc", 0.0),
                        genres = splitMeta(m.optString("cat")),
                        countries = splitMeta(m.optString("fra")),
                        directors = splitMeta(m.optString("dir"), 5),
                        actors = splitMeta(m.optString("star"), 10),
                        durations = if (dur > 0) listOf("${dur}分钟") else emptyList(),
                        source = "maoyan"
                    )
                )
            }
            return out
        }
    }

    private suspend fun searchWmdb(query: String): List<MetaSearchResult> {
        val wait = lastWmdbAt + 3500L - System.currentTimeMillis()
        if (wait > 0L) delay(wait)
        lastWmdbAt = System.currentTimeMillis()

        val url = "https://api.wmdb.tv/api/v1/movie/search?q=${enc(query)}&limit=8"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", QuarkClient.WEB_UA)
            .header("Referer", "https://wmdb.tv/")
            .get()
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return emptyList()
            val txt = res.body?.string().orEmpty().trim()
            val arr = when {
                txt.startsWith("[") -> JSONArray(txt)
                txt.startsWith("{") -> JSONObject(txt).optJSONArray("data") ?: JSONArray()
                else -> JSONArray()
            }
            val out = ArrayList<MetaSearchResult>()
            for (i in 0 until arr.length()) {
                val it = arr.optJSONObject(i) ?: continue
                val data = it.optJSONArray("data")?.optJSONObject(0) ?: continue
                val yr = Regex("""(19|20)\d{2}""").find(it.optString("year"))?.value?.toIntOrNull()
                val dur = it.optInt("duration", 0)
                out.add(
                    MetaSearchResult(
                        id = it.optString("doubanId").ifBlank { it.optString("imdbId") },
                        title = data.optString("name").ifBlank { it.optString("originalName") },
                        originalTitle = it.optString("originalName"),
                        year = yr,
                        img = data.optString("poster"),
                        isTv = it.optString("type") == "TVSeries",
                        rating = it.optDouble("doubanRating", 0.0),
                        ratingCount = it.optInt("doubanVotes", 0),
                        genres = data.optString("genre").split('/').map { s -> s.trim() }.filter { s -> s.isNotEmpty() },
                        countries = data.optString("country").split('/').map { s -> s.trim() }.filter { s -> s.isNotEmpty() },
                        intro = data.optString("description").trim(),
                        directors = flattenWmdbNames(it.optJSONArray("director")),
                        actors = flattenWmdbNames(it.optJSONArray("actor")),
                        durations = if (dur > 0) listOf("${(dur / 60.0).roundToInt()}分钟") else emptyList(),
                        episodesCount = it.optInt("episodes", 0),
                        source = "wmdb"
                    )
                )
            }
            return out
        }
    }

    private fun flattenWmdbNames(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val inner = arr.optJSONObject(i)?.optJSONArray("data") ?: continue
                for (j in 0 until inner.length()) {
                    val name = inner.optJSONObject(j)?.optString("name")?.trim().orEmpty()
                    if (name.isNotEmpty() && size < 14) add(name)
                }
            }
        }
    }

    /* ==================== Strict Confidence Verification ==================== */

    fun titleSimilarity(localTitle: String, altTitle: String, candTitle: String, candOrig: String): Double {
        val localVars = listOf(localTitle, altTitle)
            .map { stripSeasonSuffix(it) }
            .filter { it.isNotBlank() }
        val candVars = listOf(candTitle, candOrig)
            .map { stripSeasonSuffix(it) }
            .filter { it.isNotBlank() }

        var best = 0.0
        for (aRaw in localVars) {
            for (bRaw in candVars) {
                val s = pairSimilarity(aRaw, bRaw)
                if (s > best) best = s
            }
        }
        return best
    }

    private fun pairSimilarity(aRaw: String, bRaw: String): Double {
        val a = MediaParser.normalizeKey(aRaw)
        val b = MediaParser.normalizeKey(bRaw)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0

        if (a.contains(b) || b.contains(a)) {
            val ratio = minOf(a.length, b.length).toDouble() / maxOf(a.length, b.length).toDouble()
            return 0.62 + 0.35 * ratio
        }

        if (MediaParser.hasCjk(a) && MediaParser.hasCjk(b)) {
            val short = if (a.length <= b.length) a else b
            val long = if (a.length <= b.length) b else a
            if (short.length >= 3 && isSubsequence(short, long)) {
                val ratio = short.length.toDouble() / long.length.toDouble()
                if (ratio >= 0.45) return 0.55 + 0.35 * ratio
            }
            return diceBigram(a, b)
        }

        val stopWords = setOf("the", "a", "an", "of", "in", "on", "to", "and", "or", "at", "for")
        val wa = Regex("""[a-z0-9]+""").findAll(aRaw.lowercase()).map { it.value }.filter { it !in stopWords }.toSet()
        val wb = Regex("""[a-z0-9]+""").findAll(bRaw.lowercase()).map { it.value }.filter { it !in stopWords }.toSet()
        if (wa.isEmpty() || wb.isEmpty()) return diceBigram(a, b)
        val inter = wa.intersect(wb).size.toDouble()
        val union = wa.union(wb).size.toDouble()
        return if (union > 0.0) inter / union else 0.0
    }

    private fun isSubsequence(short: String, long: String): Boolean {
        var i = 0
        for (c in long) {
            if (i < short.length && c == short[i]) i++
        }
        return i == short.length
    }

    private fun diceBigram(a: String, b: String): Double {
        if (a.length < 2 || b.length < 2) return if (a == b) 1.0 else 0.0
        val bgA = HashMap<String, Int>()
        for (i in 0 until a.length - 1) {
            val g = a.substring(i, i + 2)
            bgA[g] = (bgA[g] ?: 0) + 1
        }
        var overlap = 0
        for (i in 0 until b.length - 1) {
            val g = b.substring(i, i + 2)
            val cnt = bgA[g] ?: 0
            if (cnt > 0) {
                overlap++
                bgA[g] = cnt - 1
            }
        }
        return (2.0 * overlap) / ((a.length - 1) + (b.length - 1))
    }

    fun stripSeasonSuffix(s: String): String =
        Regex("""[\s·:：\-]*(?:第\s*(?:\d{1,2}|[一二三四五六七八九十]+)\s*季|Season\s*\d{1,2}|S0?\d{1,2})$""", RegexOption.IGNORE_CASE)
            .replace(s.trim(), "")
            .trim()

    fun isMetaConsistentWithLocal(item: MediaItem, meta: MediaMeta): Boolean {
        val local = item.rawTitle.ifBlank { item.title }
        if (MediaParser.hasCjk(local) && !MediaParser.hasCjk(meta.title)) {
            val enSim = if (item.altTitle.isNotBlank()) pairSimilarity(item.altTitle, meta.title) else 0.0
            if (enSim < 0.80) return false
        }
        var sim = titleSimilarity(local, item.altTitle, meta.title, meta.originalTitle)
        if (sim < 0.42) {
            val maskOk = matchesWildcardMask(local, meta.title) &&
                item.year != null && meta.year != null && abs(item.year - meta.year) <= 2
            if (!maskOk) return false
            sim = 0.84
        }
        if (item.year != null && meta.year != null && abs(item.year - meta.year) >= 5 && sim < 0.96) {
            return false
        }
        return true
    }

    private fun effectiveSimilarity(item: MediaItem, c: MetaSearchResult, hasConsensus: Boolean): Double {
        val local = item.rawTitle.ifBlank { item.title }
        var sim = titleSimilarity(local, item.altTitle, c.title, c.originalTitle)

        if (sim < 0.80 && matchesWildcardMask(local, c.title)) {
            if (c.isTv == item.isTv && item.year != null && c.year != null && abs(item.year - c.year) <= 1) {
                sim = maxOf(sim, 0.84)
            }
        }

        if (sim < 0.72 && hasConsensus && MediaParser.hasCjk(local) && MediaParser.hasCjk(c.title)) {
            val na = MediaParser.normalizeKey(local)
            val nb = MediaParser.normalizeKey(stripSeasonSuffix(c.title))
            if (c.isTv == item.isTv && item.year != null && c.year != null && item.year == c.year &&
                na.length in 2..8 && abs(na.length - nb.length) <= 1
            ) {
                sim = maxOf(sim, 0.78)
            }
        }
        return sim
    }

    private fun scoreCandidate(item: MediaItem, c: MetaSearchResult, hasConsensus: Boolean): Int {
        val local = item.rawTitle.ifBlank { item.title }
        if (MediaParser.hasCjk(local) && !MediaParser.hasCjk(c.title)) {
            val enSim = if (item.altTitle.isNotBlank()) pairSimilarity(item.altTitle, c.title) else 0.0
            if (enSim < 0.80) return -500
        }

        val sim = effectiveSimilarity(item, c, hasConsensus)
        if (sim < 0.35) return -500

        var sc = (sim * 85.0).roundToInt()
        if (c.isTv == item.isTv) sc += 20 else sc -= 12

        if (item.year != null && c.year != null) {
            val diff = abs(item.year - c.year)
            sc += when {
                diff == 0 -> 35
                diff == 1 -> 18
                diff <= 3 -> 0
                else -> -minOf(45, diff * 6)
            }
        }
        if (c.img.isNotBlank()) sc += 6
        if (c.rating > 0) sc += 4
        if (c.source == "douban") sc += 8
        return sc
    }

    private fun findCrossEngineConsensusKeys(results: List<MetaSearchResult>): Set<String> {
        val doubanKeys = HashSet<String>()
        val maoyanKeys = HashSet<String>()
        for (r in results) {
            val yr = r.year ?: continue
            val k = "${MediaParser.normalizeKey(stripSeasonSuffix(r.title))}:$yr"
            when (r.source) {
                "douban" -> doubanKeys.add(k)
                "maoyan" -> maoyanKeys.add(k)
            }
        }
        return doubanKeys.intersect(maoyanKeys)
    }

    private data class CandidatePick(val candidate: MetaSearchResult?, val score: Int, val sim: Double)

    private fun resolveActualDurationMs(item: MediaItem): Long {
        val primaryDur = item.files.firstOrNull { it.fid == item.defaultFid && it.durationMs > 0L }?.durationMs
            ?: item.files.firstOrNull { it.durationMs > 0L }?.durationMs
            ?: 0L
        if (primaryDur > 0L) return primaryDur
        return store.getProgress(item.id)?.durationMs?.takeIf { it > 0L } ?: 0L
    }

    private fun pickRankedCandidates(
        item: MediaItem,
        results: List<MetaSearchResult>,
        consensusKeys: Set<String>
    ): List<CandidatePick> {
        return results.map { c ->
            val ck = if (c.year != null) "${MediaParser.normalizeKey(stripSeasonSuffix(c.title))}:${c.year}" else ""
            val hasConsensus = ck.isNotEmpty() && ck in consensusKeys
            val sc = scoreCandidate(item, c, hasConsensus)
            val sim = effectiveSimilarity(item, c, hasConsensus)
            CandidatePick(c, sc, sim)
        }.sortedByDescending { it.score }
    }

    private fun pickBestCandidate(
        item: MediaItem,
        results: List<MetaSearchResult>,
        consensusKeys: Set<String>
    ): CandidatePick {
        return pickRankedCandidates(item, results, consensusKeys).firstOrNull()
            ?: CandidatePick(null, Int.MIN_VALUE, 0.0)
    }

    suspend fun matchAndApply(item: MediaItem): MediaItem? {
        if (!ScrapingGuard.canRunLocalScraping(item.provider)) return null
        val queryTitle = item.rawTitle.ifBlank { item.title }
        val results = search(queryTitle, item.altTitle).toMutableList()
        if (results.isEmpty() && item.altTitle.isNotBlank()) {
            results.addAll(search(item.altTitle))
        }
        Log.i(TAG, "matchAndApply '${item.title}' -> ${results.size} 个候选")
        if (results.isEmpty()) {
            Log.w(TAG, "matchAndApply '${item.title}' 豆瓣/猫眼/WMDB 全未命中，尝试 iTunes 兜底建条目")
            return fallbackMatchViaItunes(item)
        }

        val consensusKeys = findCrossEngineConsensusKeys(results)
        var pick = pickBestCandidate(item, results, consensusKeys)

        if ((pick.candidate == null || pick.score < 58 || pick.sim < 0.42) &&
            (!MediaParser.hasCjk(queryTitle) || item.altTitle.isNotBlank())
        ) {
            val toVerify = results.indices
                .filter { results[it].source == "douban" && results[it].originalTitle.isBlank() }
                .sortedBy { idx ->
                    val r = results[idx]
                    val yDiff = if (item.year != null && r.year != null) abs(item.year - r.year) else 50
                    val kindPen = if (r.isTv == item.isTv) 0 else 20
                    yDiff + kindPen
                }
                .take(2)
            for (idx in toVerify) {
                results[idx] = enrichDoubanDetail(results[idx])
            }
            if (toVerify.isNotEmpty()) {
                pick = pickBestCandidate(item, results, consensusKeys)
            }
        }

        val ranked = pickRankedCandidates(item, results, consensusKeys)
        val qualifying = ranked.filter { it.candidate != null && it.score >= 58 && it.sim >= 0.42 }
        if (qualifying.isEmpty()) {
            val top = ranked.firstOrNull()
            Log.w(TAG, "matchAndApply '${item.title}' 评分不足：score=${top?.score} sim=${top?.sim} 最佳候选=${top?.candidate?.title}(${top?.candidate?.source})，尝试 iTunes 兜底建条目")
            return fallbackMatchViaItunes(item)
        }

        val actualDurationMs = resolveActualDurationMs(item)
        var loggedUnknownDuration = false
        for (candPick in qualifying) {
            val chosen = candPick.candidate ?: continue
            val fallbackImg = chosen.img
            val enriched = if (chosen.source == "douban" && (chosen.intro.isBlank() || chosen.durations.isEmpty())) {
                enrichDoubanDetail(chosen)
            } else chosen

            val candRuntimeMin = ScrapingRuntimeValidator.parseCandidateDurationMinutes(enriched.durations)
            val rtCheck = ScrapingRuntimeValidator.evaluate(
                actualDurationMs = actualDurationMs,
                candidateRuntimeMinutes = candRuntimeMin,
                isManual = false
            )
            if (rtCheck.outcome == RuntimeValidationOutcome.ALLOWED_FILE_DURATION_UNKNOWN && !loggedUnknownDuration) {
                loggedUnknownDuration = true
                Log.i(TAG, "matchAndApply '${item.title}' -> '${enriched.title}'：${rtCheck.summary}")
            }
            if (!rtCheck.allowed) {
                Log.w(TAG, "matchAndApply '${item.title}' 拦截错绑候选 '${enriched.title}'(${enriched.year}, ${enriched.source})：${rtCheck.summary}")
                continue
            }

            Log.i(TAG, "matchAndApply '${item.title}' 命中：${enriched.title}(${enriched.source}) score=${candPick.score} sim=${candPick.sim} ${rtCheck.summary} img=${enriched.img.take(60)}")
            // 保持现行豆瓣/猫眼/WMDB → TMDB 顺序不变，并接入五源海报路由（Bangumi / TMDB / iTunes / TVmaze / 豆瓣）
            val applied = applySearchResult(item, enriched, fallbackImg)
            val tmdbMerged = enrichAppliedWithTmdb(applied, skipRuntimeCheck = false)
            return enrichPosterWithFiveSources(tmdbMerged)
        }

        Log.w(TAG, "matchAndApply '${item.title}' 全部 ${qualifying.size} 个达标候选均未通过片长校验，不自动绑定，留待手动识别")
        return null
    }

    /**
     * 豆瓣 / 猫眼 / WMDB 全未命中时，使用公开免 Key 的 iTunes 接口兜底建条目（带 country 换区重试）。
     */
    suspend fun fallbackMatchViaItunes(item: MediaItem): MediaItem? {
        if (!ScrapingGuard.canRunLocalScraping(item.provider)) return null
        if (item.manualLocked) return null
        val localTitle = item.rawTitle.ifBlank { item.title }
        val kind = PosterSourceRouter.classifyContent(
            category = item.category,
            isTv = item.isTv,
            genres = item.meta?.genres.orEmpty(),
            countries = item.meta?.countries.orEmpty(),
            title = localTitle,
            originalTitle = item.meta?.originalTitle.orEmpty(),
            altTitle = item.altTitle
        )
        val queries = pickTmdbQueries(item)
        val countries = PosterSourceRouter.itunesCountryOrder(
            kind = kind,
            countries = item.meta?.countries.orEmpty(),
            hasCjkQuery = MediaParser.hasCjk(localTitle)
        )
        val cand = runCatching {
            itunesClient.searchWithCountryFallback(
                queries = queries,
                isTv = item.isTv,
                countries = countries,
                yearHint = item.year
            ) { cTitle, cOrig ->
                titleSimilarity(localTitle, item.altTitle, cTitle, cOrig)
            }
        }.getOrNull() ?: return null

        Log.i(TAG, "fallbackMatchViaItunes '${item.title}' 命中 '${cand.title}' (country=${cand.country}, square=${cand.isSquare})")
        val entry = MetaSearchResult(
            id = "itunes_${cand.trackId}",
            title = cand.title,
            originalTitle = cand.title,
            year = cand.year ?: item.year,
            img = if (cand.isSquare && item.isTv) "" else cand.posterUrl,
            isTv = item.isTv,
            genres = cand.genre.takeIf { it.isNotBlank() }?.let { listOf(it) }.orEmpty(),
            intro = cand.intro,
            source = "itunes"
        )
        val applied = applySearchResult(item, entry, fallbackImg = "")
        val tmdbMerged = enrichAppliedWithTmdb(applied, skipRuntimeCheck = false)
        return enrichPosterWithFiveSources(
            item = tmdbMerged,
            preFetchedItunes = cand
        )
    }

    /**
     * 五源海报路由（豆瓣 / TMDB / iTunes / Bangumi / TVmaze）：
     * - manualLocked 永不覆盖；
     * - 已有五源终态缓存（tmdb_v3_ 或 poster_v5_）直接复用现有缓存；
     * - 严格按四类内容优先级执行：
     *   番剧：Bangumi → TMDB → 豆瓣 → iTunes
     *   欧美电影：TMDB中文 → iTunes → TMDB英文 → 豆瓣
     *   欧美剧集：TMDB中文 → iTunes(仅竖版) → TVmaze → TMDB英文 → 豆瓣 → [全无图时 iTunes 1:1 兜底]
     *   华语/日韩：现行豆瓣/TMDB相对顺序不变，缺图 iTunes 补。
     */
    suspend fun enrichPosterWithFiveSources(
        item: MediaItem,
        preFetchedItunes: ItunesArtworkCandidate? = null
    ): MediaItem {
        if (!ScrapingGuard.canRunLocalScraping(item.provider)) return item
        if (item.manualLocked) return item
        val meta = item.meta ?: return item
        if (isPosterFresh(meta.coverLocal)) return item

        val kind = PosterSourceRouter.classifyContent(
            category = item.category,
            isTv = item.isTv,
            genres = meta.genres,
            countries = meta.countries,
            title = meta.title.ifBlank { item.title },
            originalTitle = meta.originalTitle,
            altTitle = item.altTitle
        )
        val hasTmdbKey = hasTmdbApiKey()
        val order = PosterSourceRouter.priorityOrder(kind, hasTmdbKey = hasTmdbKey, isTv = item.isTv)
        val localTitle = item.rawTitle.ifBlank { item.title }
        val queries = pickTmdbQueries(item)
        var cachedTmdbBundle: TmdbBundle? = null
        var tmdbBundleLoaded = false
        var cachedItunes: ItunesArtworkCandidate? = preFetchedItunes
        var itunesLoaded = preFetchedItunes != null

        suspend fun loadTmdbBundleOnce(): TmdbBundle? {
            if (!hasTmdbKey) return null
            if (!tmdbBundleLoaded) {
                tmdbBundleLoaded = true
                val tid = meta.tmdbId.takeIf { it > 0 } ?: 0
                if (tid > 0) {
                    cachedTmdbBundle = fetchTmdbBundle(tid, item.isTv)
                }
            }
            return cachedTmdbBundle
        }

        suspend fun loadItunesOnce(): ItunesArtworkCandidate? {
            if (!itunesLoaded) {
                itunesLoaded = true
                val countries = PosterSourceRouter.itunesCountryOrder(
                    kind = kind,
                    countries = meta.countries,
                    hasCjkQuery = MediaParser.hasCjk(localTitle)
                )
                cachedItunes = runCatching {
                    itunesClient.searchWithCountryFallback(
                        queries = queries,
                        isTv = item.isTv,
                        countries = countries,
                        yearHint = item.year ?: meta.year
                    ) { cTitle, cOrig ->
                        titleSimilarity(localTitle, item.altTitle, cTitle, cOrig)
                    }
                }.getOrNull()
            }
            return cachedItunes
        }

        val doubanHasUsableCover = meta.source != "itunes" &&
            (
                (meta.coverLocal.isNotBlank() && File(meta.coverLocal).let { it.exists() && it.length() > 2000L }) ||
                    meta.coverUrl.isNotBlank()
                )

        var chosenLocal = ""
        var chosenUrl = ""
        var chosenSlot: PosterSlot? = null

        for (slot in order) {
            when (slot) {
                PosterSlot.BANGUMI -> {
                    val bgm = runCatching {
                        bangumiClient.searchBestPoster(queries, item.year ?: meta.year) { cTitle, cOrig ->
                            titleSimilarity(localTitle, item.altTitle, cTitle, cOrig)
                        }
                    }.getOrNull()
                    if (bgm != null && bgm.posterUrl.isNotBlank()) {
                        val dl = downloadCover("${FIVE_SOURCE_POSTER_PREFIX}bgm_${bgm.id}", bgm.posterUrl)
                        if (dl.isNotBlank()) {
                            chosenLocal = dl
                            chosenUrl = bgm.posterUrl
                            chosenSlot = slot
                            break
                        }
                    }
                }
                PosterSlot.TMDB_ZH -> {
                    val bundle = loadTmdbBundleOnce()
                    val zhPath = selectBestZhPosterPath(bundle?.posters)
                    if (zhPath.isNotBlank()) {
                        val url = "$tmdbImgBase/w500$zhPath"
                        val dl = downloadCover("${POSTER_FILE_PREFIX}${meta.tmdbId}", url)
                        if (dl.isNotBlank()) {
                            chosenLocal = dl
                            chosenUrl = url
                            chosenSlot = slot
                            break
                        }
                    }
                }
                PosterSlot.TMDB_EN -> {
                    val bundle = loadTmdbBundleOnce()
                    val enPath = selectBestEnOrTextlessPosterPath(bundle?.posters)
                    if (enPath.isNotBlank()) {
                        val url = "$tmdbImgBase/w500$enPath"
                        val dl = downloadCover("${POSTER_FILE_PREFIX}${meta.tmdbId}", url)
                        if (dl.isNotBlank()) {
                            chosenLocal = dl
                            chosenUrl = url
                            chosenSlot = slot
                            break
                        }
                    }
                }
                PosterSlot.ITUNES_ANY, PosterSlot.ITUNES_PORTRAIT -> {
                    val itunes = loadItunesOnce()
                    if (itunes != null && itunes.posterUrl.isNotBlank()) {
                        if (slot == PosterSlot.ITUNES_PORTRAIT && itunes.isSquare) {
                            // 欧美剧集 iTunes 1:1 方图不占竖版槽位，跳过继续尝试 TVmaze / TMDB英文 / 豆瓣
                            continue
                        }
                        val dl = downloadCover("${FIVE_SOURCE_POSTER_PREFIX}itunes_${itunes.trackId}", itunes.posterUrl)
                        if (dl.isNotBlank()) {
                            chosenLocal = dl
                            chosenUrl = itunes.posterUrl
                            chosenSlot = slot
                            break
                        }
                    }
                }
                PosterSlot.TVMAZE -> {
                    val tvQueries = buildList {
                        if (meta.originalTitle.isNotBlank()) add(meta.originalTitle)
                        if (item.altTitle.isNotBlank()) add(item.altTitle)
                        addAll(queries)
                    }.distinct()
                    val tvm = runCatching {
                        tvmazeClient.searchBestPoster(tvQueries, item.year ?: meta.year) { cTitle, cOrig ->
                            titleSimilarity(localTitle, item.altTitle, cTitle, cOrig)
                        }
                    }.getOrNull()
                    if (tvm != null && tvm.posterUrl.isNotBlank()) {
                        val dl = downloadCover("${FIVE_SOURCE_POSTER_PREFIX}tvmaze_${tvm.id}", tvm.posterUrl)
                        if (dl.isNotBlank()) {
                            chosenLocal = dl
                            chosenUrl = tvm.posterUrl
                            chosenSlot = slot
                            break
                        }
                    }
                }
                PosterSlot.DOUBAN -> {
                    if (doubanHasUsableCover) {
                        val local = meta.coverLocal.takeIf { it.isNotBlank() && File(it).let { f -> f.exists() && f.length() > 2000L } }
                            ?: downloadCover(meta.doubanId.ifBlank { item.id }, meta.coverUrl)
                        if (local.isNotBlank()) {
                            chosenLocal = local
                            chosenUrl = meta.coverUrl
                            chosenSlot = slot
                            break
                        }
                    }
                }
                PosterSlot.ITUNES_SQUARE_FALLBACK -> {
                    // 仅当全部常规源完全无图时，才用 iTunes 剧集 1:1 方图兜底
                    val itunes = loadItunesOnce()
                    if (itunes != null && itunes.posterUrl.isNotBlank()) {
                        val dl = downloadCover("${FIVE_SOURCE_POSTER_PREFIX}itunes_sq_${itunes.trackId}", itunes.posterUrl)
                        if (dl.isNotBlank()) {
                            chosenLocal = dl
                            chosenUrl = itunes.posterUrl
                            chosenSlot = slot
                            break
                        }
                    }
                }
            }
        }

        if (chosenLocal.isBlank() || chosenLocal == meta.coverLocal) return item
        Log.i(TAG, "五源海报命中 '${item.title}' kind=$kind slot=$chosenSlot cover=${chosenLocal.takeLast(36)}")
        val updatedMeta = meta.copy(
            coverLocal = chosenLocal,
            coverUrl = chosenUrl.ifBlank { meta.coverUrl }
        )
        return item.copy(
            meta = updatedMeta,
            coverLocal = chosenLocal,
            coverRemote = chosenUrl.ifBlank { item.coverRemote },
            updatedAt = System.currentTimeMillis()
        )
    }

    /**
     * H21：对已套用搜索结果的条目做 TMDB 合并（保留豆瓣/猫眼的简介、演职员等），
     * 并在设置了 OMDb Key 时用 TMDB 的 IMDb ID 查一次 OMDb 评分存入 meta。
     * 自动刮削（matchAndApply）与手动「编辑 / 识别」共用此入口；手动识别传 skipRuntimeCheck=true 不受片长校验拦截。
     */
    suspend fun enrichAppliedWithTmdb(item: MediaItem, skipRuntimeCheck: Boolean = item.manualLocked): MediaItem {
        if (!ScrapingGuard.canRunLocalScraping(item.provider)) return item
        val baseMeta = item.meta ?: return item
        val tmdbMeta = enrichWithTmdb(item, baseMeta, skipRuntimeCheck = skipRuntimeCheck)
        val mergedMeta = if (tmdbMeta != null) {
            // TMDB 补充成功：覆盖评分/海报/横版图，但保留豆瓣的 doubanId/简介/演职员等
            tmdbMeta.copy(
                doubanId = baseMeta.doubanId.ifBlank { tmdbMeta.doubanId },
                intro = baseMeta.intro.ifBlank { tmdbMeta.intro },
                introLang = if (baseMeta.intro.isNotBlank()) baseMeta.introLang else tmdbMeta.introLang,
                directors = baseMeta.directors.ifEmpty { tmdbMeta.directors },
                actors = baseMeta.actors.ifEmpty { tmdbMeta.actors },
                genres = baseMeta.genres.ifEmpty { tmdbMeta.genres },
                countries = baseMeta.countries.ifEmpty { tmdbMeta.countries }
            )
        } else {
            baseMeta
        }
        var out = item.copy(
            meta = mergedMeta,
            coverLocal = mergedMeta.coverLocal.ifBlank { item.coverLocal },
            coverRemote = mergedMeta.coverUrl.ifBlank { item.coverRemote }
        )
        // H21：无论 TMDB 本次是否发生字段变更，只要填了 Key 且缺 OMDb 评分就尝试查一次
        val apiKey = runCatching { omdbApiKeyProvider() }.getOrNull().orEmpty()
        if (apiKey.isNotBlank()) {
            val rated = runCatching { enrichWithOmdbRatings(out, mergedMeta, apiKey) }.getOrNull()
            if (rated != null) out = out.copy(meta = rated)
        }
        return out
    }

    /**
     * H21：用 TMDB 条目的 IMDb ID 查询 OMDb，补齐 IMDb / 烂番茄 / Metacritic 评分并写入 meta。
     *
     * - 仅在本地无任何 OMDb 评分且尚未查过（omdbChecked=false）且 apiKey 非空时执行；
     * - 本地缺 imdbId 时先查 TMDB external_ids（存下 imdbId）；TMDB 也没有则标记 omdbChecked；
     * - OMDb 明确返回找不到/无评分 → omdbChecked=true（不再重复消耗额度）；
     * - 网络/HTTP/Key 无效/额度用尽 → 不置 omdbChecked，下次进详情页可重试（已拿到的 imdbId 保留）。
     * 返回 null 表示无需改动。
     */
    suspend fun enrichWithOmdbRatings(item: MediaItem, meta: MediaMeta, apiKey: String): MediaMeta? {
        if (apiKey.isBlank()) return null
        if (meta.imdbRating.isNotBlank() || meta.rottenTomatoes.isNotBlank() || meta.metacritic.isNotBlank()) return null
        if (meta.omdbChecked) return null

        var imdbId = meta.imdbId.trim()
        var newMeta = meta
        if (imdbId.isBlank()) {
            if (meta.tmdbId <= 0) return null
            val imdbRes = fetchTmdbImdbId(meta.tmdbId, item.isTv)
            if (imdbRes.isFailure) {
                // 网络/HTTP 失败（如真机首次请求 TMDB 超时）：不置 omdbChecked，下次进详情页可重试
                return null
            }
            imdbId = imdbRes.getOrNull().orEmpty()
            if (imdbId.isBlank()) {
                // TMDB 明确 200 OK 且无 IMDb ID：标记已检查，避免每次进详情页重复查 TMDB
                return meta.copy(omdbChecked = true)
            }
            newMeta = meta.copy(imdbId = imdbId)
        }

        val omdbRes = OmdbService.fetchRatings(imdbId, apiKey)
        if (omdbRes.isFailure) {
            // 网络/HTTP/Key 无效/额度用尽：不置 omdbChecked，下次进入详情页可重试；已拿到的 imdbId 保留
            return newMeta.takeIf { it != meta }
        }
        val ratings = omdbRes.getOrNull()
        if (ratings == null) {
            // OMDb 明确返回无结果/查不到：标记已查，避免重复消耗额度
            return newMeta.copy(omdbChecked = true)
        }
        return newMeta.copy(
            imdbRating = ratings.imdbRating,
            rottenTomatoes = ratings.rottenTomatoes,
            metacritic = ratings.metacritic,
            omdbChecked = true
        )
    }

    /** H21：从 TMDB external_ids 取 IMDb ID（电影/剧集通用）。
     *  区分「请求成功但无 IMDb ID（Result.success("")）」与「网络/HTTP 失败（Result.failure）」，
     *  避免网络抖动误把条目永久标成 omdbChecked=true。 */
    private suspend fun fetchTmdbImdbId(tmdbId: Int, isTv: Boolean): Result<String> = withContext(Dispatchers.IO) {
        if (tmdbId <= 0) return@withContext Result.success("")
        val apiKey = resolveTmdbApiKey() ?: return@withContext Result.success("")
        val kindPath = if (isTv) "tv" else "movie"
        runCatching {
            val url = "$tmdbApiBase/$kindPath/$tmdbId/external_ids?api_key=${enc(apiKey)}"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .get()
                .build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) throw java.io.IOException("TMDB external_ids HTTP ${res.code}")
                val raw = JSONObject(res.body?.string().orEmpty()).optString("imdb_id").trim()
                if (raw.startsWith("tt")) raw else ""
            }
        }
    }

    suspend fun applySearchResult(
        item: MediaItem,
        result: MetaSearchResult,
        fallbackImg: String = ""
    ): MediaItem {
        if (!ScrapingGuard.canRunLocalScraping(item.provider)) return item
        val enriched = if (result.source == "douban" && result.intro.isBlank()) {
            enrichDoubanDetail(result)
        } else result

        var localCover = ""
        if (enriched.img.isNotBlank()) {
            localCover = downloadCover(enriched.id, enriched.img)
        }
        if (localCover.isBlank() && fallbackImg.isNotBlank() && fallbackImg != enriched.img) {
            localCover = downloadCover(enriched.id, fallbackImg)
        }

        val meta = MediaMeta(
            doubanId = enriched.id,
            isTv = enriched.isTv,
            title = enriched.title,
            originalTitle = enriched.originalTitle,
            year = enriched.year ?: item.year,
            rating = enriched.rating,
            ratingCount = enriched.ratingCount,
            genres = enriched.genres,
            countries = enriched.countries,
            intro = enriched.intro,
            coverUrl = enriched.img,
            coverLocal = localCover,
            directors = enriched.directors,
            actors = enriched.actors,
            durations = enriched.durations,
            episodesCount = enriched.episodesCount,
            detailLoaded = enriched.intro.isNotBlank(),
            source = enriched.source
        )

        val distinctSeasons = item.files.mapNotNull { it.season }.distinct().size
        val displayTitle = if (item.isTv && distinctSeasons >= 2) {
            stripSeasonSuffix(enriched.title).ifBlank { enriched.title }
        } else {
            enriched.title.ifBlank { item.title }
        }

        val refinedCat = when {
            meta.genres.any { it.contains("动画") || it.contains("动漫") } -> "anime"
            meta.genres.any { it.contains("纪录") } -> "documentary"
            meta.genres.any { it.contains("真人秀") || it.contains("脱口秀") || it.contains("综艺") } -> "variety"
            item.category.isNotBlank() -> item.category
            item.isTv -> "tv"
            else -> "movie"
        }

        return item.copy(
            title = displayTitle,
            category = refinedCat,
            year = enriched.year ?: item.year,
            coverLocal = localCover.ifBlank { item.coverLocal },
            coverRemote = enriched.img.ifBlank { item.coverRemote },
            meta = meta,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun downloadCover(id: String, url: String): String = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext ""
        val key = if (id.isBlank()) AppStore.sha1Short(url, 16) else Regex("""[^a-zA-Z0-9_-]""").replace(id, "")
        val dest = File(store.coverDir, "$key.jpg")
        if (dest.exists() && dest.length() > 2000L) return@withContext dest.absolutePath

        runCatching {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", QuarkClient.WEB_UA)
                .get()
            when {
                url.contains("douban") -> reqBuilder.header("Referer", "https://movie.douban.com/")
                url.contains("pipi.cn") || url.contains("meituan") -> reqBuilder.header("Referer", "https://m.maoyan.com/")
            }
            http.newCall(reqBuilder.build()).execute().use { res ->
                if (!res.isSuccessful) return@runCatching ""
                val bytes = res.body?.bytes() ?: return@runCatching ""
                if (bytes.size < 1500) return@runCatching ""
                store.coverDir.mkdirs()
                dest.writeBytes(bytes)
                dest.absolutePath
            }
        }.getOrDefault("")
    }

    /**
     * 抓取横版背景图（backdrop / fanart）。
     *
     * 数据源优先豆瓣剧照：用 doubanId 调 `photos?type=S` 取横版剧照（带签名的
     * `qnmob3-sign.doubanio.com` 大图可达），下载到本地 backdrop 目录。
     * 拿不到时返回空字符串，调用方回退到竖版海报裁剪。
     */
    suspend fun fetchBackdrop(item: MediaItem): String = withContext(Dispatchers.IO) {
        val doubanId = item.meta?.doubanId.orEmpty()
        if (doubanId.isBlank() || doubanId.startsWith("my_")) return@withContext ""
        // 已下载过则直接返回
        val existing = item.meta?.backdropLocal.orEmpty()
        if (existing.isNotBlank() && File(existing).exists() && File(existing).length() > 2000L) {
            return@withContext existing
        }
        runCatching {
            val endpoint = if (item.meta?.isTv == true) "tv" else "movie"
            val url = "https://m.douban.com/rexxar/api/v2/$endpoint/${enc(doubanId)}/photos?type=S&count=8"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", QuarkClient.WEB_UA)
                .header("Referer", "https://m.douban.com/$endpoint/subject/$doubanId/")
                .header("Accept", "application/json")
                .get()
                .build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching ""
                val json = JSONObject(res.body?.string().orEmpty())
                val photos = json.optJSONArray("photos") ?: JSONArray()
                // 优先选横版（width > height）的剧照，作为 Hero 背景
                var bestUrl = ""
                var bestRatio = 0.0
                for (i in 0 until photos.length()) {
                    val ph = photos.optJSONObject(i) ?: continue
                    val large = ph.optJSONObject("image")?.optJSONObject("large")
                    val u = large?.optString("url").orEmpty()
                    if (u.isBlank()) continue
                    val w = large?.optInt("width", 0)?.toDouble() ?: 0.0
                    val h = large?.optInt("height", 1)?.toDouble() ?: 1.0
                    val ratio = w / h
                    // 横版图优先；记录最宽的作为兜底
                    if (bestUrl.isBlank() || (ratio >= 1.2 && ratio > bestRatio) || (bestRatio < 1.2 && ratio > bestRatio)) {
                        bestUrl = u
                        bestRatio = ratio
                    }
                }
                if (bestUrl.isBlank()) return@runCatching ""
                downloadBackdrop(doubanId, bestUrl)
            }
        }.getOrDefault("")
    }

    /* ==================== TMDB Enrichment (rating + backdrop) ==================== */

    private data class TmdbHit(
        val tmdbId: Int,
        val title: String,
        val rating: Double,
        val ratingCount: Int,
        val posterPath: String,
        val backdropPath: String,
        val year: Int?
    )

    /**
     * 用 TMDB 搜索并补充评分 + 横版背景图。
     *
     * 使用用户在设置页配置的本机 TMDB API Key 调 `api.tmdb.org`；
     * 未填写 Key 时静默跳过并保持豆瓣/猫眼/WMDB 结果，不报错、不弹错。
     *
     * @param query 用于 TMDB 搜索的片名（优先用原始标题/英文别名，避免中文被 TMDB 检索不佳）
     * @param altTitle 英文别名（命中率更高）
     * @return 成功则返回更新后的 MediaMeta 副本，否则返回 null
     */
    /** 单次 TMDB 合并查询结果（append_to_response=external_ids,images） */
    private data class TmdbBundle(
        val overviewZhCn: String,
        val imdbId: String,
        val runtimeMin: Int,
        val posters: JSONArray?,
        val backdrops: JSONArray?,
        val logos: JSONArray?
    )

    data class PosterCandidate(
        val url: String,
        val langLabel: String,
        val voteAvg: Double,
        val voteCount: Int,
        val width: Int,
        val height: Int
    )

    /** 海报是否已经是 v3 TMDB 审美规则或 v5 五源规则选出的最新缓存 */
    fun isPosterFresh(coverLocal: String?): Boolean {
        if (coverLocal.isNullOrBlank()) return false
        val f = File(coverLocal)
        return f.exists() && f.length() > 2000L &&
            (f.name.startsWith(POSTER_FILE_PREFIX) || f.name.startsWith(FIVE_SOURCE_POSTER_PREFIX))
    }

    /** 横版背景图是否已是 v72 TMDB 高清规则（original/w1280）缓存 */
    fun isBackdropFresh(backdropLocal: String?): Boolean {
        if (backdropLocal.isNullOrBlank()) return false
        val f = File(backdropLocal)
        return f.exists() && f.length() > 2000L && f.name.startsWith(BACKDROP_FILE_PREFIX)
    }

    /** 一次请求拿齐 zh-CN 详情/overview/片长、IMDb ID、posters/backdrops/logos，大幅减少往返延迟 */
    private suspend fun fetchTmdbBundle(tmdbId: Int, isTv: Boolean): TmdbBundle? = withContext(Dispatchers.IO) {
        if (tmdbId <= 0) return@withContext null
        val apiKey = resolveTmdbApiKey() ?: return@withContext null
        val kindPath = if (isTv) "tv" else "movie"
        runCatching {
            val url = "$tmdbApiBase/$kindPath/$tmdbId?api_key=${enc(apiKey)}&language=zh-CN&append_to_response=external_ids,images&include_image_language=zh,en,null"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .get()
                .build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val json = JSONObject(res.body?.string().orEmpty())
                val overview = json.optString("overview").trim()
                val imdb = json.optJSONObject("external_ids")?.optString("imdb_id").orEmpty().trim()
                    .takeIf { it.startsWith("tt") }.orEmpty()
                val runtimeMin = if (isTv) {
                    val arr = json.optJSONArray("episode_run_time")
                    var epRun = 0
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val v = arr.optInt(i, 0)
                            if (v > 0) {
                                epRun = v
                                break
                            }
                        }
                    }
                    if (epRun > 0) epRun else json.optJSONObject("last_episode_to_air")?.optInt("runtime", 0) ?: 0
                } else {
                    json.optInt("runtime", 0)
                }
                val images = json.optJSONObject("images")
                TmdbBundle(
                    overviewZhCn = overview,
                    imdbId = imdb,
                    runtimeMin = runtimeMin,
                    posters = images?.optJSONArray("posters"),
                    backdrops = images?.optJSONArray("backdrops"),
                    logos = images?.optJSONArray("logos")
                )
            }
        }.getOrNull()
    }

    /** 拉取 TMDB 候选海报列表（供详情页「更换海报」使用，最多 12 张，按审美排序） */
    suspend fun fetchTmdbPosterCandidates(tmdbId: Int, isTv: Boolean): List<PosterCandidate> = withContext(Dispatchers.IO) {
        if (tmdbId <= 0) return@withContext emptyList()
        val bundle = fetchTmdbBundle(tmdbId, isTv) ?: return@withContext emptyList()
        val arr = bundle.posters ?: return@withContext emptyList()
        val out = ArrayList<PosterCandidate>()
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            val fp = p.optString("file_path").orEmpty()
            if (fp.isBlank()) continue
            val ratio = p.optDouble("aspect_ratio", 0.667)
            val w = p.optInt("width", 0)
            val h = p.optInt("height", 0)
            if (ratio !in 0.55..0.78 || w < 400) continue
            val lang = p.optString("iso_639_1").trim().lowercase()
            val country = p.optString("iso_3166_1").trim().uppercase()
            val langLabel = when {
                lang == "zh" && country == "CN" -> "简中"
                lang == "zh" -> "中文"
                lang == "en" -> "英文"
                lang.isBlank() || lang == "null" || lang == "xx" -> "无字"
                else -> lang.uppercase()
            }
            out.add(
                PosterCandidate(
                    url = "$tmdbImgBase/w500$fp",
                    langLabel = langLabel,
                    voteAvg = p.optDouble("vote_average", 0.0),
                    voteCount = p.optInt("vote_count", 0),
                    width = w,
                    height = h
                )
            )
        }
        out.sortedWith(
            compareBy<PosterCandidate> {
                when (it.langLabel) {
                    "简中" -> 0
                    "中文" -> 1
                    "英文", "无字" -> 2
                    else -> 3
                }
            }.thenByDescending { it.voteAvg }.thenByDescending { it.voteCount }
        ).take(12)
    }

    /** 手动应用指定候选海报并锁定，避免后续自动同步覆盖 */
    suspend fun applyCustomPoster(item: MediaItem, posterUrl: String): MediaItem? = withContext(Dispatchers.IO) {
        if (posterUrl.isBlank()) return@withContext null
        val tmdbId = item.meta?.tmdbId ?: 0
        val key = if (tmdbId > 0) "${POSTER_FILE_PREFIX}${tmdbId}_custom_${AppStore.sha1Short(posterUrl, 8)}"
        else "${POSTER_FILE_PREFIX}${AppStore.sha1Short(posterUrl, 12)}"
        val local = downloadCover(key, posterUrl)
        if (local.isBlank()) return@withContext null
        val meta = (item.meta ?: MediaMeta()).copy(
            coverUrl = posterUrl,
            coverLocal = local
        )
        item.copy(
            coverLocal = local,
            coverRemote = posterUrl,
            meta = meta,
            manualLocked = true,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun enrichWithTmdb(
        item: MediaItem,
        meta: MediaMeta,
        skipRuntimeCheck: Boolean = item.manualLocked
    ): MediaMeta? = coroutineScope {
        // 未填写 TMDB API Key 时静默跳过，保留豆瓣/猫眼/WMDB 刮削结果，不发起任何 TMDB 请求
        if (resolveTmdbApiKey() == null) return@coroutineScope null
        val existingBackdrop = meta.backdropLocal
        val existingRating = meta.rating
        val hasBackdrop = isBackdropFresh(existingBackdrop) ||
            (item.manualLocked && existingBackdrop.isNotBlank() && File(existingBackdrop).exists() && File(existingBackdrop).length() > 2000L)
        val hasTmdbRating = meta.source == "tmdb"
        val hasV2Poster = item.manualLocked && meta.coverLocal.isNotBlank() && File(meta.coverLocal).exists() ||
            isPosterFresh(meta.coverLocal)
        val hasLogo = isLogoFresh(meta.clearLogoLocal)
        val hasTmdbId = meta.tmdbId > 0
        val hasImdbId = meta.imdbId.isNotBlank()
        // H20：简介为空且尚未确认「各语言均无简介」时，也要进入补齐流程（用 TMDB overview 回退）
        val hasIntro = meta.intro.isNotBlank() || meta.introLang == "none"
        if (hasBackdrop && hasTmdbRating && hasV2Poster && hasLogo && hasTmdbId && hasIntro && hasImdbId) return@coroutineScope null

        val queries = pickTmdbQueries(item)
        if (queries.isEmpty() && !hasTmdbId) return@coroutineScope null

        val actualDurationMs = resolveActualDurationMs(item)
        var loggedUnknownDuration = false
        var hit: TmdbHit? = null
        var bundle: TmdbBundle? = null
        var usedQuery = ""

        if (hasTmdbId && hasTmdbRating) {
            // 已有 tmdbId 且已有评分：直接用 bundle 补图/升级高清 backdrop/补 IMDb ID
            hit = TmdbHit(meta.tmdbId, meta.title, meta.rating, meta.ratingCount, "", "", meta.year)
            bundle = fetchTmdbBundle(meta.tmdbId, item.isTv)
            usedQuery = "id:${meta.tmdbId}"
        } else {
            // 遍历候选查询及每个查询的同年多条候选，带片长校验防错绑
            val triedIds = HashSet<Int>()
            outer@ for (q in queries) {
                val candidates = searchTmdbCandidates(q, item.year, item.isTv)
                for (h in candidates) {
                    if (!triedIds.add(h.tmdbId)) continue
                    if (item.year != null && h.year != null && kotlin.math.abs(item.year - h.year) > 2) {
                        continue // 年份不符，试下一个候选
                    }
                    val candBundle = fetchTmdbBundle(h.tmdbId, item.isTv)
                    val rtCheck = ScrapingRuntimeValidator.evaluate(
                        actualDurationMs = actualDurationMs,
                        candidateRuntimeMinutes = candBundle?.runtimeMin,
                        isManual = skipRuntimeCheck
                    )
                    if (rtCheck.outcome == RuntimeValidationOutcome.ALLOWED_FILE_DURATION_UNKNOWN && !loggedUnknownDuration) {
                        loggedUnknownDuration = true
                        Log.i(TAG, "TMDB '${item.title}' -> '${h.title}'(id=${h.tmdbId})：${rtCheck.summary}")
                    }
                    if (!rtCheck.allowed) {
                        Log.w(TAG, "TMDB 自动绑定拦截错绑候选 '${item.title}' -> '${h.title}'(id=${h.tmdbId}, year=${h.year})：${rtCheck.summary}")
                        continue
                    }
                    hit = h
                    bundle = candBundle
                    usedQuery = q
                    break@outer
                }
            }
        }
        val finalHit = hit
        if (finalHit == null) {
            Log.w(TAG, "TMDB 未找到 '${item.title}' 通过校验的匹配（候选=${queries.joinToString(",")}）")
            return@coroutineScope null
        }

        val contentKind = PosterSourceRouter.classifyContent(
            category = item.category,
            isTv = item.isTv,
            genres = meta.genres,
            countries = meta.countries,
            title = meta.title.ifBlank { item.title },
            originalTitle = meta.originalTitle,
            altTitle = item.altTitle
        )
        val chosenPosterPath = if (!hasV2Poster) {
            when (contentKind) {
                // 番剧由 Bangumi 优先，先留给五源路由器决定（不提前锁定 TMDB 海报）
                PosterContentKind.ANIME -> ""
                // 欧美电影 / 欧美剧集仅 TMDB 中文排最前；无中文时留给五源路由器先试 iTunes / TVmaze 再回退 TMDB 英文
                PosterContentKind.WESTERN_MOVIE, PosterContentKind.WESTERN_TV ->
                    selectBestZhPosterPath(bundle?.posters)
                // 华语 / 日韩保持现行 TMDB（中文 > 英文）覆盖豆瓣顺序不变
                PosterContentKind.CJK_OR_OTHER ->
                    selectBestPosterPath(bundle?.posters, finalHit.posterPath)
            }
        } else ""

        // 并行下载：横版背景图（TMDB original 优先，失败回退 w1280）+ TMDB 审美择优海报 + 透明 ClearLogo
        val backdropJob = async(Dispatchers.IO) {
            if (!hasBackdrop) {
                val bp = selectBestBackdropPath(bundle?.backdrops, finalHit.backdropPath)
                if (bp.isNotBlank()) {
                    val origUrl = "$tmdbImgBase/original$bp"
                    val dlOrig = downloadBackdrop("${BACKDROP_FILE_PREFIX}${finalHit.tmdbId}", origUrl, maxBytes = 16 * 1024 * 1024)
                    if (dlOrig.isNotBlank()) {
                        dlOrig to origUrl
                    } else {
                        val w1280Url = "$tmdbImgBase/w1280$bp"
                        val dl1280 = downloadBackdrop("${BACKDROP_FILE_PREFIX}${finalHit.tmdbId}", w1280Url)
                        if (dl1280.isNotBlank()) dl1280 to w1280Url else null
                    }
                } else null
            } else null
        }

        val posterJob = async(Dispatchers.IO) {
            if (!hasV2Poster && chosenPosterPath.isNotBlank()) {
                val posterUrl = "$tmdbImgBase/w500$chosenPosterPath"
                val dl = downloadCover("${POSTER_FILE_PREFIX}${finalHit.tmdbId}", posterUrl)
                if (dl.isNotBlank()) dl to posterUrl else null
            } else null
        }

        val logoJob = async(Dispatchers.IO) {
            if (!hasLogo) {
                fetchClearLogo(finalHit.tmdbId, item.isTv, prefetchedLogos = bundle?.logos)
            } else meta.clearLogoLocal
        }

        val backdropRes = backdropJob.await()
        val posterRes = posterJob.await()
        val fetchedLogo = logoJob.await()

        val newBackdropLocal = backdropRes?.first ?: existingBackdrop
        val newBackdropUrl = backdropRes?.second ?: meta.backdropUrl
        val newCoverLocal = posterRes?.first ?: meta.coverLocal
        val newCoverUrl = posterRes?.second ?: meta.coverUrl
        val newLogoLocal = fetchedLogo.ifBlank { meta.clearLogoLocal }
        val newImdbId = meta.imdbId.ifBlank { bundle?.imdbId.orEmpty() }

        // H20：简介为空时优先复用 bundle.overviewZhCn；仍为空才按回退语言请求
        var newIntro = meta.intro
        var newIntroLang = meta.introLang
        if (newIntro.isBlank() && newIntroLang != "none") {
            val zhCn = bundle?.overviewZhCn.orEmpty()
            if (zhCn.isNotBlank()) {
                newIntro = zhCn
                newIntroLang = "tmdb:zh-CN"
            } else {
                val overview = fetchTmdbOverview(finalHit.tmdbId, item.isTv, skipZhCn = (bundle != null))
                if (overview != null) {
                    newIntro = overview.first
                    newIntroLang = "tmdb:${overview.second}"
                } else {
                    newIntroLang = "none"
                }
            }
        }

        // 用 TMDB 评分（10 分制）覆盖，并标记来源
        val newRating = if (finalHit.rating > 0.0) finalHit.rating else existingRating
        val newRatingCount = if (finalHit.ratingCount > 0) finalHit.ratingCount else meta.ratingCount

        val result = meta.copy(
            intro = newIntro,
            introLang = newIntroLang,
            rating = newRating,
            ratingCount = newRatingCount,
            backdropUrl = newBackdropUrl,
            backdropLocal = newBackdropLocal,
            coverUrl = newCoverUrl.ifBlank { meta.coverUrl },
            coverLocal = newCoverLocal.ifBlank { meta.coverLocal },
            clearLogoLocal = newLogoLocal,
            tmdbId = finalHit.tmdbId,
            imdbId = newImdbId,
            source = "tmdb"
        )
        Log.i(TAG, "TMDB 补充成功 '${item.title}' (query='$usedQuery' -> ${finalHit.title}): rating=${newRating} imdb=${newImdbId.ifBlank { "-" }} cover=${newCoverLocal.take(40)} logo=${newLogoLocal.take(40)}")
        result
    }

    /**
     * H20：拉取 TMDB 剧情简介（overview），按 zh-CN > zh-TW / zh-HK > en-US 顺序回退。
     */
    private suspend fun fetchTmdbOverview(tmdbId: Int, isTv: Boolean, skipZhCn: Boolean = false): Pair<String, String>? = withContext(Dispatchers.IO) {
        if (tmdbId <= 0) return@withContext null
        val apiKey = resolveTmdbApiKey() ?: return@withContext null
        val kindPath = if (isTv) "tv" else "movie"
        val langs = if (skipZhCn) OVERVIEW_LANG_FALLBACK.drop(1) else OVERVIEW_LANG_FALLBACK
        for (lang in langs) {
            val overview = runCatching {
                val url = "$tmdbApiBase/$kindPath/$tmdbId?api_key=${enc(apiKey)}&language=$lang"
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .get()
                    .build()
                http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use ""
                    JSONObject(res.body?.string().orEmpty()).optString("overview").trim()
                }
            }.getOrDefault("")
            if (overview.isNotBlank()) {
                Log.i(TAG, "TMDB overview tmdb=$tmdbId 命中语言=$lang 长度=${overview.length}")
                return@withContext overview to lang
            }
        }
        Log.i(TAG, "TMDB overview tmdb=$tmdbId 各语言均为空（zh-CN/zh-TW/zh-HK/en-US）")
        null
    }

    private fun pickTmdbQueries(item: MediaItem): List<String> {
        // 候选查询按优先级排列：原始标题（中/英）优先，英文别名/原名次之。
        // 中文片用中文名搜更准（如《怪物》），英文片用英文名搜更准（如《落水狗》）。
        val raw = stripSeasonSuffix(item.rawTitle.ifBlank { item.title }.trim())
        val alt = stripSeasonSuffix(item.altTitle.trim())
        val orig = stripSeasonSuffix(item.meta?.originalTitle.orEmpty().trim())
        val out = ArrayList<String>()
        val seen = HashSet<String>()
        fun add(q: String) {
            val t = q.trim()
            if (t.length >= 2 && seen.add(t.lowercase())) out.add(t)
        }
        add(raw)
        add(alt)
        add(orig)
        add(item.title)
        return out
    }

    private suspend fun searchTmdb(query: String, yearHint: Int?, isTv: Boolean): TmdbHit? =
        searchTmdbCandidates(query, yearHint, isTv).firstOrNull()

    private suspend fun searchTmdbCandidates(query: String, yearHint: Int?, isTv: Boolean): List<TmdbHit> = withContext(Dispatchers.IO) {
        val apiKey = resolveTmdbApiKey() ?: return@withContext emptyList()
        val kindPath = if (isTv) "tv" else "movie"
        val urls = buildList {
            if (yearHint != null) {
                add("$tmdbApiBase/search/$kindPath?api_key=${enc(apiKey)}&query=${enc(query)}&year=$yearHint&language=zh-CN")
            }
            add("$tmdbApiBase/search/$kindPath?api_key=${enc(apiKey)}&query=${enc(query)}&language=zh-CN")
        }
        for (url in urls) {
            val hits = runCatching {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .get()
                    .build()
                http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use emptyList<TmdbHit>()
                    val json = JSONObject(res.body?.string().orEmpty())
                    val results = json.optJSONArray("results") ?: JSONArray()
                    if (results.length() == 0) return@use emptyList<TmdbHit>()
                    val preferred = ArrayList<TmdbHit>()
                    val fallback = ArrayList<TmdbHit>()
                    for (i in 0 until minOf(results.length(), 8)) {
                        val m = results.optJSONObject(i) ?: continue
                        val id = m.optInt("id", 0)
                        if (id <= 0) continue
                        val title = m.optString("title").ifBlank { m.optString("name") }
                        val yearStr = m.optString("release_date").ifBlank { m.optString("first_air_date") }
                        val year = Regex("""(19|20)\d{2}""").find(yearStr)?.value?.toIntOrNull()
                        val hit = TmdbHit(
                            tmdbId = id,
                            title = title,
                            rating = m.optDouble("vote_average", 0.0),
                            ratingCount = m.optInt("vote_count", 0),
                            posterPath = m.optString("poster_path").orEmpty(),
                            backdropPath = m.optString("backdrop_path").orEmpty(),
                            year = year
                        )
                        if (hit.backdropPath.isNotBlank() && hit.rating > 0.0) preferred.add(hit) else fallback.add(hit)
                    }
                    (preferred + fallback).take(5)
                }
            }.getOrDefault(emptyList())
            if (hits.isNotEmpty()) return@withContext hits
        }
        emptyList()
    }

    private suspend fun downloadBackdrop(id: String, url: String, maxBytes: Int = 0): String = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext ""
        val key = Regex("""[^a-zA-Z0-9_-]""").replace(id, "")
        val dest = File(store.coverDir, "${key}_backdrop.jpg")
        if (dest.exists() && dest.length() > 2000L) return@withContext dest.absolutePath
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", QuarkClient.WEB_UA)
                .header("Referer", "https://movie.douban.com/")
                .get()
                .build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching ""
                val cl = res.header("Content-Length")?.toLongOrNull() ?: 0L
                if (maxBytes > 0 && cl > maxBytes.toLong()) return@runCatching ""
                val bytes = res.body?.bytes() ?: return@runCatching ""
                if (bytes.size < 1500) return@runCatching ""
                if (maxBytes > 0 && bytes.size > maxBytes) return@runCatching ""
                store.coverDir.mkdirs()
                dest.writeBytes(bytes)
                dest.absolutePath
            }
        }.getOrDefault("")
    }

    /* ==================== Clear Logo (Hero 艺术字标题) ==================== */

    /**
     * H19：logo 语言优先级（数字越小越优先）——
     *  0 = zh-CN（简体中文，iso_639_1=zh 且 iso_3166_1=CN）
     *  1 = zh（中文，未标地区或其他中文地区）
     *  2 = zh-TW / zh-HK（繁体中文）
     *  3 = en（英文）
     *  4 = 无语言（iso_639_1 为空 / xx）及其他语言
     * 同一优先级内先取 TMDB 用户评分 vote_average 更高的一张，评分相同再取 vote_count 更高；
     * 仍相同保留接口返回顺序靠前者。
     * 说明：TMDB 的中文条目标签并不严格对应字形（例：Better Call Saul 票数最高的 zh-CN 条目
     * 实际是繁体「絕命律師」艺术字），按 vote_average 优先可在 zh-CN 内选到真正的简体字形。
     */
    /** logo 选用语言标记文件（与 logo 同目录，`xxx_logo.png` → `xxx_logo.lang`）。 */
    private fun logoLangMarker(logoFile: File): File =
        File(logoFile.parentFile, logoFile.nameWithoutExtension + ".lang")

    /** logo 是否已是当前选择逻辑（v3 规则）下的最新缓存（文件存在且语言标记为 v3）。 */
    fun isLogoFresh(logoPath: String?): Boolean {
        if (logoPath.isNullOrBlank()) return false
        val f = File(logoPath)
        val marker = logoLangMarker(f)
        if (!f.exists() || f.length() <= 1000L || !marker.exists()) return false
        return runCatching { marker.readText().startsWith(LOGO_RULE_VERSION) }.getOrDefault(false)
    }

    /** 检测下载字节流的背景类型（原生透明 / 可抠图纯黑底 / 不可抠图杂色实底）。 */
    private fun inspectLogoBackground(bytes: ByteArray): ClearLogoPixelHelper.LogoBackgroundKind {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching ClearLogoPixelHelper.LogoBackgroundKind.UNKEYABLE_OPAQUE
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 512) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                ?: return@runCatching ClearLogoPixelHelper.LogoBackgroundKind.UNKEYABLE_OPAQUE
            val w = bmp.width
            val h = bmp.height
            val pixels = IntArray(w * h)
            bmp.getPixels(pixels, 0, w, 0, 0, w, h)
            ClearLogoPixelHelper.classifyBackground(pixels, w, h)
        }.getOrDefault(ClearLogoPixelHelper.LogoBackgroundKind.UNKEYABLE_OPAQUE)
    }

    suspend fun fetchClearLogo(tmdbId: Int, isTv: Boolean, prefetchedLogos: JSONArray? = null): String = withContext(Dispatchers.IO) {
        if (tmdbId <= 0) return@withContext ""
        val dest = File(store.coverDir, "tmdb_${tmdbId}_logo.png")
        val marker = logoLangMarker(dest)
        // 仅当缓存文件存在且语言标记为当前规则版本（v3）时才直接复用；旧缓存按新规则重拉
        if (isLogoFresh(dest.absolutePath)) return@withContext dest.absolutePath

        val fetched = runCatching {
            val logos = prefetchedLogos ?: run {
                val apiKey = resolveTmdbApiKey() ?: return@run null
                val kindPath = if (isTv) "tv" else "movie"
                val url = "$tmdbApiBase/$kindPath/$tmdbId/images?api_key=${enc(apiKey)}&include_image_language=zh,en,null"
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .get()
                    .build()
                http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@run null
                    JSONObject(res.body?.string().orEmpty()).optJSONArray("logos")
                }
            }
            val candidates = sortLogoCandidates(logos)
            if (candidates.isEmpty()) return@runCatching ""

            // 优先选前 4 名候选中的原生透明图；若高优中文候选为可抠图黑底，先暂存兜底
            var blackBgZhFallback: Pair<LogoCandidateInfo, ByteArray>? = null
            var chosen: Pair<LogoCandidateInfo, ByteArray>? = null

            for (cand in candidates.take(4)) {
                val imgUrl = "$tmdbImgBase/w500${cand.path}"
                val imgReq = Request.Builder()
                    .url(imgUrl)
                    .header("User-Agent", QuarkClient.WEB_UA)
                    .get()
                    .build()
                val bytes = runCatching {
                    http.newCall(imgReq).execute().use { imgRes ->
                        if (!imgRes.isSuccessful) return@use null
                        imgRes.body?.bytes()?.takeIf { it.size >= 500 }
                    }
                }.getOrNull() ?: continue

                when (inspectLogoBackground(bytes)) {
                    ClearLogoPixelHelper.LogoBackgroundKind.NATIVE_TRANSPARENT -> {
                        chosen = cand to bytes
                        break
                    }
                    ClearLogoPixelHelper.LogoBackgroundKind.KEYABLE_BLACK_BG -> {
                        if (cand.rank <= 2 && blackBgZhFallback == null) {
                            blackBgZhFallback = cand to bytes
                        }
                    }
                    ClearLogoPixelHelper.LogoBackgroundKind.UNKEYABLE_OPAQUE -> {
                        // 跳过不可抠图的杂色实底矩形，继续看下一张候选
                    }
                }
            }

            val finalPick = chosen ?: blackBgZhFallback ?: return@runCatching ""
            store.coverDir.mkdirs()
            dest.writeBytes(finalPick.second)
            marker.writeText(LOGO_RULE_VERSION + finalPick.first.langTag)
            ClearLogoCache.clearCache()
            Log.i(TAG, "clearLogo tmdb=$tmdbId v3 选用=${finalPick.first.langTag} (rank=${finalPick.first.rank} png=${finalPick.first.isPng} avg=${finalPick.first.avg}) path=${finalPick.first.path}")
            dest.absolutePath
        }.getOrDefault("")
        if (fetched.isNotBlank()) return@withContext fetched
        // 拉取失败：若本地旧缓存仍存在，仅在它是透明/可抠图时才保留，否则返回空回退文字标题
        if (dest.exists() && dest.length() > 1000L) {
            val okOld = runCatching {
                inspectLogoBackground(dest.readBytes()) != ClearLogoPixelHelper.LogoBackgroundKind.UNKEYABLE_OPAQUE
            }.getOrDefault(false)
            if (okOld) return@withContext dest.absolutePath
        }
        ""
    }

    /* ==================== TMDB 单集数据（H7） ==================== */

    /** 单集信息：集数、标题、简介、时长（分钟）、缩略图本地路径 */
    data class EpisodeInfo(
        val number: Int,
        val title: String,
        val overview: String,
        val runtimeMin: Int,
        val stillLocal: String,
        val stillUrl: String
    )

    private val episodeDir: File = File(store.dataDir, "episodes").apply { mkdirs() }

    /**
     * 取影片的 TMDB 编号；meta 里已有则直接返回，没有就搜一次 TMDB 并写回片库。
     * 用于旧条目按需补齐（新刮削的条目在 enrichWithTmdb 里已自动保存）。
     * @return TMDB id，失败返回 0
     */
    suspend fun ensureTmdbId(item: MediaItem): Int = withContext(Dispatchers.IO) {
        if (!ScrapingGuard.canRunLocalScraping(item.provider)) return@withContext 0
        item.meta?.tmdbId?.takeIf { it > 0 }?.let { return@withContext it }
        if (resolveTmdbApiKey() == null) return@withContext 0
        for (q in pickTmdbQueries(item)) {
            val hit = searchTmdb(q, item.year, item.isTv) ?: continue
            if (item.year != null && hit.year != null && kotlin.math.abs(item.year - hit.year) > 2) continue
            val meta = item.meta ?: return@withContext 0
            val updated = item.copy(meta = meta.copy(tmdbId = hit.tmdbId))
            store.updateMediaItem(updated)
            Log.i(TAG, "ensureTmdbId '${item.title}' -> ${hit.tmdbId}（已写回片库）")
            return@withContext hit.tmdbId
        }
        Log.w(TAG, "ensureTmdbId '${item.title}' 未匹配到 TMDB 条目")
        0
    }

    /**
     * 拉取某季的单集列表（标题/简介/时长/缩略图）。
     * 整季 JSON 缓存在 episodes 目录（tmdb{id}_s{season}.json），缩略图下载到本地；
     * 缓存命中时直接读文件，不再请求网络。
     */
    suspend fun fetchSeasonEpisodes(item: MediaItem, season: Int): List<EpisodeInfo> = withContext(Dispatchers.IO) {
        if (!item.isTv) return@withContext emptyList()
        val tmdbId = ensureTmdbId(item)
        if (tmdbId <= 0) return@withContext emptyList()

        val cacheFile = File(episodeDir, "tmdb${tmdbId}_s${season}.json")
        if (cacheFile.exists() && cacheFile.length() > 100L) {
            val cached = runCatching { parseEpisodesJson(JSONObject(cacheFile.readText())) }.getOrNull()
            if (cached != null) return@withContext cached
        }

        val apiKey = resolveTmdbApiKey() ?: return@withContext emptyList()
        runCatching {
            val url = "$tmdbApiBase/tv/$tmdbId/season/$season?api_key=${enc(apiKey)}&language=zh-CN"
            val req = Request.Builder().url(url).header("Accept", "application/json").get().build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList<EpisodeInfo>()
                val json = JSONObject(res.body?.string().orEmpty())
                val eps = parseEpisodesJson(json)
                if (eps.isNotEmpty()) {
                    runCatching { cacheFile.writeText(json.toString()) }
                }
                eps
            }
        }.getOrDefault(emptyList())
    }

    /** 解析 TMDB season JSON；缩略图按需下载到本地（w300，约 55KB/张） */
    private suspend fun parseEpisodesJson(json: JSONObject): List<EpisodeInfo> {
        val arr = json.optJSONArray("episodes") ?: return emptyList()
        val out = ArrayList<EpisodeInfo>()
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val num = e.optInt("episode_number", 0)
            if (num <= 0) continue
            var stillLocal = ""
            val stillPath = e.optString("still_path").orEmpty()
            if (stillPath.isNotBlank()) {
                stillLocal = downloadStill("tmdb${json.optInt("id", 0)}_e${num}", "$tmdbImgBase/w300$stillPath")
            }
            out.add(
                EpisodeInfo(
                    number = num,
                    title = e.optString("name").trim(),
                    overview = e.optString("overview").trim(),
                    runtimeMin = e.optInt("runtime", 0),
                    stillLocal = stillLocal,
                    stillUrl = if (stillPath.isNotBlank()) "$tmdbImgBase/w300$stillPath" else ""
                )
            )
        }
        return out
    }

    private suspend fun downloadStill(id: String, url: String): String = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext ""
        val key = Regex("""[^a-zA-Z0-9_-]""").replace(id, "")
        val dest = File(episodeDir, "${key}_still.jpg")
        if (dest.exists() && dest.length() > 1000L) return@withContext dest.absolutePath
        runCatching {
            val req = Request.Builder().url(url).header("User-Agent", QuarkClient.WEB_UA).get().build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching ""
                val bytes = res.body?.bytes() ?: return@runCatching ""
                if (bytes.size < 800) return@runCatching ""
                dest.writeBytes(bytes)
                dest.absolutePath
            }
        }.getOrDefault("")
    }

    /* ==================== TMDB 演职人员（H8） ==================== */

    /** 演职人员：姓名、所饰角色（可能是英文）、头像本地路径。数据源为 TMDB credits。 */
    data class CastMember(
        val name: String,
        val character: String,
        val avatarLocal: String,
        val avatarUrl: String
    )

    private val castDir: File = File(store.dataDir, "cast").apply { mkdirs() }

    /**
     * 拉取演职人员（含头像与角色）。豆瓣 m 站接口只有姓名（2026-12-13 实测核实），
     * 按项目方确认改用 TMDB credits：头像 (profile_path w185) + 角色名（中文剧角色名常为英文）。
     * 整份 JSON 缓存在 cast 目录，命中后完全离线。
     */
    suspend fun fetchCast(item: MediaItem): List<CastMember> = withContext(Dispatchers.IO) {
        val tmdbId = ensureTmdbId(item)
        if (tmdbId <= 0) return@withContext emptyList()

        val cacheFile = File(castDir, "tmdb${tmdbId}_cast.json")
        if (cacheFile.exists() && cacheFile.length() > 100L) {
            val cached = runCatching { parseCastJson(JSONObject(cacheFile.readText())) }.getOrNull()
            if (cached != null) return@withContext cached
        }

        val apiKey = resolveTmdbApiKey() ?: return@withContext emptyList()
        runCatching {
            val kindPath = if (item.isTv) "tv" else "movie"
            val url = "$tmdbApiBase/$kindPath/$tmdbId/credits?api_key=${enc(apiKey)}&language=zh-CN"
            val req = Request.Builder().url(url).header("Accept", "application/json").get().build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList<CastMember>()
                val json = JSONObject(res.body?.string().orEmpty())
                val members = parseCastJson(json)
                if (members.isNotEmpty()) {
                    runCatching { cacheFile.writeText(json.toString()) }
                }
                members
            }
        }.getOrDefault(emptyList())
    }

    /** 解析 TMDB credits JSON 的 cast 数组（最多 14 人）；头像按需下载到本地（w185） */
    private suspend fun parseCastJson(json: JSONObject): List<CastMember> {
        val arr = json.optJSONArray("cast") ?: return emptyList()
        val out = ArrayList<CastMember>()
        for (i in 0 until arr.length()) {
            if (out.size >= 14) break
            val c = arr.optJSONObject(i) ?: continue
            val name = c.optString("name").trim()
            if (name.isEmpty()) continue
            val profilePath = c.optString("profile_path").orEmpty()
            var avatarLocal = ""
            if (profilePath.isNotBlank()) {
                avatarLocal = downloadAvatar(name, "$tmdbImgBase/w185$profilePath")
            }
            out.add(
                CastMember(
                    name = name,
                    character = c.optString("character").trim(),
                    avatarLocal = avatarLocal,
                    avatarUrl = if (profilePath.isNotBlank()) "$tmdbImgBase/w185$profilePath" else ""
                )
            )
        }
        return out
    }

    private suspend fun downloadAvatar(name: String, url: String): String = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext ""
        val key = AppStore.sha1Short(name, 16)
        val dest = File(castDir, "${key}_avatar.jpg")
        if (dest.exists() && dest.length() > 800L) return@withContext dest.absolutePath
        runCatching {
            val req = Request.Builder().url(url).header("User-Agent", QuarkClient.WEB_UA).get().build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@runCatching ""
                val bytes = res.body?.bytes() ?: return@runCatching ""
                if (bytes.size < 800) return@runCatching ""
                dest.writeBytes(bytes)
                dest.absolutePath
            }
        }.getOrDefault("")
    }

    /* ==================== TMDB 类似作品（Q3） ==================== */

    /**
     * 类似作品：TMDB similar 接口拿候选，再与片库按标题/年份匹配。
     * 按项目方确认（2026-12-13）：只显示片库里有的条目，点击直接跳该条目详情页，
     * 片库没有的不显示（避免死胡同）。
     * @return 匹配到的片库条目（按 TMDB 返回顺序，不含当前影片自己）
     */
    suspend fun fetchSimilarInLibrary(item: MediaItem): List<MediaItem> = withContext(Dispatchers.IO) {
        val tmdbId = ensureTmdbId(item)
        if (tmdbId <= 0) return@withContext emptyList()

        val apiKey = resolveTmdbApiKey() ?: return@withContext emptyList()
        val candidates = runCatching {
            val kindPath = if (item.isTv) "tv" else "movie"
            val url = "$tmdbApiBase/$kindPath/$tmdbId/similar?api_key=${enc(apiKey)}&language=zh-CN&page=1"
            val req = Request.Builder().url(url).header("Accept", "application/json").get().build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use emptyList<TmdbSimilarCandidate>()
                val json = JSONObject(res.body?.string().orEmpty())
                val arr = json.optJSONArray("results") ?: return@use emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val m = arr.optJSONObject(i) ?: continue
                        val title = m.optString("title").ifBlank { m.optString("name") }.trim()
                        if (title.isEmpty()) continue
                        val dateStr = m.optString("release_date").ifBlank { m.optString("first_air_date") }
                        add(
                            TmdbSimilarCandidate(
                                title = title,
                                originalTitle = m.optString("original_title").ifBlank { m.optString("original_name") }.trim(),
                                year = Regex("""(19|20)\d{2}""").find(dateStr)?.value?.toIntOrNull(),
                                tmdbId = m.optInt("id", 0)
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())

        val library = store.library
        val matched = ArrayList<MediaItem>()
        for (c in candidates) {
            for (lib in library) {
                if (lib.id == item.id) continue
                val sim = titleSimilarity(c.title, c.originalTitle, lib.title, lib.meta?.originalTitle.orEmpty())
                val yearOk = c.year == null || lib.year == null || kotlin.math.abs(c.year - lib.year) <= 1
                if (sim >= 0.72 && yearOk && matched.none { it.id == lib.id }) {
                    matched.add(lib)
                    break
                }
            }
            if (matched.size >= 20) break
        }
        matched
    }

    private data class TmdbSimilarCandidate(
        val title: String,
        val originalTitle: String,
        val year: Int?,
        val tmdbId: Int
    )

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")
}
