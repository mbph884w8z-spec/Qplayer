package com.quarkbox.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Pending Emby playback report queued for retry when a `Sessions/Playing/Stopped` call
 * fails (e.g. offline, server restart, transient 5xx).
 *
 * Stored in `files/quarkbox/pending_emby_progress.json` — strictly separate from `library.json`.
 */
data class PendingEmbyProgressReport(
    val recordId: String,
    val embyItemId: String,
    val mediaSourceId: String = "",
    val playSessionId: String = "",
    val positionTicks: Long,
    val isPaused: Boolean = true,
    val eventType: String = "stopped",
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("recordId", recordId)
        put("embyItemId", embyItemId)
        put("mediaSourceId", mediaSourceId)
        put("playSessionId", playSessionId)
        put("positionTicks", positionTicks)
        put("isPaused", isPaused)
        put("eventType", eventType)
        put("updatedAt", updatedAt)
    }

    companion object {
        fun fromJson(o: JSONObject): PendingEmbyProgressReport? {
            val recId = o.optString("recordId", "").trim()
            val itemId = o.optString("embyItemId", "").trim()
            if (recId.isEmpty() || itemId.isEmpty()) return null
            return PendingEmbyProgressReport(
                recordId = recId,
                embyItemId = itemId,
                mediaSourceId = o.optString("mediaSourceId", ""),
                playSessionId = o.optString("playSessionId", ""),
                positionTicks = o.optLong("positionTicks", 0L).coerceAtLeast(0L),
                isPaused = o.optBoolean("isPaused", true),
                eventType = o.optString("eventType", "stopped").ifBlank { "stopped" },
                updatedAt = o.optLong("updatedAt", 0L)
            )
        }
    }
}

/**
 * Unified continue-watching row entry for an isolated Emby server home screen.
 */
data class EmbyResumeEntry(
    val item: MediaItemUi,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    val episodeLabel: String = ""
) {
    val fraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val remainingMin: Int
        get() {
            val rem = (durationMs - positionMs).coerceAtLeast(0L)
            return if (rem <= 0L) 0 else ((rem + 59_999L) / 60_000L).toInt()
        }
}

/**
 * Pure Kotlin reconciliation rules between local `progress.json` and Emby `UserData`.
 */
object EmbyProgressReconciler {
    const val MIN_RESUME_MS = 10_000L
    private const val COMPLETED_RATIO = 0.95

    fun isCompleted(positionMs: Long, durationMs: Long): Boolean =
        durationMs > 60_000L && positionMs >= (durationMs * COMPLETED_RATIO).toLong()

    fun isResumable(positionMs: Long, durationMs: Long): Boolean =
        positionMs > MIN_RESUME_MS && !isCompleted(positionMs, durationMs)

    /**
     * Picks the best resume playback position between local store and Emby server.
     * - Ignores positions <= [MIN_RESUME_MS] or >= 95% completed.
     * - When both sides are valid, picks the newer timestamp (ties prefer server).
     */
    fun pickResumePositionMs(
        localPosMs: Long,
        localUpdatedAt: Long,
        localCompleted: Boolean,
        serverPosMs: Long,
        serverLastPlayedAt: Long,
        durationMs: Long
    ): Long {
        val localValid = !localCompleted && isResumable(localPosMs, durationMs)
        val serverValid = isResumable(serverPosMs, durationMs)
        return when {
            localValid && serverValid -> if (serverLastPlayedAt >= localUpdatedAt) serverPosMs else localPosMs
            serverValid -> serverPosMs
            localValid -> localPosMs
            else -> 0L
        }
    }

    /**
     * Merges Emby `/Items/Resume` entries with any locally newer unfinished `WatchProgress`
     * entries scoped strictly to the same `emby:<recordId>`.
     */
    fun mergeResumeEntries(
        serverItems: List<EmbyResumeEntry>,
        localProgressForServer: List<WatchProgress>,
        catalogItemLookup: (String) -> MediaItemUi?,
        limit: Int = 20
    ): List<EmbyResumeEntry> {
        val merged = LinkedHashMap<String, EmbyResumeEntry>()

        for (s in serverItems) {
            if (!isResumable(s.positionMs, s.durationMs)) continue
            val key = s.item.id
            val prev = merged[key]
            if (prev == null || s.updatedAt >= prev.updatedAt) {
                merged[key] = s
            }
        }

        for (lp in localProgressForServer) {
            val dur = lp.durationMs
            if (lp.isCompleted || !isResumable(lp.positionMs, dur)) continue
            val existing = merged[lp.itemId]
            if (existing != null) {
                if (lp.updatedAt > existing.updatedAt) {
                    merged[lp.itemId] = existing.copy(
                        positionMs = lp.positionMs,
                        durationMs = if (dur > 0L) dur else existing.durationMs,
                        updatedAt = lp.updatedAt,
                        episodeLabel = lp.episodeLabel.ifBlank { existing.episodeLabel }
                    )
                }
            } else {
                val catItem = catalogItemLookup(lp.itemId) ?: continue
                merged[lp.itemId] = EmbyResumeEntry(
                    item = catItem,
                    positionMs = lp.positionMs,
                    durationMs = if (dur > 0L) dur else catItem.runtimeMs,
                    updatedAt = lp.updatedAt,
                    episodeLabel = lp.episodeLabel.ifBlank { catItem.episodeLabel }
                )
            }
        }

        return merged.values
            .sortedByDescending { it.updatedAt }
            .take(limit)
    }
}

/**
 * Thread-safe persistent retry queue for failed Emby playback stop/progress reports.
 * Writes atomically to [file] outside `library.json`.
 */
class EmbyPendingProgressQueue(private val file: File) {
    private val lock = Any()

    private fun dedupKey(recordId: String, embyItemId: String): String = "$recordId::$embyItemId"

    fun listAll(recordId: String? = null): List<PendingEmbyProgressReport> = synchronized(lock) {
        val all = readLocked()
        if (recordId.isNullOrBlank()) all else all.filter { it.recordId == recordId }
    }

    fun enqueueOrReplace(report: PendingEmbyProgressReport) = synchronized(lock) {
        val current = readLocked().toMutableList()
        val key = dedupKey(report.recordId, report.embyItemId)
        val idx = current.indexOfFirst { dedupKey(it.recordId, it.embyItemId) == key }
        if (idx >= 0) {
            current[idx] = report
        } else {
            current.add(report)
        }
        writeLocked(current)
    }

    fun remove(recordId: String, embyItemId: String) = synchronized(lock) {
        val key = dedupKey(recordId, embyItemId)
        val next = readLocked().filterNot { dedupKey(it.recordId, it.embyItemId) == key }
        writeLocked(next)
    }

    fun clearServer(recordId: String) = synchronized(lock) {
        val next = readLocked().filterNot { it.recordId == recordId }
        writeLocked(next)
    }

    private fun readLocked(): List<PendingEmbyProgressReport> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    PendingEmbyProgressReport.fromJson(obj)?.let(::add)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeLocked(entries: List<PendingEmbyProgressReport>) {
        file.parentFile?.mkdirs()
        val arr = JSONArray()
        entries.forEach { arr.put(it.toJson()) }
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(arr.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(arr.toString(), Charsets.UTF_8)
            tmp.delete()
        }
    }
}
