package com.quarkbox.app

import com.quarkbox.app.player.RollingRateMeter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RollingRateMeterTest {

    @Test
    fun partialWindow_usesActualElapsedDuration() {
        val meter = RollingRateMeter(windowMs = 5_000L, bucketMs = 100L, minElapsedMs = 200L)
        // Start at t=1000, push 1 MB over 1 second (1_000_000 bytes -> 8.0 Mbps)
        meter.record(500_000L, nowMs = 1_000L)
        meter.record(500_000L, nowMs = 1_500L)
        val mbps = meter.mbps(nowMs = 2_000L)
        assertEquals(8.0, mbps, 0.05)
    }

    @Test
    fun fullSlidingWindow_evictsSamplesOlderThanFiveSeconds() {
        val meter = RollingRateMeter(windowMs = 5_000L, bucketMs = 100L, minElapsedMs = 200L)
        // Burst at t=0 (10 MB)
        meter.record(10_000_000L, nowMs = 0L)
        // Steady 1 MB/s from t=1000..6000 (total 5 MB inside [1000..6000])
        for (sec in 1..5) {
            meter.record(1_000_000L, nowMs = sec * 1_000L + 100L)
        }
        // At t=6000, t=0 bucket is evicted; 5_000_000 bytes / 5s = 8.0 Mbps
        val mbps = meter.mbps(nowMs = 6_000L)
        assertEquals(8.0, mbps, 0.05)
    }

    @Test
    fun idleAfterWindow_decaysToZero() {
        val meter = RollingRateMeter(windowMs = 5_000L)
        meter.record(2_000_000L, nowMs = 1_000L)
        assertTrue(meter.mbps(nowMs = 2_000L) > 0.0)
        assertEquals(0.0, meter.mbps(nowMs = 7_000L), 0.001)
    }

    @Test
    fun reset_clearsAllState() {
        val meter = RollingRateMeter(windowMs = 5_000L)
        meter.record(5_000_000L, nowMs = 1_000L)
        assertTrue(meter.mbps(nowMs = 2_000L) > 0.0)
        meter.reset()
        assertEquals(0.0, meter.mbps(nowMs = 2_100L), 0.001)
    }

    @Test
    fun formatting_keepsOneDecimalMbps() {
        assertEquals("48.6 Mbps", RollingRateMeter.formatMbps(48.56))
        assertEquals("40.0 Mbps", RollingRateMeter.formatBpsAsMbps(40_000_000L))
    }
}
