package com.quarkbox.app.player

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.quarkbox.app.data.PlayerPrefs
import com.quarkbox.app.data.SubtitleCue
import com.quarkbox.app.data.SubtitleDecoder
import kotlin.math.ceil
import kotlin.math.roundToInt

data class SubtitleLineInput(
    val text: String,
    val color: Int? = null,
    val fontSizeHint: Float? = null,
    val isEffect: Boolean = false,
    val cueIndex: Int = -1,
    val startMs: Long = -1L,
    val endMs: Long = -1L,
    val posXFrac: Float? = null,
    val posYFrac: Float? = null
)

data class StyledSubtitleLine(
    val text: String,
    val sizePx: Int,
    val color: Int,
    val posXFrac: Float? = null,
    val posYFrac: Float? = null
)

/**
 * Pure-Kotlin detection/transform helpers + Android Spannable builder for
 * 「英中字幕」 & bilingual independent coloring:
 * - Toggle OFF: preserves original line order and original relative line font-size ratios scaled to user size.
 * - Toggle ON: English line above at 1.0x user font size, Chinese line below at 0.75x (normal dialogues only).
 * - Colors: completely independent of the EN-ZH toggle; 5 presets (original | white | yellow #FFBF00 | cyan | gray).
 * - Effect cues (\pos, \move, \k, etc.): never rearranged or merged, preserved as-is without dropping text.
 */
object BilingualSubtitleHelper {

    const val ZH_SIZE_SCALE = 0.75f
    const val MIN_PROPORTIONAL_SCALE = 0.45f

    const val COLOR_WHITE_INT = 0xFFFFFFFF.toInt()
    const val COLOR_YELLOW_INT = 0xFFFFBF00.toInt()
    const val COLOR_CYAN_INT = 0xFFB8E8FF.toInt()
    const val COLOR_GRAY_INT = 0xFFD4D8E0.toInt()

    fun presetColorInt(colorId: String): Int? = when (PlayerPrefs.normalizeSubtitleColor(colorId)) {
        PlayerPrefs.SUBTITLE_COLOR_ORIGINAL -> null
        "white" -> COLOR_WHITE_INT
        "yellow" -> COLOR_YELLOW_INT
        "cyan" -> COLOR_CYAN_INT
        "gray" -> COLOR_GRAY_INT
        else -> null
    }

    /**
     * Resolve final ARGB color for a subtitle line:
     * - "original": keep embedded subtitle color if present, otherwise fallback to white.
     * - Concrete color preset: force-override any embedded subtitle color tag.
     */
    fun resolveLineColor(colorId: String, sourceColor: Int?): Int =
        presetColorInt(colorId) ?: sourceColor ?: COLOR_WHITE_INT

    fun containsHanzi(text: String): Boolean {
        for (c in text) {
            if (c in '\u4E00'..'\u9FFF' || c in '\u3400'..'\u4DBF' || c in '\uF900'..'\uFAFF') {
                return true
            }
        }
        return false
    }

    fun containsLatinLetter(text: String): Boolean {
        for (c in text) {
            if (c in 'A'..'Z' || c in 'a'..'z') return true
        }
        return false
    }

    fun isPureEnglishLine(text: String): Boolean = !containsHanzi(text) && containsLatinLetter(text)

    fun isBilingualLines(lines: List<SubtitleLineInput>): Boolean {
        val clean = lines.filter { !it.isEffect }.mapNotNull { it.text.trim().takeIf(String::isNotEmpty) }
        if (clean.size < 2) return false
        val hasZh = clean.any { containsHanzi(it) }
        val hasEn = clean.any { isPureEnglishLine(it) }
        return hasZh && hasEn
    }

    fun isBilingualCue(text: String): Boolean {
        val lines = text.lines().map { SubtitleLineInput(it) }
        return isBilingualLines(lines)
    }

    /**
     * Track-level bilingual detection supporting SRT/VTT/ASS:
     * 1. Single normal cue containing both Chinese and English lines (\N / \n).
     * 2. Two normal cues with completely overlapping timestamps (exact same startMs & endMs),
     *    where one cue contains Chinese and the other is pure English.
     * Effect cues (\pos, \move, \k, etc.) are excluded from bilingual detection.
     */
    fun isBilingualTrack(cues: List<SubtitleCue>, isAss: Boolean = false): Boolean {
        if (cues.isEmpty()) return false
        val scanLimit = minOf(cues.size, 2000)
        var bilingualCount = 0
        var i = 0
        while (i < scanLimit) {
            val c = cues[i]
            if (c.isEffectCue) {
                i++
                continue
            }
            if (isBilingualCue(c.text)) {
                bilingualCount++
                if (bilingualCount >= 2) return true
                i++
                continue
            }
            // Check split-Dialogue bilingual pair with exact same timestamp
            var j = i + 1
            val sameTsGroup = ArrayList<SubtitleCue>(2).apply { add(c) }
            while (j < scanLimit && cues[j].startMs == c.startMs) {
                if (!cues[j].isEffectCue && cues[j].endMs == c.endMs) {
                    sameTsGroup.add(cues[j])
                }
                j++
            }
            if (sameTsGroup.size == 2) {
                val a = sameTsGroup[0].text.trim()
                val b = sameTsGroup[1].text.trim()
                val pairBilingual = (containsHanzi(a) && isPureEnglishLine(b)) ||
                    (containsHanzi(b) && isPureEnglishLine(a))
                if (pairBilingual) {
                    bilingualCount++
                    if (bilingualCount >= 2) return true
                }
                i = j
            } else {
                i++
            }
        }
        return cues.size <= 5 && bilingualCount >= 1
    }

    fun isAssMimeType(mime: String?): Boolean {
        val m = mime?.trim()?.lowercase().orEmpty()
        return m == "text/x-ssa" || m == "text/ass" || m == "text ass" || m == "application/x-ssa"
    }

    fun isBitmapMimeType(mime: String?): Boolean {
        val m = mime?.trim()?.lowercase().orEmpty()
        return m == "application/pgs" || m == "application/x-pgs" ||
            m == "application/vobsub" || m == "application/dvbsubs"
    }

    fun toStrokeColor(fillArgb: Int): Int {
        val fillAlpha = (fillArgb ushr 24) and 0xFF
        val strokeAlpha = (fillAlpha * 0.92f).roundToInt().coerceIn(0, 255)
        return strokeAlpha shl 24
    }

    fun extractCueLines(cues: List<SubtitleCue>): List<SubtitleLineInput> {
        if (cues.isEmpty()) return emptyList()
        val out = ArrayList<SubtitleLineInput>(4)
        cues.forEachIndexed { cueIdx, cue ->
            val rawLines = cue.text.lines()
            for (i in rawLines.indices) {
                val trimmed = rawLines[i].trim()
                if (trimmed.isNotEmpty()) {
                    out.add(
                        SubtitleLineInput(
                            text = trimmed,
                            color = cue.lineColors.getOrNull(i),
                            fontSizeHint = cue.lineFontSizes.getOrNull(i),
                            isEffect = cue.isEffectCue,
                            cueIndex = cueIdx,
                            startMs = cue.startMs,
                            endMs = cue.endMs,
                            posXFrac = cue.posXFrac,
                            posYFrac = cue.posYFrac
                        )
                    )
                }
            }
        }
        return out
    }

    /**
     * Check whether a set of normal (non-effect) lines forms a safe bilingual group:
     * - Single cue (all lines share cueIndex, or cueIndex < 0 for embedded cues) with both ZH & pure-EN lines; OR
     * - Exactly two separate cues with completely overlapping timestamps (exact same startMs & endMs),
     *   where one cue contains Chinese and the other is pure English.
     * Any other multi-cue combination returns false (fallback to original order without dropping lines).
     */
    fun canTreatNormalLinesAsBilingual(normalLines: List<SubtitleLineInput>): Boolean {
        if (normalLines.size < 2) return false
        val byCue = normalLines.groupBy { it.cueIndex }
        if (byCue.size == 1) {
            return isBilingualLines(normalLines)
        }
        if (byCue.size == 2) {
            val groups = byCue.values.toList()
            val g0 = groups[0]
            val g1 = groups[1]
            val ts0Start = g0.first().startMs
            val ts0End = g0.first().endMs
            val ts1Start = g1.first().startMs
            val ts1End = g1.first().endMs
            val exactOverlap = (ts0Start >= 0L && ts0Start == ts1Start && ts0End == ts1End) ||
                (ts0Start < 0L && ts1Start < 0L) // Embedded Media3 cues delivered simultaneously in one CueGroup
            if (!exactOverlap) return false

            val text0 = g0.joinToString(" ") { it.text }
            val text1 = g1.joinToString(" ") { it.text }
            val g0Zh = containsHanzi(text0)
            val g1Zh = containsHanzi(text1)
            val g0PureEn = isPureEnglishLine(text0)
            val g1PureEn = isPureEnglishLine(text1)
            return (g0Zh && g1PureEn) || (g1Zh && g0PureEn)
        }
        return false
    }

    private fun computeProportionalSizes(lines: List<SubtitleLineInput>, baseSizePx: Int): List<Int> {
        val base = baseSizePx.coerceAtLeast(1)
        val validHints = lines.mapNotNull { it.fontSizeHint?.takeIf { s -> s > 0f } }
        val maxHint = validHints.maxOrNull()
        val minHint = validHints.minOrNull()
        val hasDistinctHints = maxHint != null && minHint != null && (maxHint - minHint) > 0.01f
        if (!hasDistinctHints || maxHint == null) {
            return List(lines.size) { base }
        }
        return lines.map { line ->
            val h = line.fontSizeHint?.takeIf { it > 0f }
            val ratio = if (h != null) (h / maxHint).coerceIn(MIN_PROPORTIONAL_SCALE, 1.0f) else 1.0f
            (base * ratio).roundToInt().coerceAtLeast(1)
        }
    }

    /**
     * Format active subtitle lines into final [StyledSubtitleLine] entries.
     * - [bilingualEnZh] controls BOTH line order (EN top / ZH bottom) AND sizing (1.0x EN / 0.75x ZH).
     *   When false, keeps original order and scales original line size ratios proportionally to [baseSizePx].
     * - [bilingualZhColorId] / [bilingualEnColorId] are completely independent of [bilingualEnZh] and apply
     *   whenever normal lines form a valid bilingual dialogue.
     * - Effect lines ([SubtitleLineInput.isEffect]) are never rearranged or shrunk; they render as-is.
     */
    fun formatLines(
        lines: List<SubtitleLineInput>,
        baseSizePx: Int,
        defaultColorId: String,
        bilingualEnZh: Boolean,
        bilingualZhColorId: String = defaultColorId,
        bilingualEnColorId: String = defaultColorId
    ): List<StyledSubtitleLine> {
        val clean = lines.mapNotNull { input ->
            val t = input.text.trim()
            if (t.isEmpty()) null else input.copy(text = t)
        }
        if (clean.isEmpty()) return emptyList()

        val base = baseSizePx.coerceAtLeast(1)
        val effectLines = clean.filter { it.isEffect }
        val normalLines = clean.filter { !it.isEffect }

        val styledEffects = if (effectLines.isNotEmpty()) {
            val effectSizes = computeProportionalSizes(effectLines, base)
            effectLines.mapIndexed { idx, line ->
                StyledSubtitleLine(
                    text = line.text,
                    sizePx = effectSizes[idx],
                    color = resolveLineColor(defaultColorId, line.color),
                    posXFrac = line.posXFrac,
                    posYFrac = line.posYFrac
                )
            }
        } else emptyList()

        if (normalLines.isEmpty()) return styledEffects

        val isNormalBilingual = canTreatNormalLinesAsBilingual(normalLines)
        if (!isNormalBilingual) {
            val normalSizes = computeProportionalSizes(normalLines, base)
            val styledNormal = normalLines.mapIndexed { idx, line ->
                StyledSubtitleLine(
                    text = line.text,
                    sizePx = normalSizes[idx],
                    color = resolveLineColor(defaultColorId, line.color)
                )
            }
            return if (styledEffects.isEmpty()) styledNormal else styledEffects + styledNormal
        }

        val styledNormal = if (bilingualEnZh) {
            val enLines = normalLines.filter { !containsHanzi(it.text) }
            val zhLines = normalLines.filter { containsHanzi(it.text) }
            val zhSize = (base * ZH_SIZE_SCALE).roundToInt().coerceAtLeast(1)
            enLines.map {
                StyledSubtitleLine(
                    text = it.text,
                    sizePx = base,
                    color = resolveLineColor(bilingualEnColorId, it.color)
                )
            } + zhLines.map {
                StyledSubtitleLine(
                    text = it.text,
                    sizePx = zhSize,
                    color = resolveLineColor(bilingualZhColorId, it.color)
                )
            }
        } else {
            val normalSizes = computeProportionalSizes(normalLines, base)
            normalLines.mapIndexed { idx, line ->
                val isZh = containsHanzi(line.text)
                val targetColorId = if (isZh) bilingualZhColorId else bilingualEnColorId
                StyledSubtitleLine(
                    text = line.text,
                    sizePx = normalSizes[idx],
                    color = resolveLineColor(targetColorId, line.color)
                )
            }
        }

        return if (styledEffects.isEmpty()) styledNormal else styledEffects + styledNormal
    }

    fun extractLinesFromCharSequence(
        cs: CharSequence,
        isEffect: Boolean = false,
        cueIndex: Int = -1,
        fallbackFontSize: Float? = null,
        posXFrac: Float? = null,
        posYFrac: Float? = null
    ): List<SubtitleLineInput> {
        if (cs.isEmpty()) return emptyList()
        val spanned = cs as? Spanned
        val out = ArrayList<SubtitleLineInput>(4)
        var lineStart = 0
        val len = cs.length
        while (lineStart <= len) {
            var lineEnd = lineStart
            while (lineEnd < len && cs[lineEnd] != '\n') lineEnd++

            var segStart = lineStart
            var segEnd = lineEnd
            while (segStart < segEnd && cs[segStart].isWhitespace()) segStart++
            while (segEnd > segStart && cs[segEnd - 1].isWhitespace()) segEnd--

            if (segEnd > segStart) {
                val rawText = cs.subSequence(segStart, segEnd).toString()
                val repaired = SubtitleDecoder.repairLatin1Mojibake(rawText)
                val color = spanned?.getSpans(segStart, segEnd, ForegroundColorSpan::class.java)
                    ?.firstOrNull()?.foregroundColor
                val absSize = spanned?.getSpans(segStart, segEnd, AbsoluteSizeSpan::class.java)
                    ?.firstOrNull()?.size?.toFloat()?.takeIf { it > 0f }
                val relSize = spanned?.getSpans(segStart, segEnd, RelativeSizeSpan::class.java)
                    ?.firstOrNull()?.sizeChange?.takeIf { it > 0f }
                val sizeHint = absSize ?: relSize ?: fallbackFontSize
                out.add(
                    SubtitleLineInput(
                        text = repaired,
                        color = color,
                        fontSizeHint = sizeHint,
                        isEffect = isEffect,
                        cueIndex = cueIndex,
                        posXFrac = posXFrac,
                        posYFrac = posYFrac
                    )
                )
            }
            lineStart = lineEnd + 1
        }
        return out
    }

    fun buildSpannable(
        styledLines: List<StyledSubtitleLine>,
        forStroke: Boolean = false
    ): SpannableStringBuilder {
        val sb = SpannableStringBuilder()
        styledLines.forEachIndexed { idx, line ->
            if (idx > 0) sb.append('\n')
            val start = sb.length
            sb.append(line.text)
            val end = sb.length
            sb.setSpan(AbsoluteSizeSpan(line.sizePx, false), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val spanColor = if (forStroke) toStrokeColor(line.color) else line.color
            sb.setSpan(ForegroundColorSpan(spanColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return sb
    }
}

/**
 * Dual-pass outlined TextView host that renders SpannableStringBuilder captions
 * (AbsoluteSizeSpan + ForegroundColorSpan) with crisp stroke + shadow on a transparent background.
 */
class OutlinedSpannableSubtitleView(context: Context) : FrameLayout(context) {

    private val strokeView = TextView(context).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setBackgroundColor(Color.TRANSPARENT)
        includeFontPadding = false
        setLineSpacing(0f, 1.24f)
        paint.style = Paint.Style.STROKE
        paint.strokeJoin = Paint.Join.ROUND
        setShadowLayer(8f, 0f, 2.5f, 0xD9000000.toInt())
        layoutParams = LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_HORIZONTAL
        )
    }

    private val fillView = TextView(context).apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setBackgroundColor(Color.TRANSPARENT)
        includeFontPadding = false
        setLineSpacing(0f, 1.24f)
        paint.style = Paint.Style.FILL
        setShadowLayer(3f, 0f, 1.5f, 0x8C000000.toInt())
        layoutParams = LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_HORIZONTAL
        )
    }

    private var lastLines: List<StyledSubtitleLine> = emptyList()
    private var lastBaseSizePx: Float = -1f
    private var lastStrokeWidthPx: Float = -1f
    private var lastTypeface: Typeface? = null

    init {
        setBackgroundColor(Color.TRANSPARENT)
        clipChildren = false
        clipToPadding = false
        addView(strokeView)
        addView(fillView)
    }

    fun render(
        styledLines: List<StyledSubtitleLine>,
        baseSizePx: Float,
        strokeWidthPx: Float,
        typeface: Typeface
    ) {
        if (styledLines == lastLines &&
            baseSizePx == lastBaseSizePx &&
            strokeWidthPx == lastStrokeWidthPx &&
            typeface === lastTypeface
        ) {
            return
        }
        lastLines = styledLines
        lastBaseSizePx = baseSizePx
        lastStrokeWidthPx = strokeWidthPx
        lastTypeface = typeface

        val pad = ceil(strokeWidthPx + 8f).toInt().coerceAtLeast(8)
        strokeView.setPadding(pad, pad, pad, pad)
        fillView.setPadding(pad, pad, pad, pad)

        strokeView.typeface = typeface
        fillView.typeface = typeface
        strokeView.setTextSize(TypedValue.COMPLEX_UNIT_PX, baseSizePx)
        fillView.setTextSize(TypedValue.COMPLEX_UNIT_PX, baseSizePx)
        strokeView.paint.strokeWidth = strokeWidthPx

        strokeView.setText(
            BilingualSubtitleHelper.buildSpannable(styledLines, forStroke = true),
            TextView.BufferType.SPANNABLE
        )
        fillView.setText(
            BilingualSubtitleHelper.buildSpannable(styledLines, forStroke = false),
            TextView.BufferType.SPANNABLE
        )
    }
}
