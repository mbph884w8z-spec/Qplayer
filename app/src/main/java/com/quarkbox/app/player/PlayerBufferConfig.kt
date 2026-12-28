package com.quarkbox.app.player

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.upstream.DefaultAllocator
import java.io.File
import java.util.Locale

/**
 * Four user-selectable playback buffer tiers with automatic heap & disk-headroom downshift.
 *
 * Startup/rebuffer/back-buffer invariants are strictly preserved across all tiers:
 *  - initial playback start: 500ms
 *  - resume after rebuffer: 3000ms
 *  - back buffer retained: 15s
 */
enum class BufferTier(
    val id: String,
    val label: String,
    val shortSummary: String,
    val ramTargetBytes: Long,
    val diskBudgetBytes: Long
) {
    STANDARD(
        id = "standard",
        label = "标准",
        shortSummary = "内存 128MB",
        ramTargetBytes = 128L * PlayerBufferConfig.MIB,
        diskBudgetBytes = 0L
    ),
    ENHANCED(
        id = "enhanced",
        label = "增强",
        shortSummary = "内存 256MB（默认）",
        ramTargetBytes = 256L * PlayerBufferConfig.MIB,
        diskBudgetBytes = 0L
    ),
    LARGE(
        id = "large",
        label = "大缓冲",
        shortSummary = "内存 256MB + 磁盘 1GB",
        ramTargetBytes = 256L * PlayerBufferConfig.MIB,
        diskBudgetBytes = 1024L * PlayerBufferConfig.MIB
    ),
    EXTREME(
        id = "extreme",
        label = "极致",
        shortSummary = "内存 256MB + 磁盘 2GB",
        ramTargetBytes = 256L * PlayerBufferConfig.MIB,
        diskBudgetBytes = 2048L * PlayerBufferConfig.MIB
    );

    val usesDiskPrecache: Boolean get() = diskBudgetBytes > 0L

    companion object {
        val DEFAULT: BufferTier = ENHANCED

        fun normalizeId(raw: String?): String = fromId(raw).id

        fun fromId(raw: String?): BufferTier {
            val clean = raw?.trim()?.lowercase(Locale.US)
            return entries.firstOrNull { it.id == clean } ?: DEFAULT
        }
    }
}

object PlayerBufferConfig {
    const val MIB = 1024L * 1024L
    const val GIB = 1024L * MIB
    const val DISK_FREE_HEADROOM_BYTES = 512L * MIB

    private const val MIN_SAFE_RAM_BYTES = 64L * MIB
    private const val MAX_RAM_BYTES = 256L * MIB
    private const val FALLBACK_RAM_BYTES = 96L * MIB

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

    data class ResolvedBufferPlan(
        val requestedTier: BufferTier,
        val effectiveTier: BufferTier,
        val policy: PlayerBufferPolicy,
        val effectiveRamBytes: Long,
        val effectiveDiskBudgetBytes: Long,
        val ramDowngraded: Boolean,
        val diskDowngraded: Boolean,
        val ramDowngradeNote: String? = null,
        val diskDowngradeNote: String? = null
    ) {
        val downgradeNotice: String?
            get() = listOfNotNull(diskDowngradeNote, ramDowngradeNote)
                .joinToString("；")
                .ifBlank { null }

        fun formatSummaryLabel(): String {
            val ramMb = (effectiveRamBytes / MIB).coerceAtLeast(16L)
            return if (effectiveDiskBudgetBytes > 0L) {
                val diskGb = effectiveDiskBudgetBytes.toDouble() / GIB.toDouble()
                val diskTxt = if (diskGb == diskGb.toLong().toDouble()) "${diskGb.toLong()}GB"
                else String.format(Locale.US, "%.1fGB", diskGb)
                "${effectiveTier.label}（内存 ${ramMb}MB + 磁盘 $diskTxt）"
            } else {
                "${effectiveTier.label}（内存 ${ramMb}MB）"
            }
        }
    }

    data class PrecacheReadout(
        val totalSeconds: Int,
        val totalMs: Long,
        val memoryAheadMs: Long,
        val proxyAheadBytes: Long,
        val proxyAheadMs: Long
    )

    /**
     * Resolves the effective buffer plan from user preference, JVM [maxHeapBytes], and
     * cache partition [usableDiskBytes].
     *
     * Rules:
     *  - Disk tier requires `usableDiskBytes >= tier.diskBudgetBytes + 512MB`; otherwise steps
     *    down (`EXTREME -> LARGE -> ENHANCED`) with a user-visible downgrade notice.
     *  - RAM ceiling automatically downshifts when `maxHeapBytes` cannot safely hold the tier's
     *    RAM target (kept within 45% of maxHeap, never exceeding 50% of maxHeap).
     */
    fun resolvePlan(
        requestedTierId: String? = BufferTier.DEFAULT.id,
        maxHeapBytes: Long = Runtime.getRuntime().maxMemory(),
        usableDiskBytes: Long? = null
    ): ResolvedBufferPlan {
        val requested = BufferTier.fromId(requestedTierId)

        // 1. Disk headroom check (tier + 512MB)
        var afterDiskTier = requested
        var diskDowngraded = false
        var diskDowngradeNote: String? = null
        if (requested.usesDiskPrecache && usableDiskBytes != null) {
            val required = requested.diskBudgetBytes + DISK_FREE_HEADROOM_BYTES
            if (usableDiskBytes < required) {
                diskDowngraded = true
                val availText = formatSizeGb(usableDiskBytes)
                val reqText = formatSizeGb(required)
                if (requested == BufferTier.EXTREME &&
                    usableDiskBytes >= BufferTier.LARGE.diskBudgetBytes + DISK_FREE_HEADROOM_BYTES
                ) {
                    afterDiskTier = BufferTier.LARGE
                    diskDowngradeNote = "可用磁盘空间不足（剩余 $availText，需 ≥ $reqText），已自动降档至大缓冲（磁盘 1GB）"
                } else {
                    afterDiskTier = BufferTier.ENHANCED
                    diskDowngradeNote = "可用磁盘空间不足（剩余 $availText，需 ≥ $reqText），已自动降档至增强（纯内存）"
                }
            }
        }

        // 2. Heap-safe RAM check (keep <= 38% of maxHeap, bounded to [64 MiB, 256 MiB] and <= 50% heap)
        val safeRamCeilingBytes: Long = if (maxHeapBytes <= 0L) {
            FALLBACK_RAM_BYTES
        } else {
            val proportional = (maxHeapBytes * 38L) / 100L
            val halfHeap = (maxHeapBytes / 2L).coerceAtLeast(MIB)
            proportional.coerceIn(MIN_SAFE_RAM_BYTES, MAX_RAM_BYTES).coerceAtMost(halfHeap)
        }
        val desiredRam = afterDiskTier.ramTargetBytes
        val effectiveRamMiB = (minOf(desiredRam, safeRamCeilingBytes) / MIB).coerceAtLeast(16L)
        val effectiveRamBytes = effectiveRamMiB * MIB
        val ramDowngraded = effectiveRamBytes < desiredRam

        val effectiveTier = if (!afterDiskTier.usesDiskPrecache &&
            afterDiskTier == BufferTier.ENHANCED &&
            effectiveRamBytes <= BufferTier.STANDARD.ramTargetBytes
        ) {
            BufferTier.STANDARD
        } else {
            afterDiskTier
        }
        val ramDowngradeNote = if (ramDowngraded) {
            "设备内存上限保护，内存缓冲已自动降档至 ${effectiveRamMiB}MB"
        } else null

        val targetBytes = effectiveRamBytes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val (minBufferMs, maxBufferMs) = when {
            targetBytes >= (160L * MIB).toInt() -> 60_000 to 120_000
            targetBytes >= (96L * MIB).toInt() -> 45_000 to 90_000
            else -> 30_000 to 60_000
        }

        val policy = PlayerBufferPolicy(
            minBufferMs = minBufferMs,
            maxBufferMs = maxBufferMs,
            bufferForPlaybackMs = BUFFER_FOR_PLAYBACK_MS,
            bufferForPlaybackAfterRebufferMs = BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
            backBufferDurationMs = BACK_BUFFER_DURATION_MS,
            targetBufferBytes = targetBytes,
            allocatorSegmentBytes = ALLOCATOR_SEGMENT_BYTES
        )

        return ResolvedBufferPlan(
            requestedTier = requested,
            effectiveTier = effectiveTier,
            policy = policy,
            effectiveRamBytes = effectiveRamBytes,
            effectiveDiskBudgetBytes = effectiveTier.diskBudgetBytes,
            ramDowngraded = ramDowngraded,
            diskDowngraded = diskDowngraded,
            ramDowngradeNote = ramDowngradeNote,
            diskDowngradeNote = diskDowngradeNote
        )
    }

    fun resolvePlanForCacheDir(
        requestedTierId: String? = BufferTier.DEFAULT.id,
        cacheDir: File?,
        maxHeapBytes: Long = Runtime.getRuntime().maxMemory()
    ): ResolvedBufferPlan {
        val usable = runCatching { cacheDir?.usableSpace }.getOrNull()
        return resolvePlan(
            requestedTierId = requestedTierId,
            maxHeapBytes = maxHeapBytes,
            usableDiskBytes = usable
        )
    }

    fun computeBufferPolicy(
        maxHeapBytes: Long = Runtime.getRuntime().maxMemory(),
        requestedTierId: String = BufferTier.DEFAULT.id
    ): PlayerBufferPolicy = resolvePlan(
        requestedTierId = requestedTierId,
        maxHeapBytes = maxHeapBytes,
        usableDiskBytes = null
    ).policy

    /**
     * Computes merged precache duration (ExoPlayer in-memory buffer + proxy ahead bytes on
     * RAM/disk converted using active stream bitrate), capped by remaining media duration.
     */
    fun computeCombinedPrecache(
        exoBufferedAheadMs: Long,
        proxyAheadBytes: Long,
        effectiveBitrateBps: Long,
        remainingDurationMs: Long = 0L
    ): PrecacheReadout {
        val memMs = exoBufferedAheadMs.coerceAtLeast(0L)
        val proxyBytes = proxyAheadBytes.coerceAtLeast(0L)
        val proxyMs = if (proxyBytes > 0L && effectiveBitrateBps > 0L) {
            (proxyBytes.toDouble() * 8_000.0 / effectiveBitrateBps.toDouble()).toLong().coerceAtLeast(0L)
        } else {
            0L
        }
        var totalMs = memMs + proxyMs
        if (remainingDurationMs > 0L) {
            totalMs = minOf(totalMs, remainingDurationMs)
        }
        return PrecacheReadout(
            totalSeconds = (totalMs / 1000L).toInt(),
            totalMs = totalMs,
            memoryAheadMs = memMs,
            proxyAheadBytes = proxyBytes,
            proxyAheadMs = proxyMs
        )
    }

    fun formatSizeGb(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= GIB -> String.format(Locale.US, "%.1f GB", safe.toDouble() / GIB.toDouble())
            safe >= MIB -> String.format(Locale.US, "%.0f MB", safe.toDouble() / MIB.toDouble())
            else -> "${safe / 1024L} KB"
        }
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
