package com.quarkbox.app.data

/**
 * 音轨识别与标签格式化（纯 JVM 可测，不依赖 Android Framework）。
 *
 * 解决的问题：
 *  - 同时从 `codecs` 与 `sampleMimeType` 解析音频编码（TrueHD / DTS-HD / DTS / DD+ Atmos / DD+ / AC-3 / AAC / FLAC / Opus / ALAC / PCM）；
 *  - 准确区分声道数（1.0 / 2.0 / 5.1 / 7.1，不再把 7.1 错标成 5.1）；
 *  - 隐藏无意义的 `und` / `UND` 未指定语言码，补全 `yue` 粤语等中文地区标签；
 *  - 对完全同名的音轨追加真实序号 `· 轨 N` 以便区分；
 *  - 尊重轨道本身与标题是否重复，避免出现 `中文 · 中文`。
 */
object AudioTrackLabelHelper {

    data class AudioTrackMeta(
        val label: String?,
        val language: String?,
        val codecs: String?,
        val sampleMimeType: String?,
        val channelCount: Int,
        val sampleRate: Int = 0,
        val bitrate: Int = 0,
        val supported: Boolean = true
    )

    fun parseCodecLabel(codecs: String?, sampleMimeType: String? = null): String? {
        val c = codecs?.trim()?.lowercase().orEmpty()
        if (c.isNotEmpty()) {
            val fromCodecs = when {
                c.startsWith("mp4a.40") -> "AAC"
                c.startsWith("mp4a.a5") || c.startsWith("mp4a.a6") -> "AC-3"
                c.contains("ec-3") && c.contains("joc") -> "DD+ Atmos"
                c.startsWith("ec-3") || c.startsWith("ec3") || c.startsWith("eac3") -> "DD+"
                c.startsWith("ac-3") || c.startsWith("ac3") -> "AC-3"
                c.startsWith("truehd") || c.startsWith("mlp") -> "TrueHD"
                c.startsWith("dts-hd") || c.startsWith("dtsh") || c.startsWith("dtsl") || c.startsWith("dtse") -> "DTS-HD"
                c.startsWith("dts") -> "DTS"
                c.startsWith("flac") -> "FLAC"
                c.startsWith("opus") -> "Opus"
                c.startsWith("ac4") || c.startsWith("ac-4") -> "AC-4"
                c.startsWith("vorbis") -> "Vorbis"
                c.startsWith("alac") -> "ALAC"
                else -> null
            }
            if (fromCodecs != null) return fromCodecs
        }
        val mime = sampleMimeType?.trim()?.lowercase().orEmpty()
        return when {
            mime == "audio/true-hd" || mime == "audio/mlp" -> "TrueHD"
            mime == "audio/vnd.dts.hd" || mime == "audio/vnd.dts.hd;profile=lbr" -> "DTS-HD"
            mime == "audio/vnd.dts" || mime == "audio/vnd.dts.uhd" -> "DTS"
            mime == "audio/eac3-joc" -> "DD+ Atmos"
            mime == "audio/eac3" -> "DD+"
            mime == "audio/ac3" -> "AC-3"
            mime == "audio/ac4" -> "AC-4"
            mime == "audio/mp4a-latm" || mime == "audio/aac" -> "AAC"
            mime == "audio/flac" -> "FLAC"
            mime == "audio/opus" -> "Opus"
            mime == "audio/vorbis" -> "Vorbis"
            mime == "audio/alac" -> "ALAC"
            mime == "audio/mpeg" || mime == "audio/mp3" -> "MP3"
            mime.startsWith("audio/raw") || mime.startsWith("audio/pcm") -> "PCM"
            else -> null
        }
    }

    fun parseChannelLabel(channelCount: Int): String? = when (channelCount) {
        1 -> "1.0"
        2 -> "2.0"
        3 -> "2.1"
        4 -> "4.0"
        5 -> "5.0"
        6 -> "5.1"
        7 -> "6.1"
        8 -> "7.1"
        else -> if (channelCount > 0) "${channelCount} 声道" else null
    }

    /** 将 ISO 语言码转换为可读中文名称；und / undetermined / 未知占位符返回 null。 */
    fun parseLanguageLabel(lang: String?): String? {
        val raw = lang?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val l = raw.lowercase()
        if (l == "und" || l == "undetermined" || l == "unk" || l == "unknown" || l == "zxx" || l == "mul") {
            return null
        }
        return when {
            l == "yue" || l.startsWith("yue-") || l == "zh-hk" || l == "zh-yue" || l == "cantonese" -> "粤语"
            l == "cmn" || l.startsWith("cmn-") -> "国语"
            l.startsWith("zh") || l == "chi" || l == "zho" -> "中文"
            l.startsWith("en") -> "英语"
            l.startsWith("ja") -> "日语"
            l.startsWith("ko") -> "韩语"
            l.startsWith("fr") -> "法语"
            l.startsWith("de") -> "德语"
            l.startsWith("es") -> "西班牙语"
            l.startsWith("ru") -> "俄语"
            l.startsWith("th") -> "泰语"
            l.startsWith("ar") -> "阿拉伯语"
            l.startsWith("cs") -> "捷克语"
            l.startsWith("da") -> "丹麦语"
            l.startsWith("el") || l.startsWith("gre") -> "希腊语"
            l.startsWith("fi") -> "芬兰语"
            l.startsWith("he") || l.startsWith("heb") -> "希伯来语"
            l.startsWith("hi") -> "印地语"
            l.startsWith("hu") -> "匈牙利语"
            l.startsWith("id") || l.startsWith("ind") || l == "in" || l.startsWith("in-") || l.startsWith("in_") ||
                l.startsWith("ms-id") || l.startsWith("ms_id") -> "印尼语"
            l.startsWith("it") -> "意大利语"
            l.startsWith("nl") -> "荷兰语"
            l.startsWith("no") || l.startsWith("nb") -> "挪威语"
            l.startsWith("pl") -> "波兰语"
            l.startsWith("pt") -> "葡萄牙语"
            l.startsWith("sv") -> "瑞典语"
            l.startsWith("tr") -> "土耳其语"
            l.startsWith("uk") -> "乌克兰语"
            l.startsWith("vi") -> "越南语"
            l.startsWith("ro") -> "罗马尼亚语"
            l.startsWith("sk") -> "斯洛伐克语"
            l.startsWith("sl") -> "斯洛文尼亚语"
            l.startsWith("bg") -> "保加利亚语"
            l.startsWith("hr") -> "克罗地亚语"
            l.startsWith("fa") -> "波斯语"
            l.startsWith("ms") || l == "may" || l == "msa" || l == "zsm" -> "马来语"
            l.startsWith("tl") || l.startsWith("fil") -> "菲律宾语"
            else -> raw
        }
    }

    /** 构建单条音轨的可读标签（不包含“轨 N”去重后缀）。 */
    fun formatTrackLabel(meta: AudioTrackMeta, fallbackIndex: Int): String {
        val parts = ArrayList<String>(4)
        val rawTitle = meta.label?.trim().orEmpty()
            .takeIf { it.isNotEmpty() && !it.equals("und", true) && !it.equals("undetermined", true) }
        val langLabel = parseLanguageLabel(meta.language)
        val codecLabel = parseCodecLabel(meta.codecs, meta.sampleMimeType)
        val channelLabel = parseChannelLabel(meta.channelCount)

        if (langLabel != null) parts.add(langLabel)
        if (rawTitle != null &&
            !rawTitle.equals(langLabel, ignoreCase = true) &&
            !rawTitle.equals(meta.language, ignoreCase = true)
        ) {
            // 若轨道标题本身已包含语言/编码信息则保留并放在最前，否则作为补充说明
            if (langLabel == null) parts.add(rawTitle) else parts.add(rawTitle)
        }
        if (codecLabel != null && parts.none { it.contains(codecLabel, ignoreCase = true) }) {
            parts.add(codecLabel)
        }
        if (channelLabel != null && parts.none { it.contains(channelLabel, ignoreCase = true) }) {
            parts.add(channelLabel)
        }
        return parts.joinToString(" · ").ifBlank { "音轨 ${fallbackIndex + 1}" }
    }

    /** 对重复的音轨标签追加真实序号（例如 `中文 · DTS · 5.1 · 轨 1`）。 */
    fun disambiguateLabels(labels: List<String>): List<String> {
        val counts = labels.groupingBy { it }.eachCount()
        if (counts.values.none { it > 1 }) return labels
        val seen = HashMap<String, Int>()
        return labels.map { lbl ->
            val n = (seen[lbl] ?: 0) + 1
            seen[lbl] = n
            if ((counts[lbl] ?: 0) > 1) "$lbl · 轨 $n" else lbl
        }
    }
}
