package com.quarkbox.app.player

import java.util.Locale

/**
 * Thread-safe sliding-window throughput meter (default 5 seconds).
 *
 * Uses fixed 100ms buckets to keep memory bounded and O(1) per sample.
 * When the window has been active for less than [windowMs], divides by the
 * actual elapsed time (clamped to [minElapsedMs] to avoid single-packet spikes).
 */
class RollingRateMeter(
    private val windowMs: Long = DEFAULT_WINDOW_MS,
    private val bucketMs: Long = 100L,
    private val minElapsedMs: Long = 200L
) {
    private val bucketCount = ((windowMs / bucketMs).toInt() + 2).coerceAtLeast(4)
    private val bucketStartMs = LongArray(bucketCount) { -1L }
    private val bucketBytes = LongArray(bucketCount)
    private val lock = Any()

    private var startedAtMs: Long = -1L
    private var lastSampleAtMs: Long = -1L

    fun record(bytes: Long, nowMs: Long = System.currentTimeMillis()) {
        if (bytes <= 0L) return
        synchronized(lock) {
            if (startedAtMs < 0L || (lastSampleAtMs >= 0L && nowMs < lastSampleAtMs)) {
                clearLocked()
                startedAtMs = nowMs
            }
            val slotMs = (nowMs / bucketMs) * bucketMs
            val idx = ((slotMs / bucketMs) % bucketCount).toInt().let { if (it < 0) it + bucketCount else it }
            if (bucketStartMs[idx] != slotMs) {
                bucketStartMs[idx] = slotMs
                bucketBytes[idx] = bytes
            } else {
                bucketBytes[idx] += bytes
            }
            lastSampleAtMs = nowMs
        }
    }

    fun bytesPerSec(nowMs: Long = System.currentTimeMillis()): Double = synchronized(lock) {
        if (startedAtMs < 0L) return 0.0
        val cutoff = nowMs - windowMs
        var total = 0L
        for (i in 0 until bucketCount) {
            val ts = bucketStartMs[i]
            if (ts < 0L) continue
            if (ts < cutoff) {
                bucketStartMs[i] = -1L
                bucketBytes[i] = 0L
            } else {
                total += bucketBytes[i]
            }
        }
        if (total <= 0L) return 0.0
        val elapsedMs = (nowMs - startedAtMs).coerceIn(minElapsedMs, windowMs)
        return (total * 1000.0) / elapsedMs.toDouble()
    }

    fun mbps(nowMs: Long = System.currentTimeMillis()): Double =
        bytesPerSec(nowMs) * 8.0 / 1_000_000.0

    fun reset() {
        synchronized(lock) { clearLocked() }
    }

    private fun clearLocked() {
        for (i in 0 until bucketCount) {
            bucketStartMs[i] = -1L
            bucketBytes[i] = 0L
        }
        startedAtMs = -1L
        lastSampleAtMs = -1L
    }

    companion object {
        const val DEFAULT_WINDOW_MS = 5_000L

        fun formatMbps(mbps: Double): String =
            String.format(Locale.US, "%.1f Mbps", mbps.coerceAtLeast(0.0))

        fun formatBpsAsMbps(bps: Long): String =
            formatMbps(bps.coerceAtLeast(0L) / 1_000_000.0)
    }
}
