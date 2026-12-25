package com.quarkbox.app.player

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator

/**
 * Memory-adaptive ExoPlayer buffering policy for high-bitrate 4K / Remux streams.
 *
 * Keeps startup virtually instant (500ms initial / 3000ms after rebuffer) while
 * continuously pre-buffering ahead up to 60–120s in the background, bounded safely
 * by a heap-proportional byte ceiling (`prioritizeTimeOverSizeThresholds = false`)
 * so low-RAM TV boxes will not hit OOM on 80–100 Mbps streams.
 */
object PlayerBufferConfig {
    private const val MIB = 1024L * 1024L
    private const val MIN_TARGET_BYTES = 64L * MIB
    private const val MAX_TARGET_BYTES = 256L * MIB
    private const val FALLBACK_TARGET_BYTES = 96L * MIB

    const val BUFFER_FOR_PLAYBACK_MS = 500
    const val BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 3_000
    const val BACK_BUFFER_DURATION_MS = 15_000
    const val ALLOCATOR_SEGMENT_BYTES = 128 * 1024

    data class PlayerBufferPolicy(
        val minBufferMs: Int,
        val maxBufferMs: Int,
        val bufferForPlaybackMs: Int,
        val bufferForPlaybackAfterRebufferMs: Int,
        val backBufferDurationMs: Int,
        val targetBufferBytes: Int,
        val allocatorSegmentBytes: Int
    )

    fun computeBufferPolicy(maxHeapBytes: Long = Runtime.getRuntime().maxMemory()): PlayerBufferPolicy {
        val rawTarget = if (maxHeapBytes <= 0L) {
            FALLBACK_TARGET_BYTES
        } else {
            val scaled = (maxHeapBytes * 38L) / 100L
            val clamped = scaled.coerceIn(MIN_TARGET_BYTES, MAX_TARGET_BYTES)
            minOf(clamped, (maxHeapBytes / 2L).coerceAtLeast(MIB))
        }
        val targetMiB = (rawTarget / MIB).coerceAtLeast(16L)
        val targetBytes = (targetMiB * MIB).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

        val (minBufferMs, maxBufferMs) = when {
            targetBytes >= (160L * MIB).toInt() -> 60_000 to 120_000
            targetBytes >= (96L * MIB).toInt() -> 45_000 to 90_000
            else -> 30_000 to 60_000
        }

        return PlayerBufferPolicy(
            minBufferMs = minBufferMs,
            maxBufferMs = maxBufferMs,
            bufferForPlaybackMs = BUFFER_FOR_PLAYBACK_MS,
            bufferForPlaybackAfterRebufferMs = BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
            backBufferDurationMs = BACK_BUFFER_DURATION_MS,
            targetBufferBytes = targetBytes,
            allocatorSegmentBytes = ALLOCATOR_SEGMENT_BYTES
        )
    }

    @OptIn(UnstableApi::class)
    fun buildLoadControl(policy: PlayerBufferPolicy = computeBufferPolicy()): DefaultLoadControl {
        val allocator = DefaultAllocator(true, policy.allocatorSegmentBytes)
        return DefaultLoadControl.Builder()
            .setAllocator(allocator)
            .setBufferDurationsMs(
                policy.minBufferMs,
                policy.maxBufferMs,
                policy.bufferForPlaybackMs,
                policy.bufferForPlaybackAfterRebufferMs
            )
            .setTargetBufferBytes(policy.targetBufferBytes)
            // Keep byte ceiling authoritative so 80–100 Mbps remuxes never OOM.
            .setPrioritizeTimeOverSizeThresholds(false)
            .setBackBuffer(policy.backBufferDurationMs, true)
            .build()
    }
}
