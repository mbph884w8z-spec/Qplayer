package com.quarkbox.app.data

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val lineColors: List<Int?> = emptyList(),
    val lineFontSizes: List<Float?> = emptyList(),
    val isEffectCue: Boolean = false,
    val posXFrac: Float? = null,
    val posYFrac: Float? = null
)

/**
 * Bulletproof Chinese & bilingual subtitle decoder and SRT/ASS/SSA/VTT parser.
 * Handles UTF-8 (with/without BOM), UTF-16 LE/BE (with/without BOM), GB18030/GBK,
 * and repairs Latin-1 double-encoded GBK mojibake (e.g. "¿ìµã»ï¼Æ").
 */
object SubtitleDecoder {

    private val charsetGb18030: Charset by lazy {
        runCatching { Charset.forName("GB18030") }
            .recoverCatching { Charset.forName("GBK") }
            .getOrDefault(StandardCharsets.UTF_8)
    }

    private val charsetIso88591: Charset = StandardCharsets.ISO_8859_1

    fun decodeBytes(buf: ByteArray): String {
        if (buf.isEmpty()) return ""

        // 1. BOM checks
        if (buf.size >= 3 &&
            (buf[0].toInt() and 0xFF) == 0xEF &&
            (buf[1].toInt() and 0xFF) == 0xBB &&
            (buf[2].toInt() and 0xFF) == 0xBF
        ) {
            return repairLatin1Mojibake(String(buf, 3, buf.size - 3, StandardCharsets.UTF_8))
        }
        if (buf.size >= 2 &&
            (buf[0].toInt() and 0xFF) == 0xFF &&
            (buf[1].toInt() and 0xFF) == 0xFE
        ) {
            return String(buf, 2, buf.size - 2, StandardCharsets.UTF_16LE)
        }
        if (buf.size >= 2 &&
            (buf[0].toInt() and 0xFF) == 0xFE &&
            (buf[1].toInt() and 0xFF) == 0xFF
        ) {
            return String(buf, 2, buf.size - 2, StandardCharsets.UTF_16BE)
        }

        // 2. BOM-less UTF-16 LE / BE detection via NUL byte distribution
        val checkLen = minOf(buf.size, 4096)
        var nulEven = 0
        var nulOdd = 0
        for (i in 0 until checkLen) {
            if (buf[i].toInt() == 0) {
                if ((i and 1) == 0) nulEven++ else nulOdd++
            }
        }
        if (nulOdd > checkLen / 8 && nulEven < nulOdd / 4) {
            return String(buf, StandardCharsets.UTF_16LE)
        }
        if (nulEven > checkLen / 8 && nulOdd < nulEven / 4) {
            return String(buf, StandardCharsets.UTF_16BE)
        }

        // 3. Strict UTF-8 decode first
        val strictUtf8 = runCatching {
            val dec = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            dec.decode(ByteBuffer.wrap(buf)).toString()
        }.getOrNull()

        if (strictUtf8 != null) {
            return repairLatin1Mojibake(strictUtf8)
        }

        // 4. Fallback to GB18030 / GBK (classic Chinese subtitle encoding)
        return runCatching { String(buf, charsetGb18030) }
            .getOrElse { String(buf, StandardCharsets.UTF_8) }
    }

    fun repairLatin1Mojibake(text: String): String {
        if (text.isEmpty()) return text
        var cjk = 0
        var latinExt = 0
        val limit = minOf(text.length, 16000)
        for (i in 0 until limit) {
            val c = text[i]
            if (c in '\u4E00'..'\u9FFF') cjk++
            else if (c in '\u00A1'..'\u00FF') latinExt++
        }
        if (cjk < 5 && latinExt >= 24) {
            val candidate = runCatching {
                val latinBytes = text.toByteArray(charsetIso88591)
                String(latinBytes, charsetGb18030)
            }.getOrNull()
            if (candidate != null) {
                var candCjk = 0
                var candRep = 0
                val cLim = minOf(candidate.length, 16000)
                for (i in 0 until cLim) {
                    val c = candidate[i]
                    if (c in '\u4E00'..'\u9FFF') candCjk++
                    else if (c == '\uFFFD') candRep++
                }
                if (candCjk > latinExt / 4 && candRep < candCjk / 5) {
                    return candidate
                }
            }
        }
        return text
    }

    /* ==================== SRT / VTT / ASS / SSA Parser ==================== */

    private val timeRangeRegex = Regex(
        """(\d{1,2}:)?(\d{1,2}):(\d{1,2})[.,](\d{1,3})\s*-->\s*(\d{1,2}:)?(\d{1,2}):(\d{1,2})[.,](\d{1,3})"""
    )
    private val assTagRegex = Regex("""\{[^}]*\}""")
    private val assDrawingTagRegex = Regex("""\\p[1-9]\d*""", RegexOption.IGNORE_CASE)
    private val assEffectTagRegex = Regex(
        """\\(?:pos|move|org)\s*\(|\\[kK](?:f|o)?\d+""",
        RegexOption.IGNORE_CASE
    )
    private val assPosTagRegex = Regex(
        """\\(?:pos|move)\s*\(\s*([+-]?\d+(?:\.\d+)?)\s*,\s*([+-]?\d+(?:\.\d+)?)""",
        RegexOption.IGNORE_CASE
    )
    private val assPrimaryColorTagRegex = Regex("""\\1?c&[Hh]([0-9a-fA-F]{6,8})&?""")
    private val assFontSizeTagRegex = Regex("""\\fs(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val assResetTagRegex = Regex("""\\r([^\\}]*)""")
    private val assNewlineRegex = Regex("""\\[Nn]""")

    private val htmlTagRegex = Regex("""</?(?:font|b|i|u|c|s|ruby|rt|span|div)[^>]*>""", RegexOption.IGNORE_CASE)
    private val fontTagTokenRegex = Regex("""<(/?)font\b([^>]*)>""", RegexOption.IGNORE_CASE)
    private val fontColorAttrRegex = Regex("""\bcolor\s*=\s*(?:"([^"]+)"|'([^']+)'|([^\s>]+))""", RegexOption.IGNORE_CASE)
    private val fontSizeAttrRegex = Regex("""\bsize\s*=\s*(?:"([^"]+)"|'([^']+)'|([^\s>]+))""", RegexOption.IGNORE_CASE)

    private data class AssStyleDef(
        val primaryColor: Int?,
        val fontSize: Float?
    )

    private val namedHtmlColors: Map<String, Int> = mapOf(
        "white" to 0xFFFFFFFF.toInt(),
        "black" to 0xFF000000.toInt(),
        "yellow" to 0xFFFFFF00.toInt(),
        "cyan" to 0xFF00FFFF.toInt(),
        "aqua" to 0xFF00FFFF.toInt(),
        "red" to 0xFFFF0000.toInt(),
        "green" to 0xFF008000.toInt(),
        "lime" to 0xFF00FF00.toInt(),
        "blue" to 0xFF0000FF.toInt(),
        "gray" to 0xFF808080.toInt(),
        "grey" to 0xFF808080.toInt(),
        "silver" to 0xFFC0C0C0.toInt(),
        "orange" to 0xFFFFA500.toInt(),
        "gold" to 0xFFFFD700.toInt(),
        "magenta" to 0xFFFF00FF.toInt(),
        "fuchsia" to 0xFFFF00FF.toInt(),
        "pink" to 0xFFFFC0CB.toInt()
    )

    fun isAssFormat(rawText: String, extHint: String = ""): Boolean {
        val ext = extHint.trim().lowercase().trimStart('.')
        if (ext == "ass" || ext == "ssa") return true
        return rawText.contains("[Events]", ignoreCase = true) &&
            rawText.contains("Dialogue:", ignoreCase = true)
    }

    internal fun parseHtmlColor(raw: String): Int? {
        val token = raw.trim().trim('"', '\'').lowercase()
        if (token.isEmpty()) return null
        namedHtmlColors[token]?.let { return it }
        if (token.startsWith("#")) {
            val hex = token.substring(1)
            return when (hex.length) {
                3 -> {
                    val r = hex[0].digitToIntOrNull(16) ?: return null
                    val g = hex[1].digitToIntOrNull(16) ?: return null
                    val b = hex[2].digitToIntOrNull(16) ?: return null
                    (0xFF shl 24) or ((r * 17) shl 16) or ((g * 17) shl 8) or (b * 17)
                }
                6 -> {
                    val rgb = hex.toLongOrNull(16) ?: return null
                    (0xFF000000L or rgb).toInt()
                }
                8 -> {
                    val argb = hex.toLongOrNull(16) ?: return null
                    argb.toInt()
                }
                else -> null
            }
        }
        return null
    }

    /**
     * Parse ASS/SSA color strings like &H00FFFFFF, &HBBGGRR&, or &HAABBGGRR& into Android ARGB.
     * In ASS, the leading AA byte is transparency (00 = opaque, FF = fully transparent).
     */
    internal fun parseAssColor(raw: String): Int? {
        val trimmed = raw.trim().trim('&')
        if (trimmed.isEmpty()) return null
        val hex = when {
            trimmed.startsWith("H", ignoreCase = true) -> trimmed.substring(1)
            trimmed.startsWith("0x", ignoreCase = true) -> trimmed.substring(2)
            else -> {
                val dec = trimmed.toLongOrNull() ?: return null
                dec.toString(16).padStart(6, '0')
            }
        }.trim()
        return when (hex.length) {
            6 -> {
                val b = hex.substring(0, 2).toIntOrNull(16) ?: return null
                val g = hex.substring(2, 4).toIntOrNull(16) ?: return null
                val r = hex.substring(4, 6).toIntOrNull(16) ?: return null
                (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            8 -> {
                val assAlpha = hex.substring(0, 2).toIntOrNull(16) ?: return null
                val b = hex.substring(2, 4).toIntOrNull(16) ?: return null
                val g = hex.substring(4, 6).toIntOrNull(16) ?: return null
                val r = hex.substring(6, 8).toIntOrNull(16) ?: return null
                val androidAlpha = (255 - assAlpha).coerceIn(0, 255)
                if (androidAlpha == 0) return null
                (androidAlpha shl 24) or (r shl 16) or (g shl 8) or b
            }
            else -> null
        }
    }

    fun parseCues(rawText: String, extHint: String = ""): List<SubtitleCue> {
        val text = rawText.replace("\r\n", "\n").replace("\r", "\n").trimStart('\uFEFF')
        if (text.isBlank()) return emptyList()
        val cues = if (isAssFormat(text, extHint)) parseAss(text) else parseSrtOrVtt(text)
        return cues.sortedBy { it.startMs }
    }

    private fun parseSrtOrVtt(text: String): List<SubtitleCue> {
        val out = ArrayList<SubtitleCue>(512)
        val blocks = text.split(Regex("""\n{2,}"""))
        for (block in blocks) {
            val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            val timeIdx = lines.indexOfFirst { it.contains("-->") }
            if (timeIdx < 0) continue
            val match = timeRangeRegex.find(lines[timeIdx]) ?: continue
            val startMs = parseTimestampParts(
                match.groupValues[1],
                match.groupValues[2],
                match.groupValues[3],
                match.groupValues[4]
            )
            val endMs = parseTimestampParts(
                match.groupValues[5],
                match.groupValues[6],
                match.groupValues[7],
                match.groupValues[8]
            )
            if (endMs <= startMs) continue
            val bodyLines = lines.subList(timeIdx + 1, lines.size)
            val colorStack = ArrayDeque<Int?>()
            val sizeStack = ArrayDeque<Float?>()
            val cleanedLines = ArrayList<String>(bodyLines.size)
            val extractedColors = ArrayList<Int?>(bodyLines.size)
            val extractedSizes = ArrayList<Float?>(bodyLines.size)
            for (rawLine in bodyLines) {
                var firstVisibleColor: Int? = null
                var firstVisibleSize: Float? = null
                var hasRecordedVisible = false
                var cursor = 0
                for (tagMatch in fontTagTokenRegex.findAll(rawLine)) {
                    val before = rawLine.substring(cursor, tagMatch.range.first)
                    if (!hasRecordedVisible && cleanCaptionText(before).isNotEmpty()) {
                        firstVisibleColor = colorStack.lastOrNull()
                        firstVisibleSize = sizeStack.lastOrNull()
                        hasRecordedVisible = true
                    }
                    val isClosing = tagMatch.groupValues[1] == "/"
                    if (isClosing) {
                        if (colorStack.isNotEmpty()) colorStack.removeLast()
                        if (sizeStack.isNotEmpty()) sizeStack.removeLast()
                    } else {
                        val attrs = tagMatch.groupValues[2]
                        val colorMatch = fontColorAttrRegex.find(attrs)
                        val rawColor = colorMatch?.let {
                            it.groupValues[1].ifEmpty { it.groupValues[2].ifEmpty { it.groupValues[3] } }
                        }
                        val parsedColor = rawColor?.let { parseHtmlColor(it) }
                        colorStack.addLast(parsedColor ?: colorStack.lastOrNull())

                        val sizeMatch = fontSizeAttrRegex.find(attrs)
                        val rawSize = sizeMatch?.let {
                            it.groupValues[1].ifEmpty { it.groupValues[2].ifEmpty { it.groupValues[3] } }
                        }
                        val parsedSize = rawSize?.trim()?.removeSuffix("px")?.removeSuffix("sp")?.toFloatOrNull()
                            ?.takeIf { it > 0f }
                        sizeStack.addLast(parsedSize ?: sizeStack.lastOrNull())
                    }
                    cursor = tagMatch.range.last + 1
                }
                val after = rawLine.substring(cursor)
                if (!hasRecordedVisible && cleanCaptionText(after).isNotEmpty()) {
                    firstVisibleColor = colorStack.lastOrNull()
                    firstVisibleSize = sizeStack.lastOrNull()
                }
                val cleanedLine = cleanCaptionText(rawLine)
                if (cleanedLine.isNotEmpty()) {
                    cleanedLines.add(cleanedLine)
                    extractedColors.add(firstVisibleColor)
                    extractedSizes.add(firstVisibleSize)
                }
            }
            if (cleanedLines.isNotEmpty()) {
                val finalColors = if (extractedColors.any { it != null }) extractedColors else emptyList()
                val finalSizes = if (extractedSizes.any { it != null }) extractedSizes else emptyList()
                out.add(
                    SubtitleCue(
                        startMs = startMs,
                        endMs = endMs,
                        text = cleanedLines.joinToString("\n"),
                        lineColors = finalColors,
                        lineFontSizes = finalSizes
                    )
                )
            }
        }
        return out
    }

    private fun parseAss(text: String): List<SubtitleCue> {
        val out = ArrayList<SubtitleCue>(512)
        val styles = HashMap<String, AssStyleDef>()
        var section = ""
        var playResX: Float? = null
        var playResY: Float? = null

        // Style columns
        var styleNameCol = 0
        var styleFontSizeCol = 2
        var stylePrimaryColourCol = 3

        // Event columns
        var startCol = 1
        var endCol = 2
        var styleCol = 3
        var textCol = 9

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith(";")) continue
            if (line.startsWith("[")) {
                section = line.lowercase()
                continue
            }

            if (section == "[script info]") {
                if (line.startsWith("PlayResX:", ignoreCase = true)) {
                    line.substringAfter(':').trim().toFloatOrNull()?.takeIf { it > 0f }?.let { playResX = it }
                } else if (line.startsWith("PlayResY:", ignoreCase = true)) {
                    line.substringAfter(':').trim().toFloatOrNull()?.takeIf { it > 0f }?.let { playResY = it }
                }
                continue
            }

            if (section == "[v4+ styles]" || section == "[v4 styles]") {
                if (line.startsWith("Format:", ignoreCase = true)) {
                    val cols = line.substringAfter(':').split(',').map { it.trim().lowercase() }
                    cols.indexOf("name").takeIf { it >= 0 }?.let { styleNameCol = it }
                    cols.indexOf("fontsize").takeIf { it >= 0 }?.let { styleFontSizeCol = it }
                    cols.indexOf("primarycolour").takeIf { it >= 0 }?.let { stylePrimaryColourCol = it }
                    continue
                }
                if (line.startsWith("Style:", ignoreCase = true)) {
                    val payload = line.substringAfter(':').trimStart()
                    val parts = payload.split(',').map { it.trim() }
                    val name = parts.getOrNull(styleNameCol)?.trimStart('*')?.lowercase().orEmpty()
                    if (name.isNotEmpty()) {
                        val fs = parts.getOrNull(styleFontSizeCol)?.toFloatOrNull()?.takeIf { it > 0f }
                        val color = parts.getOrNull(stylePrimaryColourCol)?.let { parseAssColor(it) }
                        styles[name] = AssStyleDef(primaryColor = color, fontSize = fs)
                    }
                }
                continue
            }

            if (section != "[events]") continue

            if (line.startsWith("Format:", ignoreCase = true)) {
                val cols = line.substringAfter(':').split(',').map { it.trim().lowercase() }
                cols.indexOf("start").takeIf { it >= 0 }?.let { startCol = it }
                cols.indexOf("end").takeIf { it >= 0 }?.let { endCol = it }
                cols.indexOf("style").takeIf { it >= 0 }?.let { styleCol = it }
                cols.indexOf("text").takeIf { it >= 0 }?.let { textCol = it }
                continue
            }
            if (!line.startsWith("Dialogue:", ignoreCase = true)) continue
            val payload = line.substringAfter(':').trimStart()
            val parts = splitAssColumns(payload, textCol + 1)
            if (parts.size <= textCol) continue
            val startMs = parseAssTime(parts[startCol])
            val endMs = parseAssTime(parts[endCol])
            if (startMs < 0 || endMs <= startMs) continue
            val rawDialogue = parts[textCol]

            // Inspect all {...} override blocks for vector drawing & effect/positioning tags
            var hasDrawing = false
            var isEffect = false
            var rawPosX: Float? = null
            var rawPosY: Float? = null
            for (tagMatch in assTagRegex.findAll(rawDialogue)) {
                val block = tagMatch.value
                if (assDrawingTagRegex.containsMatchIn(block)) {
                    hasDrawing = true
                    break
                }
                if (!isEffect && assEffectTagRegex.containsMatchIn(block)) {
                    isEffect = true
                }
                if (rawPosX == null) {
                    assPosTagRegex.find(block)?.let { pm ->
                        val px = pm.groupValues[1].toFloatOrNull()
                        val py = pm.groupValues[2].toFloatOrNull()
                        if (px != null && py != null) {
                            rawPosX = px
                            rawPosY = py
                        }
                    }
                }
            }
            if (hasDrawing) continue

            val posXFrac: Float?
            val posYFrac: Float?
            if (rawPosX != null && rawPosY != null) {
                val effResX = playResX ?: if (rawPosX > 384f) 1280f else 384f
                val effResY = playResY ?: if (rawPosY > 288f) 720f else 288f
                posXFrac = (rawPosX / effResX).coerceIn(0.05f, 0.95f)
                posYFrac = (rawPosY / effResY).coerceIn(0.05f, 0.95f)
            } else {
                posXFrac = null
                posYFrac = null
            }

            val styleName = parts.getOrNull(styleCol)?.trimStart('*')?.lowercase().orEmpty()
            val baseStyle = styles[styleName] ?: styles["default"]
            var curColor: Int? = baseStyle?.primaryColor
            var curFontSize: Float? = baseStyle?.fontSize

            val rawSegments = assNewlineRegex.split(rawDialogue)
            val cleanedLines = ArrayList<String>(rawSegments.size)
            val extractedColors = ArrayList<Int?>(rawSegments.size)
            val extractedSizes = ArrayList<Float?>(rawSegments.size)

            for (seg in rawSegments) {
                var firstVisibleColor: Int? = null
                var firstVisibleSize: Float? = null
                var hasRecordedVisible = false
                var cursor = 0

                for (tagMatch in assTagRegex.findAll(seg)) {
                    val before = seg.substring(cursor, tagMatch.range.first).replace("""\h""", " ")
                    if (!hasRecordedVisible && cleanCaptionText(before).isNotEmpty()) {
                        firstVisibleColor = curColor
                        firstVisibleSize = curFontSize
                        hasRecordedVisible = true
                    }
                    val block = tagMatch.value
                    assResetTagRegex.find(block)?.let { rm ->
                        val resetTarget = rm.groupValues[1].trim().trimStart('*').lowercase()
                        val targetStyle = if (resetTarget.isNotEmpty()) styles[resetTarget] ?: baseStyle else baseStyle
                        curColor = targetStyle?.primaryColor
                        curFontSize = targetStyle?.fontSize
                    }
                    for (cm in assPrimaryColorTagRegex.findAll(block)) {
                        parseAssColor("&H${cm.groupValues[1]}&")?.let { curColor = it }
                    }
                    for (fm in assFontSizeTagRegex.findAll(block)) {
                        fm.groupValues[1].toFloatOrNull()?.takeIf { it > 0f }?.let { curFontSize = it }
                    }
                    cursor = tagMatch.range.last + 1
                }

                val after = seg.substring(cursor).replace("""\h""", " ")
                if (!hasRecordedVisible && cleanCaptionText(after).isNotEmpty()) {
                    firstVisibleColor = curColor
                    firstVisibleSize = curFontSize
                }

                val cleanedLine = cleanCaptionText(seg.replace("""\h""", " "))
                if (cleanedLine.isNotEmpty()) {
                    cleanedLines.add(cleanedLine)
                    extractedColors.add(firstVisibleColor)
                    extractedSizes.add(firstVisibleSize)
                }
            }

            if (cleanedLines.isNotEmpty()) {
                val finalColors = if (extractedColors.any { it != null }) extractedColors else emptyList()
                val finalSizes = if (extractedSizes.any { it != null }) extractedSizes else emptyList()
                out.add(
                    SubtitleCue(
                        startMs = startMs,
                        endMs = endMs,
                        text = cleanedLines.joinToString("\n"),
                        lineColors = finalColors,
                        lineFontSizes = finalSizes,
                        isEffectCue = isEffect,
                        posXFrac = posXFrac,
                        posYFrac = posYFrac
                    )
                )
            }
        }
        return out
    }

    private fun splitAssColumns(payload: String, count: Int): List<String> {
        val result = ArrayList<String>(count)
        var start = 0
        var commas = 0
        for (i in payload.indices) {
            if (payload[i] == ',' && commas < count - 1) {
                result.add(payload.substring(start, i).trim())
                start = i + 1
                commas++
            }
        }
        result.add(payload.substring(start))
        return result
    }

    private fun parseAssTime(value: String): Long {
        val m = Regex("""(\d+):(\d{1,2}):(\d{1,2})[.,](\d{1,3})""").find(value.trim()) ?: return -1L
        val h = m.groupValues[1].toLongOrNull() ?: 0L
        val min = m.groupValues[2].toLongOrNull() ?: 0L
        val sec = m.groupValues[3].toLongOrNull() ?: 0L
        val frac = m.groupValues[4]
        val ms = when (frac.length) {
            1 -> (frac.toLongOrNull() ?: 0L) * 100L
            2 -> (frac.toLongOrNull() ?: 0L) * 10L
            else -> frac.take(3).toLongOrNull() ?: 0L
        }
        return ((h * 3600L + min * 60L + sec) * 1000L) + ms
    }

    private fun parseTimestampParts(hPart: String, mPart: String, sPart: String, msPart: String): Long {
        val h = hPart.trimEnd(':').toLongOrNull() ?: 0L
        val m = mPart.toLongOrNull() ?: 0L
        val s = sPart.toLongOrNull() ?: 0L
        val ms = msPart.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
        return ((h * 3600L + m * 60L + s) * 1000L) + ms
    }

    private fun cleanCaptionText(raw: String): String {
        val noAss = assTagRegex.replace(raw, "")
        val noHtml = htmlTagRegex.replace(noAss, "")
        return noHtml
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    /**
     * Find all active cues at [positionMs] adjusted by [offsetMs].
     * Positive offset delays subtitle (appears later); negative makes it appear earlier.
     */
    fun activeCuesAt(cues: List<SubtitleCue>, positionMs: Long, offsetMs: Long = 0L): List<SubtitleCue> {
        if (cues.isEmpty()) return emptyList()
        val target = positionMs - offsetMs
        // Binary search to locate nearby start index
        var lo = 0
        var hi = cues.lastIndex
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (cues[mid].startMs <= target) lo = mid + 1 else hi = mid - 1
        }
        val anchor = (lo - 1).coerceAtLeast(0)
        // Scan backwards up to 16 cues to catch overlapping bilingual/dialogue lines
        val active = ArrayList<SubtitleCue>(4)
        val seenTexts = HashSet<String>(4)
        val scanStart = (anchor - 16).coerceAtLeast(0)
        for (i in scanStart..anchor) {
            val c = cues[i]
            if (target in c.startMs..c.endMs) {
                if (seenTexts.add(c.text)) active.add(c)
            }
        }
        return active
    }

    fun activeTextAt(cues: List<SubtitleCue>, positionMs: Long, offsetMs: Long = 0L): String =
        activeCuesAt(cues, positionMs, offsetMs).joinToString("\n") { it.text }
}
