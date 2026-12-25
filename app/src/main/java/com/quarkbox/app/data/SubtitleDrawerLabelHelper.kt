package com.quarkbox.app.data

/**
 * Formats subtitle drawer rows so sibling subtitles sharing a long filename prefix
 * (e.g. episode series `.srt` files or multi-language movie tracks) remain clearly distinguishable
 * instead of truncating into identical labels.
 */
data class SubtitleDrawerDisplay(
    val primary: String,
    val secondary: String?,
    val badge: String
)

object SubtitleDrawerLabelHelper {

    private val trimChars = charArrayOf(' ', '.', '-', '_', '[', ']', '(', ')', '·', '—', '–')

    fun sourceBadge(provider: String, ext: String): String {
        val extUpper = ext.ifBlank { "srt" }.uppercase()
        val src = when {
            parseWebDavRecordId(provider) != null -> "WebDAV"
            parseSmbRecordId(provider) != null -> "SMB"
            provider.equals("115", ignoreCase = true) -> "115"
            provider.equals("emby", ignoreCase = true) || provider.startsWith("emby:", ignoreCase = true) -> "Emby"
            else -> "夸克"
        }
        return "$src · $extUpper"
    }

    fun formatSubtitleList(subs: List<SubtitleTrack>): List<SubtitleDrawerDisplay> {
        if (subs.isEmpty()) return emptyList()
        val baseNames = subs.map { stripExtension(it.name) }
        val badges = subs.map { sourceBadge(it.provider, it.ext) }

        if (subs.size == 1) {
            return listOf(SubtitleDrawerDisplay(primary = baseNames[0], secondary = null, badge = badges[0]))
        }

        val (lcpLen, lcsLen) = computeCommonPrefixSuffix(baseNames)
        val useDiff = lcpLen >= 6 || lcsLen >= 6

        return subs.indices.map { i ->
            val base = baseNames[i]
            val badge = badges[i]
            if (!useDiff) {
                SubtitleDrawerDisplay(primary = base, secondary = null, badge = badge)
            } else {
                val endIdx = (base.length - lcsLen).coerceAtLeast(lcpLen)
                val rawDiff = base.substring(lcpLen, endIdx).trim(*trimChars)
                when {
                    rawDiff.isNotBlank() && rawDiff.length <= 6 -> {
                        val friendly = friendlyLanguageTag(rawDiff)
                        SubtitleDrawerDisplay(
                            primary = friendly ?: rawDiff,
                            secondary = base,
                            badge = badge
                        )
                    }
                    rawDiff.isNotBlank() -> {
                        SubtitleDrawerDisplay(
                            primary = rawDiff,
                            secondary = base,
                            badge = badge
                        )
                    }
                    else -> {
                        val folderHint = subs[i].fid.replace('\\', '/')
                            .substringBeforeLast('/', "")
                            .substringAfterLast('/', "")
                        SubtitleDrawerDisplay(
                            primary = if (folderHint.isNotBlank()) "$folderHint / $base" else base,
                            secondary = base.takeIf { folderHint.isNotBlank() },
                            badge = badge
                        )
                    }
                }
            }
        }
    }

    fun formatLocalSubtitleList(names: List<String>): List<Pair<String, String?>> {
        if (names.isEmpty()) return emptyList()
        val baseNames = names.map { stripExtension(it) }
        if (names.size == 1) return listOf(baseNames[0] to null)
        val (lcpLen, lcsLen) = computeCommonPrefixSuffix(baseNames)
        if (lcpLen < 6 && lcsLen < 6) return baseNames.map { it to null }
        return baseNames.map { base ->
            val endIdx = (base.length - lcsLen).coerceAtLeast(lcpLen)
            val diff = base.substring(lcpLen, endIdx).trim(*trimChars)
            if (diff.isNotBlank()) {
                (friendlyLanguageTag(diff) ?: diff) to base
            } else {
                base to null
            }
        }
    }

    private fun stripExtension(name: String): String {
        val idx = name.lastIndexOf('.')
        return if (idx > 0 && idx >= name.length - 5) name.substring(0, idx) else name
    }

    private fun computeCommonPrefixSuffix(strings: List<String>): Pair<Int, Int> {
        val minLen = strings.minOf { it.length }
        var lcp = 0
        while (lcp < minLen) {
            val ch = strings[0][lcp]
            if (strings.all { it[lcp] == ch }) lcp++ else break
        }
        // Back off prefix so we never cut inside digits or right after an episode marker
        while (lcp > 0 && shouldBackOffPrefix(strings, lcp)) {
            lcp--
        }

        var lcs = 0
        while (lcs < minLen - lcp) {
            val ch = strings[0][strings[0].length - 1 - lcs]
            if (strings.all { it[it.length - 1 - lcs] == ch }) lcs++ else break
        }
        // Back off suffix so we never cut inside digits or split right before a word fragment
        while (lcs > 0 && shouldBackOffSuffix(strings, lcs)) {
            lcs--
        }
        return lcp to lcs
    }

    private fun shouldBackOffPrefix(strings: List<String>, lcp: Int): Boolean {
        val prev = strings[0][lcp - 1]
        if (prev.isDigit() && strings.any { lcp < it.length && it[lcp].isDigit() }) return true
        // Keep markers like 第01話, E01, EP01, S01E01 intact
        if (prev in charArrayOf('第', 'E', 'e', 'S', 's') && strings.any { lcp < it.length && it[lcp].isDigit() }) {
            return true
        }
        if (prev in charArrayOf('P', 'p') && lcp >= 2 && strings[0][lcp - 2] in charArrayOf('E', 'e')) {
            return true
        }
        return false
    }

    private fun shouldBackOffSuffix(strings: List<String>, lcs: Int): Boolean {
        val nextIdx0 = strings[0].length - lcs
        if (nextIdx0 <= 0) return false
        val firstOfSuffix = strings[0][nextIdx0]
        if (firstOfSuffix.isDigit() && strings.any { s ->
                val idx = s.length - lcs
                idx > 0 && s[idx - 1].isDigit()
            }
        ) return true
        return false
    }

    private fun friendlyLanguageTag(raw: String): String? = when (raw.lowercase()) {
        "zh", "chi", "zho", "cn" -> "中文 ($raw)"
        "chs", "sc", "zh-cn", "zh-hans" -> "简体中文 ($raw)"
        "cht", "tc", "zh-tw", "zh-hk", "zh-hant" -> "繁体中文 ($raw)"
        "en", "eng" -> "英文 ($raw)"
        "ja", "jp", "jpn" -> "日文 ($raw)"
        "ko", "kor" -> "韩文 ($raw)"
        else -> null
    }
}
