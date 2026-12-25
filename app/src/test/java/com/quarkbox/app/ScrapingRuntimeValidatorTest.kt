package com.quarkbox.app

import com.quarkbox.app.data.MediaFile
import com.quarkbox.app.data.RuntimeValidationOutcome
import com.quarkbox.app.data.ScrapingRuntimeValidator
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrapingRuntimeValidatorTest {

    @Test
    fun sameYearLargeRuntimeDiff_blocksAutoBind_viewFromTheTopVsShortFilm() {
        // 真实案例：《空中情缘》(View from the Top, 2003, 约 87 分钟) vs Good Luck Jeffrey Brown (2003, 46 分钟)
        val actualMs = 87L * 60_000L
        val res = ScrapingRuntimeValidator.evaluate(
            actualDurationMs = actualMs,
            candidateRuntimeMinutes = 46,
            isManual = false
        )
        assertFalse("Expected mismatch to block auto-bind: ${res.summary}", res.allowed)
        assertEquals(RuntimeValidationOutcome.REJECTED_MISMATCH, res.outcome)
        assertTrue((res.absDiffMinutes ?: 0.0) > 15.0)
        assertTrue((res.relativeDiff ?: 0.0) > 0.25)
    }

    @Test
    fun similarRuntime_allowsAutoBind() {
        val actualMs = 87L * 60_000L

        val exact = ScrapingRuntimeValidator.evaluate(actualMs, 87, isManual = false)
        assertTrue(exact.allowed)
        assertEquals(RuntimeValidationOutcome.ALLOWED_MATCHED, exact.outcome)

        val close = ScrapingRuntimeValidator.evaluate(actualMs, 95, isManual = false)
        assertTrue(close.allowed)
        assertEquals(RuntimeValidationOutcome.ALLOWED_MATCHED, close.outcome)

        // 绝对差 > 15 分钟（20 分钟）但相对差 <= 25%（16.7%）-> 正常绑（如加长版/导演剪辑版）
        val extendedCut = ScrapingRuntimeValidator.evaluate(120L * 60_000L, 140, isManual = false)
        assertTrue(extendedCut.allowed)
        assertEquals(RuntimeValidationOutcome.ALLOWED_MATCHED, extendedCut.outcome)

        // 相对差 > 25%（40%）但绝对差 <= 15 分钟（12 分钟）-> 正常绑（短片/剧集小幅差异不误拦）
        val shortDiff = ScrapingRuntimeValidator.evaluate(30L * 60_000L, 42, isManual = false)
        assertTrue(shortDiff.allowed)
        assertEquals(RuntimeValidationOutcome.ALLOWED_MATCHED, shortDiff.outcome)

        // 两者同时超过阈值（绝对差 26 分钟 > 15 且相对差 26% > 25%）-> 不自动绑
        val bothExceeded = ScrapingRuntimeValidator.evaluate(100L * 60_000L, 126, isManual = false)
        assertFalse(bothExceeded.allowed)
        assertEquals(RuntimeValidationOutcome.REJECTED_MISMATCH, bothExceeded.outcome)
    }

    @Test
    fun unknownFileDuration_allowsAutoBindAndMarksForLogging() {
        val zero = ScrapingRuntimeValidator.evaluate(0L, 46, isManual = false)
        assertTrue(zero.allowed)
        assertEquals(RuntimeValidationOutcome.ALLOWED_FILE_DURATION_UNKNOWN, zero.outcome)
        assertTrue(zero.summary.contains("未知"))

        val negative = ScrapingRuntimeValidator.evaluate(-1000L, 87, isManual = false)
        assertTrue(negative.allowed)
        assertEquals(RuntimeValidationOutcome.ALLOWED_FILE_DURATION_UNKNOWN, negative.outcome)
    }

    @Test
    fun unknownCandidateDuration_allowsAutoBind() {
        val nullCand = ScrapingRuntimeValidator.evaluate(87L * 60_000L, null, isManual = false)
        assertTrue(nullCand.allowed)
        assertEquals(RuntimeValidationOutcome.ALLOWED_CANDIDATE_DURATION_UNKNOWN, nullCand.outcome)

        val zeroCand = ScrapingRuntimeValidator.evaluate(87L * 60_000L, 0, isManual = false)
        assertTrue(zeroCand.allowed)
        assertEquals(RuntimeValidationOutcome.ALLOWED_CANDIDATE_DURATION_UNKNOWN, zeroCand.outcome)
    }

    @Test
    fun manualIdentification_bypassesRuntimeGuard() {
        val res = ScrapingRuntimeValidator.evaluate(
            actualDurationMs = 87L * 60_000L,
            candidateRuntimeMinutes = 46,
            isManual = true
        )
        assertTrue(res.allowed)
        assertEquals(RuntimeValidationOutcome.ALLOWED_MANUAL, res.outcome)
    }

    @Test
    fun parseCandidateDurationMinutes_handlesMultipleFormats() {
        assertEquals(46, ScrapingRuntimeValidator.parseCandidateDurationMinutes(listOf("46分钟")))
        assertEquals(87, ScrapingRuntimeValidator.parseCandidateDurationMinutes(listOf("87 分钟(美国)")))
        assertEquals(87, ScrapingRuntimeValidator.parseCandidateDurationMinutes(listOf("1小时27分钟")))
        assertEquals(87, ScrapingRuntimeValidator.parseCandidateDurationMinutes(listOf("1h 27m")))
        assertEquals(87, ScrapingRuntimeValidator.parseCandidateDurationMinutes(listOf("87 min")))
        assertEquals(92, ScrapingRuntimeValidator.parseCandidateDurationMinutes(listOf("未知", "92")))
        assertNull(ScrapingRuntimeValidator.parseCandidateDurationMinutes(listOf("", "N/A")))
    }

    @Test
    fun cloudDurationExtractionAndMediaFilePersistence() {
        assertEquals(5_220_000L, ScrapingRuntimeValidator.extractQuarkListDurationMs(JSONObject("""{"duration": 5220}""")))
        assertEquals(5_220_000L, ScrapingRuntimeValidator.extractQuarkListDurationMs(JSONObject("""{"video_info": {"duration": 5220.0}}""")))
        assertEquals(5_220_000L, ScrapingRuntimeValidator.extractQuarkListDurationMs(JSONObject("""{"duration": 5220000}""")))
        assertEquals(0L, ScrapingRuntimeValidator.extractQuarkListDurationMs(JSONObject("""{"file_name": "test.mkv"}""")))
        assertEquals(5_220_000L, ScrapingRuntimeValidator.extract115ListDurationMs(JSONObject("""{"play_long": 5220}""")))
        assertEquals(0L, ScrapingRuntimeValidator.extract115ListDurationMs(JSONObject("""{"play_long": -1}""")))

        val mf = MediaFile(fid = "f1", name = "View.from.the.Top.2003.mkv", durationMs = 5_220_000L)
        val restored = MediaFile.fromJson(mf.toJson())
        assertEquals(5_220_000L, restored.durationMs)
    }
}
