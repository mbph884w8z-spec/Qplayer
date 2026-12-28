package com.quarkbox.app.data

import java.util.Locale

/**
 * Content classification for 5-source poster routing.
 */
enum class PosterContentKind {
    /** 番剧 / 动画（含日漫与动画剧集/电影） */
    ANIME,
    /** 欧美电影 */
    WESTERN_MOVIE,
    /** 欧美剧集 */
    WESTERN_TV,
    /** 华语 / 日韩及其他（严格保持现行豆瓣/TMDB相对顺序，缺图 iTunes 补） */
    CJK_OR_OTHER
}

/**
 * Distinct poster provider slots in priority routing.
 */
enum class PosterSlot(val sourceTag: String) {
    BANGUMI("bangumi"),
    TMDB_ZH("tmdb_zh"),
    TMDB_EN("tmdb_en"),
    ITUNES_ANY("itunes"),
    ITUNES_PORTRAIT("itunes"),
    TVMAZE("tvmaze"),
    DOUBAN("douban"),
    /** iTunes 剧集 1:1 方图仅在所有常规来源完全无图时兜底 */
    ITUNES_SQUARE_FALLBACK("itunes_sq")
}

data class PosterCandidateAsset(
    val slot: PosterSlot,
    val url: String,
    val sourceId: String = "",
    val isSquare: Boolean = false
)

/**
 * Pure-Kotlin 5-source poster routing, region classification, and iTunes country fallback strategy.
 *
 * Priority matrix (strictly preserves legacy Douban/TMDB relative ordering for CJK/Korean/Japanese):
 *  - 番剧 (ANIME):           Bangumi → TMDB(中文→英文) → 豆瓣 → iTunes
 *  - 欧美电影 (WESTERN_MOVIE): TMDB中文 → iTunes → TMDB英文 → 豆瓣
 *  - 欧美剧集 (WESTERN_TV):    TMDB中文 → iTunes(仅竖版) → TVmaze → TMDB英文 → 豆瓣 → [全无图时 iTunes 1:1 方图兜底]
 *  - 华语/日韩 (CJK_OR_OTHER): 现行顺序不变（有 TMDB Key 时 TMDB 中文→英文 覆盖豆瓣；无 Key 时豆瓣）→ 缺图 iTunes 补
 */
object PosterSourceRouter {

    private val ANIME_GENRE_HINTS = listOf("动画", "动漫", "番剧", "anime", "animation")

    private val CJK_COUNTRY_HINTS = listOf(
        "中国", "大陆", "内地", "香港", "台湾", "台灣", "澳门", "华语", "華語",
        "china", "hong kong", "taiwan", "cn", "hk", "tw",
        "日本", "japan", "jp",
        "韩国", "韓國", "南韩", "korea", "kr"
    )

    private val JAPAN_HINTS = listOf("日本", "japan", "jp")
    private val KOREA_HINTS = listOf("韩国", "韓國", "korea", "kr")
    private val CHINESE_COUNTRY_HINTS = listOf("中国", "大陆", "内地", "香港", "台湾", "台灣", "澳门", "china", "hong kong", "taiwan")

    private val WESTERN_COUNTRY_HINTS = listOf(
        "美国", "美國", "英国", "英國", "法国", "法國", "德国", "德國", "加拿大",
        "澳大利亚", "澳洲", "新西兰", "西班牙", "意大利", "瑞典", "丹麦", "挪威",
        "芬兰", "荷兰", "比利时", "瑞士", "奥地利", "爱尔兰", "波兰", "捷克",
        "俄罗斯", "巴西", "墨西哥", "阿根廷", "欧洲",
        "usa", "u.s.", "united states", "uk", "united kingdom", "britain", "england",
        "france", "germany", "canada", "australia", "new zealand", "spain", "italy",
        "sweden", "denmark", "norway", "ireland", "netherlands", "poland", "russia", "europe"
    )

    /**
     * Classifies an item into one of the four poster routing buckets based on category,
     * genres, countries, TV flag, and title scripts.
     */
    fun classifyContent(
        category: String,
        isTv: Boolean,
        genres: List<String>,
        countries: List<String>,
        title: String = "",
        originalTitle: String = "",
        altTitle: String = ""
    ): PosterContentKind {
        val catLower = category.trim().lowercase(Locale.US)
        val isAnime = catLower == "anime" ||
            genres.any { g -> ANIME_GENRE_HINTS.any { hint -> g.contains(hint, ignoreCase = true) } }
        if (isAnime) return PosterContentKind.ANIME

        val normalizedCountries = countries.map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }
        val hasCjkCountry = normalizedCountries.any { c -> CJK_COUNTRY_HINTS.any { h -> c.contains(h) } }
        val hasWesternCountry = normalizedCountries.any { c -> WESTERN_COUNTRY_HINTS.any { h -> c.contains(h) } }

        val isWestern = when {
            hasWesternCountry && !hasCjkCountry -> true
            hasCjkCountry -> false
            // If countries are missing, infer Western only when original/alt title is purely Latin (non-CJK/Kana/Hangul)
            else -> {
                val orig = originalTitle.ifBlank { altTitle }.trim()
                orig.isNotBlank() &&
                    orig.any { it in 'A'..'Z' || it in 'a'..'z' } &&
                    !containsCjkOrKanaOrHangul(orig) &&
                    !hasPureChineseTitleWithoutAlt(title, orig)
            }
        }

        if (isWestern) {
            return if (isTv) PosterContentKind.WESTERN_TV else PosterContentKind.WESTERN_MOVIE
        }
        return PosterContentKind.CJK_OR_OTHER
    }

    private fun containsCjkOrKanaOrHangul(s: String): Boolean = s.any { ch ->
        ch in '\u4E00'..'\u9FFF' || // CJK Unified
            ch in '\u3040'..'\u30FF' || // Hiragana & Katakana
            ch in '\uAC00'..'\uD7AF'    // Hangul
    }

    private fun hasPureChineseTitleWithoutAlt(title: String, orig: String): Boolean =
        orig.isBlank() && MediaParser.hasCjk(title)

    /**
     * Returns the exact ordered poster slot priority list for [kind] and [hasTmdbKey].
     *
     * Note on legacy Douban/TMDB order:
     * In [MetadataService], Douban/Maoyan/WMDB builds the initial entry, and when TMDB Key is
     * present, `enrichWithTmdb` overlays TMDB poster (`zh-CN > other zh > en/textless`) over Douban.
     * Thus for [PosterContentKind.CJK_OR_OTHER]:
     *  - With TMDB key: `TMDB_ZH → TMDB_EN → DOUBAN → ITUNES_ANY` (exact legacy TMDB-over-Douban order, iTunes fills gaps).
     *  - Without TMDB key: `DOUBAN → ITUNES_ANY` (exact legacy Douban order, iTunes fills gaps).
     */
    fun priorityOrder(
        kind: PosterContentKind,
        hasTmdbKey: Boolean,
        isTv: Boolean = (kind == PosterContentKind.WESTERN_TV)
    ): List<PosterSlot> {
        val raw = when (kind) {
            PosterContentKind.ANIME -> listOf(
                PosterSlot.BANGUMI,
                PosterSlot.TMDB_ZH,
                PosterSlot.TMDB_EN,
                PosterSlot.DOUBAN,
                if (isTv) PosterSlot.ITUNES_PORTRAIT else PosterSlot.ITUNES_ANY,
                PosterSlot.ITUNES_SQUARE_FALLBACK
            )
            PosterContentKind.WESTERN_MOVIE -> listOf(
                PosterSlot.TMDB_ZH,
                PosterSlot.ITUNES_ANY,
                PosterSlot.TMDB_EN,
                PosterSlot.DOUBAN
            )
            PosterContentKind.WESTERN_TV -> listOf(
                PosterSlot.TMDB_ZH,
                PosterSlot.ITUNES_PORTRAIT,
                PosterSlot.TVMAZE,
                PosterSlot.TMDB_EN,
                PosterSlot.DOUBAN,
                PosterSlot.ITUNES_SQUARE_FALLBACK
            )
            PosterContentKind.CJK_OR_OTHER -> listOf(
                PosterSlot.TMDB_ZH,
                PosterSlot.TMDB_EN,
                PosterSlot.DOUBAN,
                if (isTv) PosterSlot.ITUNES_PORTRAIT else PosterSlot.ITUNES_ANY,
                PosterSlot.ITUNES_SQUARE_FALLBACK
            )
        }
        return raw.filter { slot ->
            if (!hasTmdbKey && (slot == PosterSlot.TMDB_ZH || slot == PosterSlot.TMDB_EN)) {
                false
            } else if (!isTv && slot == PosterSlot.ITUNES_SQUARE_FALLBACK) {
                false
            } else {
                true
            }
        }
    }

    /**
     * Picks the winning poster asset according to [priorityOrder], enforcing:
     *  - `ITUNES_PORTRAIT` rejects 1:1 square artwork (`isSquare == true`).
     *  - `ITUNES_SQUARE_FALLBACK` only wins when every higher-priority slot has no valid image.
     */
    fun selectBestPoster(
        kind: PosterContentKind,
        hasTmdbKey: Boolean,
        isTv: Boolean,
        available: Map<PosterSlot, PosterCandidateAsset>
    ): PosterCandidateAsset? {
        val order = priorityOrder(kind, hasTmdbKey, isTv)
        for (slot in order) {
            val cand = available[slot] ?: continue
            if (cand.url.isBlank()) continue
            if (slot == PosterSlot.ITUNES_PORTRAIT && cand.isSquare) continue
            return cand
        }
        return null
    }

    /**
     * Explicit iTunes Storefront `country` retry sequence by content origin.
     * When a country returns zero qualifying matches, caller retries the next country in order.
     */
    fun itunesCountryOrder(
        kind: PosterContentKind,
        countries: List<String>,
        hasCjkQuery: Boolean
    ): List<String> {
        val lowerCountries = countries.map { it.trim().lowercase(Locale.US) }
        val isJapan = lowerCountries.any { c -> JAPAN_HINTS.any { c.contains(it) } }
        val isKorea = lowerCountries.any { c -> KOREA_HINTS.any { c.contains(it) } }
        val isChinese = lowerCountries.any { c -> CHINESE_COUNTRY_HINTS.any { c.contains(it) } }
        return when {
            kind == PosterContentKind.ANIME || isJapan -> listOf("jp", "tw", "hk", "us")
            isKorea -> listOf("kr", "tw", "hk", "us")
            isChinese -> listOf("cn", "hk", "tw", "us")
            kind == PosterContentKind.WESTERN_MOVIE || kind == PosterContentKind.WESTERN_TV ->
                listOf("us", "gb", "hk", "tw", "cn")
            hasCjkQuery -> listOf("cn", "hk", "tw", "us")
            else -> listOf("us", "gb", "hk", "cn")
        }
    }
}
