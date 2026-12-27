package com.quarkbox.app.player

import com.quarkbox.app.data.EmbyChapterInfo
import com.quarkbox.app.data.SmbClient
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Minimal random-access reader abstraction for probing MKV/WebM container metadata
 * without downloading the full media file.
 */
fun interface MkvRangeReader {
    /**
     * Reads up to [length] bytes starting at absolute byte [offset].
     * Returns fewer bytes at EOF, or an empty array when [offset] is past EOF / unreadable.
     */
    fun readAt(offset: Long, length: Int): ByteArray
}

data class MkvChapterParseResult(
    val chapters: List<EmbyChapterInfo>,
    val source: String,
    val readCount: Int
)

/**
 * Pure Kotlin Matroska/WebM (EBML) chapter parser.
 *
 * Strategy (minimal I/O, zero third-party native dependencies):
 * 1. Read the first 256 KiB of the file to inspect the EBML header, locate the `Segment`
 *    data origin, scan inline top-level `Chapters` (`0x1043A770`) before the first `Cluster`,
 *    and collect `SeekHead` (`0x114D9B74`) offsets (including secondary `SeekHead` pointers).
 * 2. If `Chapters` wasn't inline in the head buffer, follow primary (or up to 2 secondary)
 *    `SeekHead` entries to jump directly to the `Chapters` offset via 1–2 small range reads.
 * 3. Parse `EditionEntry` -> `ChapterAtom` (`ChapterTimeStart` ns -> ms + localized `ChapString`).
 *
 * Always fails soft (never throws on malformed/non-MKV streams) and returns an empty list
 * when fewer than 2 real chapters exist so callers never fabricate artificial chapter notches.
 */
object MkvChapterParser {
    private const val ID_EBML = 0x1A45DFA3L
    private const val ID_SEGMENT = 0x18538067L
    private const val ID_SEEK_HEAD = 0x114D9B74L
    private const val ID_SEEK = 0x4DBBL
    private const val ID_SEEK_ID = 0x53ABL
    private const val ID_SEEK_POSITION = 0x53ACL
    private const val ID_CHAPTERS = 0x1043A770L
    private const val ID_EDITION_ENTRY = 0x45B9L
    private const val ID_EDITION_FLAG_HIDDEN = 0x45BDL
    private const val ID_EDITION_FLAG_DEFAULT = 0x45DBL
    private const val ID_CHAPTER_ATOM = 0xB6L
    private const val ID_CHAPTER_TIME_START = 0x91L
    private const val ID_CHAPTER_FLAG_HIDDEN = 0x98L
    private const val ID_CHAPTER_DISPLAY = 0x80L
    private const val ID_CHAP_STRING = 0x85L
    private const val ID_CHAP_LANGUAGE = 0x437CL
    private const val ID_CHAP_LANGUAGE_IETF = 0x437DL
    private const val ID_CLUSTER = 0x1F43B675L

    private const val HEAD_PROBE_BYTES = 256 * 1024
    private const val SECONDARY_SEEK_HEAD_BYTES = 64 * 1024
    private const val INITIAL_CHAPTERS_READ_BYTES = 128 * 1024
    private const val MAX_CHAPTERS_BYTES = 1024 * 1024
    private const val MAX_SECONDARY_SEEK_HEADS = 2

    private val MATROSKA_EXTS = setOf("mkv", "mka", "mks", "webm", "mk3d")
    private val NON_MATROSKA_EXTS = setOf(
        "mp4", "m4v", "mov", "ts", "m2ts", "mts", "m3u8", "avi", "flv", "wmv", "rmvb", "mpg", "mpeg", "iso", "vob"
    )

    fun isCandidateMatroska(
        fileName: String? = null,
        ext: String? = null,
        format: String? = null
    ): Boolean {
        val candidates = listOfNotNull(
            ext?.trim()?.trimStart('.')?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() },
            format?.trim()?.trimStart('.')?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() },
            fileName?.substringAfterLast('.', "")?.trim()?.lowercase(Locale.US)
                ?.takeIf { it.isNotEmpty() && it.length <= 6 && !it.contains('/') && !it.contains('\\') }
        )
        if (candidates.any { it in MATROSKA_EXTS || it.contains("matroska") || it.contains("webm") }) {
            return true
        }
        if (candidates.any { it in NON_MATROSKA_EXTS }) {
            return false
        }
        // Unknown extension: allow head magic check to decide.
        return true
    }

    fun parse(reader: MkvRangeReader): MkvChapterParseResult {
        var reads = 0
        fun safeRead(offset: Long, length: Int): ByteArray {
            if (offset < 0L || length <= 0) return ByteArray(0)
            reads += 1
            return runCatching { reader.readAt(offset, length) }.getOrDefault(ByteArray(0))
        }

        val head = safeRead(0L, HEAD_PROBE_BYTES)
        if (head.size < 12) {
            return MkvChapterParseResult(emptyList(), "head_too_short", reads)
        }

        // Verify EBML header magic (0x1A45DFA3)
        val ebmlHeader = readElementHeader(head, 0, head.size)
            ?: return MkvChapterParseResult(emptyList(), "invalid_ebml_header", reads)
        if (ebmlHeader.id != ID_EBML || ebmlHeader.dataSize < 0L) {
            return MkvChapterParseResult(emptyList(), "not_ebml", reads)
        }

        val segStart = ebmlHeader.nextOffsetLong
        if (segStart < 0L || segStart >= head.size.toLong()) {
            return MkvChapterParseResult(emptyList(), "segment_outside_head", reads)
        }

        val segHeader = readElementHeader(head, segStart.toInt(), head.size)
            ?: return MkvChapterParseResult(emptyList(), "missing_segment", reads)
        if (segHeader.id != ID_SEGMENT) {
            return MkvChapterParseResult(emptyList(), "not_segment", reads)
        }

        val segmentDataOffset = segHeader.dataOffset.toLong()
        var chaptersOffset = -1L
        var chaptersExpectedTotalBytes = -1L
        val secondarySeekHeads = LinkedHashSet<Long>()

        // Walk top-level Segment children inside the head buffer until Cluster or end of buffer.
        var pos = segHeader.dataOffset
        while (pos < head.size) {
            val child = readElementHeader(head, pos, head.size) ?: break
            if (child.id == ID_CLUSTER) break

            when (child.id) {
                ID_CHAPTERS -> {
                    val totalSize = if (child.dataSize >= 0L) child.headerLength.toLong() + child.dataSize else -1L
                    if (child.dataSize >= 0L && child.nextOffsetLong <= head.size.toLong()) {
                        val parsed = parseChaptersPayload(head, child.dataOffset, child.nextOffsetLong.toInt())
                        return MkvChapterParseResult(
                            chapters = finalizeChapters(parsed),
                            source = if (parsed.size >= 2) "inline_head" else "inline_head_empty",
                            readCount = reads
                        )
                    } else {
                        chaptersOffset = pos.toLong()
                        chaptersExpectedTotalBytes = totalSize
                        break
                    }
                }

                ID_SEEK_HEAD -> {
                    if (child.dataSize >= 0L && child.nextOffsetLong <= head.size.toLong()) {
                        val seeks = parseSeekHeadPayload(head, child.dataOffset, child.nextOffsetLong.toInt())
                        for ((seekId, relPos) in seeks) {
                            val absPos = segmentDataOffset + relPos
                            if (absPos < segmentDataOffset) continue
                            if (seekId == ID_CHAPTERS && chaptersOffset < 0L) {
                                chaptersOffset = absPos
                            } else if (seekId == ID_SEEK_HEAD && absPos != pos.toLong()) {
                                secondarySeekHeads.add(absPos)
                            }
                        }
                    }
                }
            }

            if (child.dataSize < 0L) break
            val next = child.nextOffsetLong
            if (next <= pos.toLong() || next >= head.size.toLong()) break
            pos = next.toInt()
        }

        // Follow up to 2 secondary SeekHead elements if Chapters wasn't found in head or primary SeekHead.
        if (chaptersOffset < 0L && secondarySeekHeads.isNotEmpty()) {
            for (secOffset in secondarySeekHeads.take(MAX_SECONDARY_SEEK_HEADS)) {
                val secBuf = safeRead(secOffset, SECONDARY_SEEK_HEAD_BYTES)
                if (secBuf.size < 8) continue
                val secHeader = readElementHeader(secBuf, 0, secBuf.size) ?: continue
                if (secHeader.id != ID_SEEK_HEAD || secHeader.dataSize < 0L) continue
                val secEnd = minOf(secBuf.size.toLong(), secHeader.nextOffsetLong).toInt()
                val seeks = parseSeekHeadPayload(secBuf, secHeader.dataOffset, secEnd)
                for ((seekId, relPos) in seeks) {
                    if (seekId == ID_CHAPTERS) {
                        val absPos = segmentDataOffset + relPos
                        if (absPos >= segmentDataOffset) {
                            chaptersOffset = absPos
                            break
                        }
                    }
                }
                if (chaptersOffset >= 0L) break
            }
        }

        if (chaptersOffset < 0L) {
            return MkvChapterParseResult(emptyList(), "no_chapters_index", reads)
        }

        // Fast path: if Chapters offset actually lies inside our already-read head buffer.
        if (chaptersOffset < head.size.toLong()) {
            val inlineHeader = readElementHeader(head, chaptersOffset.toInt(), head.size)
            if (inlineHeader != null &&
                inlineHeader.id == ID_CHAPTERS &&
                inlineHeader.dataSize >= 0L &&
                inlineHeader.nextOffsetLong <= head.size.toLong()
            ) {
                val parsed = parseChaptersPayload(head, inlineHeader.dataOffset, inlineHeader.nextOffsetLong.toInt())
                return MkvChapterParseResult(
                    chapters = finalizeChapters(parsed),
                    source = if (parsed.size >= 2) "seekhead_in_head" else "seekhead_empty",
                    readCount = reads
                )
            }
        }

        // Targeted read at Chapters offset.
        val firstReadLen = if (chaptersExpectedTotalBytes in 1L..MAX_CHAPTERS_BYTES.toLong()) {
            chaptersExpectedTotalBytes.toInt()
        } else {
            INITIAL_CHAPTERS_READ_BYTES
        }
        var chBuf = safeRead(chaptersOffset, firstReadLen)
        if (chBuf.size < 8) {
            return MkvChapterParseResult(emptyList(), "chapters_read_failed", reads)
        }

        var chHeader = readElementHeader(chBuf, 0, chBuf.size)
            ?: return MkvChapterParseResult(emptyList(), "chapters_header_invalid", reads)
        if (chHeader.id != ID_CHAPTERS) {
            return MkvChapterParseResult(emptyList(), "chapters_magic_mismatch", reads)
        }

        // If Chapters element exceeds our initial 128 KiB window (rare, e.g., huge multi-lang chapters),
        // issue one exact-sized follow-up read capped at 1 MiB.
        if (chHeader.dataSize > 0L &&
            chHeader.nextOffsetLong > chBuf.size.toLong() &&
            chHeader.nextOffsetLong <= MAX_CHAPTERS_BYTES.toLong()
        ) {
            val fullBuf = safeRead(chaptersOffset, chHeader.nextOffsetLong.toInt())
            if (fullBuf.size > chBuf.size) {
                chBuf = fullBuf
                chHeader = readElementHeader(chBuf, 0, chBuf.size) ?: chHeader
            }
        }

        val payloadEnd = if (chHeader.dataSize >= 0L) {
            minOf(chBuf.size.toLong(), chHeader.nextOffsetLong).toInt()
        } else {
            chBuf.size
        }
        val parsed = parseChaptersPayload(chBuf, chHeader.dataOffset, payloadEnd)
        val finalized = finalizeChapters(parsed)
        return MkvChapterParseResult(
            chapters = finalized,
            source = if (finalized.isNotEmpty()) "seekhead_chapters" else "chapters_empty",
            readCount = reads
        )
    }

    private data class EbmlHeader(
        val id: Long,
        val headerLength: Int,
        val dataOffset: Int,
        val dataSize: Long // -1L indicates unknown/indefinite EBML size
    ) {
        val nextOffsetLong: Long
            get() = if (dataSize < 0L) -1L else dataOffset.toLong() + dataSize
    }

    private data class ParsedEdition(
        val isDefault: Boolean,
        val isHidden: Boolean,
        val chapters: List<EmbyChapterInfo>
    )

    private data class DisplayCandidate(
        val title: String,
        val priority: Int
    )

    private fun readElementHeader(buf: ByteArray, offset: Int, limit: Int): EbmlHeader? {
        if (offset < 0 || offset >= limit) return null
        val idFirst = buf[offset].toInt() and 0xFF
        if (idFirst == 0) return null
        val idLen = Integer.numberOfLeadingZeros(idFirst) - 24 + 1
        if (idLen !in 1..4 || offset + idLen > limit) return null

        var id = 0L
        for (i in 0 until idLen) {
            id = (id shl 8) or (buf[offset + i].toLong() and 0xFFL)
        }

        val sizePos = offset + idLen
        if (sizePos >= limit) return null
        val sizeFirst = buf[sizePos].toInt() and 0xFF
        if (sizeFirst == 0) return null
        val sizeLen = Integer.numberOfLeadingZeros(sizeFirst) - 24 + 1
        if (sizeLen !in 1..8 || sizePos + sizeLen > limit) return null

        val firstMask = (0xFF ushr sizeLen)
        var size = (sizeFirst and firstMask).toLong()
        var allOnes = (sizeFirst and firstMask) == firstMask
        for (i in 1 until sizeLen) {
            val b = buf[sizePos + i].toInt() and 0xFF
            if (b != 0xFF) allOnes = false
            size = (size shl 8) or b.toLong()
        }

        val dataSize = if (allOnes) -1L else size
        val headerLen = idLen + sizeLen
        return EbmlHeader(
            id = id,
            headerLength = headerLen,
            dataOffset = offset + headerLen,
            dataSize = dataSize
        )
    }

    private fun readUnsignedInt(buf: ByteArray, start: Int, end: Int): Long {
        val len = end - start
        if (len <= 0 || len > 8 || start < 0 || end > buf.size) return 0L
        var value = 0L
        for (i in start until end) {
            value = (value shl 8) or (buf[i].toLong() and 0xFFL)
        }
        return value
    }

    private fun parseSeekHeadPayload(buf: ByteArray, start: Int, end: Int): List<Pair<Long, Long>> {
        val out = ArrayList<Pair<Long, Long>>()
        var pos = start
        while (pos < end) {
            val el = readElementHeader(buf, pos, end) ?: break
            if (el.dataSize < 0L) break
            val elEnd = minOf(end.toLong(), el.nextOffsetLong).toInt()
            if (el.id == ID_SEEK) {
                var seekId = -1L
                var seekPos = -1L
                var sub = el.dataOffset
                while (sub < elEnd) {
                    val field = readElementHeader(buf, sub, elEnd) ?: break
                    if (field.dataSize < 0L) break
                    val fieldEnd = minOf(elEnd.toLong(), field.nextOffsetLong).toInt()
                    when (field.id) {
                        ID_SEEK_ID -> if (fieldEnd - field.dataOffset in 1..4) {
                            seekId = readUnsignedInt(buf, field.dataOffset, fieldEnd)
                        }
                        ID_SEEK_POSITION -> if (fieldEnd - field.dataOffset in 0..8) {
                            seekPos = readUnsignedInt(buf, field.dataOffset, fieldEnd)
                        }
                    }
                    if (fieldEnd <= sub) break
                    sub = fieldEnd
                }
                if (seekId > 0L && seekPos >= 0L) {
                    out.add(seekId to seekPos)
                }
            }
            if (elEnd <= pos) break
            pos = elEnd
        }
        return out
    }

    private fun parseChaptersPayload(buf: ByteArray, start: Int, end: Int): List<EmbyChapterInfo> {
        val editions = ArrayList<ParsedEdition>()
        var pos = start
        while (pos < end) {
            val el = readElementHeader(buf, pos, end) ?: break
            if (el.dataSize < 0L) break
            val elEnd = minOf(end.toLong(), el.nextOffsetLong).toInt()
            if (el.id == ID_EDITION_ENTRY) {
                editions.add(parseEditionEntry(buf, el.dataOffset, elEnd))
            }
            if (elEnd <= pos) break
            pos = elEnd
        }
        val visible = editions.filter { !it.isHidden && it.chapters.isNotEmpty() }
        val chosen = visible.firstOrNull { it.isDefault }
            ?: visible.firstOrNull()
            ?: editions.firstOrNull { it.chapters.isNotEmpty() }
        return chosen?.chapters.orEmpty()
    }

    private fun parseEditionEntry(buf: ByteArray, start: Int, end: Int): ParsedEdition {
        var isDefault = false
        var isHidden = false
        val chapters = ArrayList<EmbyChapterInfo>()
        var pos = start
        while (pos < end) {
            val el = readElementHeader(buf, pos, end) ?: break
            if (el.dataSize < 0L) break
            val elEnd = minOf(end.toLong(), el.nextOffsetLong).toInt()
            when (el.id) {
                ID_EDITION_FLAG_DEFAULT -> isDefault = readUnsignedInt(buf, el.dataOffset, elEnd) != 0L
                ID_EDITION_FLAG_HIDDEN -> isHidden = readUnsignedInt(buf, el.dataOffset, elEnd) != 0L
                ID_CHAPTER_ATOM -> parseChapterAtom(buf, el.dataOffset, elEnd)?.let { chapters.add(it) }
            }
            if (elEnd <= pos) break
            pos = elEnd
        }
        return ParsedEdition(isDefault = isDefault, isHidden = isHidden, chapters = chapters)
    }

    private fun parseChapterAtom(buf: ByteArray, start: Int, end: Int): EmbyChapterInfo? {
        var startNs = -1L
        var isHidden = false
        val displays = ArrayList<DisplayCandidate>()
        var pos = start
        while (pos < end) {
            val el = readElementHeader(buf, pos, end) ?: break
            if (el.dataSize < 0L) break
            val elEnd = minOf(end.toLong(), el.nextOffsetLong).toInt()
            when (el.id) {
                ID_CHAPTER_TIME_START -> startNs = readUnsignedInt(buf, el.dataOffset, elEnd)
                ID_CHAPTER_FLAG_HIDDEN -> isHidden = readUnsignedInt(buf, el.dataOffset, elEnd) != 0L
                ID_CHAPTER_DISPLAY -> parseChapterDisplay(buf, el.dataOffset, elEnd)?.let { displays.add(it) }
            }
            if (elEnd <= pos) break
            pos = elEnd
        }
        if (isHidden || startNs < 0L) return null
        val title = displays.minByOrNull { it.priority }?.title.orEmpty()
        return EmbyChapterInfo(
            name = title,
            startPositionMs = startNs / 1_000_000L
        )
    }

    private fun parseChapterDisplay(buf: ByteArray, start: Int, end: Int): DisplayCandidate? {
        var title = ""
        var lang = ""
        var langIetf = ""
        var pos = start
        while (pos < end) {
            val el = readElementHeader(buf, pos, end) ?: break
            if (el.dataSize < 0L) break
            val elEnd = minOf(end.toLong(), el.nextOffsetLong).toInt()
            when (el.id) {
                ID_CHAP_STRING -> {
                    val len = (elEnd - el.dataOffset).coerceAtLeast(0)
                    if (len > 0) {
                        title = String(buf, el.dataOffset, len, Charsets.UTF_8)
                            .trim('\u0000', ' ', '\t', '\r', '\n')
                    }
                }
                ID_CHAP_LANGUAGE -> {
                    val len = (elEnd - el.dataOffset).coerceAtLeast(0)
                    if (len > 0) lang = String(buf, el.dataOffset, len, Charsets.US_ASCII).trim().lowercase(Locale.US)
                }
                ID_CHAP_LANGUAGE_IETF -> {
                    val len = (elEnd - el.dataOffset).coerceAtLeast(0)
                    if (len > 0) langIetf = String(buf, el.dataOffset, len, Charsets.US_ASCII).trim().lowercase(Locale.US)
                }
            }
            if (elEnd <= pos) break
            pos = elEnd
        }
        if (title.isBlank()) return null
        val effLang = langIetf.ifBlank { lang }
        val priority = when {
            effLang.startsWith("zh") || effLang == "chi" || effLang == "zho" -> 0
            effLang.startsWith("en") || effLang == "eng" -> 1
            effLang.isEmpty() || effLang == "und" -> 2
            else -> 3
        }
        return DisplayCandidate(title = title, priority = priority)
    }

    private fun finalizeChapters(raw: List<EmbyChapterInfo>): List<EmbyChapterInfo> {
        if (raw.size < 2) return emptyList()
        val sorted = raw
            .filter { it.startPositionMs >= 0L }
            .sortedBy { it.startPositionMs }
        val deduped = ArrayList<EmbyChapterInfo>(sorted.size)
        for (ch in sorted) {
            val last = deduped.lastOrNull()
            if (last != null && last.startPositionMs == ch.startPositionMs) {
                if (last.name.isBlank() && ch.name.isNotBlank()) {
                    deduped[deduped.lastIndex] = ch
                }
            } else {
                deduped.add(ch)
            }
        }
        return if (deduped.size >= 2) deduped else emptyList()
    }
}

/**
 * Small process-scoped LRU cache for parsed container chapters so re-opening the same video
 * or stepping down to transcode reuses already-extracted real MKV chapters without extra I/O.
 */
object MkvChapterCache {
    private const val MAX_ENTRIES = 64
    private val map = object : LinkedHashMap<String, List<EmbyChapterInfo>>(MAX_ENTRIES + 2, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<EmbyChapterInfo>>?): Boolean =
            size > MAX_ENTRIES
    }

    @Synchronized
    fun get(key: String): List<EmbyChapterInfo>? = map[key]

    @Synchronized
    fun put(key: String, chapters: List<EmbyChapterInfo>) {
        if (key.isBlank()) return
        map[key] = chapters
    }

    @Synchronized
    fun clear() {
        map.clear()
    }
}

/**
 * Executes lightweight MKV chapter probing over SMB (`SmbRandomAccessReader`) or authenticated
 * HTTP Range requests (Quark / 115 / WebDAV), bypassing [LocalStreamProxy] and media rate meters.
 */
object MkvChapterLoader {

    private val probeHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun probeSmb(
        smbClient: SmbClient,
        recordId: String,
        relativePath: String,
        fileName: String? = null,
        ext: String? = null
    ): MkvChapterParseResult {
        if (!MkvChapterParser.isCandidateMatroska(fileName = fileName ?: relativePath, ext = ext)) {
            return MkvChapterParseResult(emptyList(), "skip_non_mkv", 0)
        }
        return smbClient.openRandomAccessReader(recordId, relativePath, preferEncrypted = false).use { reader ->
            val fileSize = reader.fileSize
            MkvChapterParser.parse { offset, length ->
                if (fileSize > 0L && offset >= fileSize) return@parse ByteArray(0)
                val targetLen = if (fileSize > 0L) {
                    minOf(length.toLong(), fileSize - offset).toInt().coerceAtLeast(0)
                } else {
                    length
                }
                if (targetLen <= 0) return@parse ByteArray(0)
                val buf = ByteArray(targetLen)
                var filled = 0
                while (filled < targetLen) {
                    val n = reader.readAt(offset + filled.toLong(), buf, filled, targetLen - filled)
                    if (n <= 0) break
                    filled += n
                }
                if (filled == targetLen) buf else buf.copyOf(filled)
            }
        }
    }

    fun probeHttpRange(
        url: String,
        headers: Map<String, String>,
        customClient: OkHttpClient? = null,
        fileName: String? = null,
        ext: String? = null,
        format: String? = null
    ): MkvChapterParseResult {
        if (url.isBlank() || (!url.startsWith("http://", true) && !url.startsWith("https://", true))) {
            return MkvChapterParseResult(emptyList(), "invalid_http_url", 0)
        }
        if (!MkvChapterParser.isCandidateMatroska(fileName = fileName, ext = ext, format = format)) {
            return MkvChapterParseResult(emptyList(), "skip_non_mkv", 0)
        }
        val client = customClient?.newBuilder()
            ?.connectTimeout(5, TimeUnit.SECONDS)
            ?.readTimeout(6, TimeUnit.SECONDS)
            ?.callTimeout(10, TimeUnit.SECONDS)
            ?.build()
            ?: probeHttpClient

        return MkvChapterParser.parse { offset, length ->
            val endByte = offset + length.toLong() - 1L
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Range", "bytes=$offset-$endByte")
            for ((k, v) in headers) {
                if (v.isNotBlank() && !k.equals("Range", ignoreCase = true)) {
                    reqBuilder.header(k, v)
                }
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                when (resp.code) {
                    206 -> {
                        val body = resp.body ?: return@use ByteArray(0)
                        readUpTo(body.byteStream(), length)
                    }
                    200 -> {
                        // Server ignored Range header: only usable for offset == 0; abort early to avoid full download.
                        if (offset != 0L) {
                            ByteArray(0)
                        } else {
                            val body = resp.body ?: return@use ByteArray(0)
                            readUpTo(body.byteStream(), length)
                        }
                    }
                    else -> ByteArray(0)
                }
            }
        }
    }

    private fun readUpTo(stream: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = ByteArray(maxBytes)
        var filled = 0
        try {
            while (filled < maxBytes) {
                val n = stream.read(out, filled, maxBytes - filled)
                if (n <= 0) break
                filled += n
            }
        } catch (_: IOException) {
            // Return whatever complete prefix we already read.
        }
        return if (filled == maxBytes) out else out.copyOf(filled)
    }
}
