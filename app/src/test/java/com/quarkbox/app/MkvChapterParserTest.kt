package com.quarkbox.app

import com.quarkbox.app.data.EmbyChapterInfo
import com.quarkbox.app.player.MkvChapterCache
import com.quarkbox.app.player.MkvChapterParser
import com.quarkbox.app.player.MkvRangeReader
import com.quarkbox.app.player.PlayerChapterScrubberHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream

class MkvChapterParserTest {

    @Before
    fun setUp() {
        MkvChapterCache.clear()
    }

    // ---- Minimal EBML builder helpers for synthetic Matroska streams ----

    private fun encodeId(id: Long): ByteArray {
        val bytes = when {
            id <= 0xFFL -> 1
            id <= 0xFFFFL -> 2
            id <= 0xFFFFFFL -> 3
            else -> 4
        }
        return ByteArray(bytes) { i -> ((id ushr (8 * (bytes - 1 - i))) and 0xFFL).toByte() }
    }

    private fun encodeVintSize(size: Long): ByteArray {
        require(size >= 0L)
        return when {
            size < 0x7FL -> byteArrayOf((0x80L or size).toByte())
            size < 0x3FFFL -> byteArrayOf(
                (0x40L or (size ushr 8)).toByte(),
                (size and 0xFFL).toByte()
            )
            size < 0x1FFFFFL -> byteArrayOf(
                (0x20L or (size ushr 16)).toByte(),
                ((size ushr 8) and 0xFFL).toByte(),
                (size and 0xFFL).toByte()
            )
            else -> byteArrayOf(
                (0x10L or (size ushr 24)).toByte(),
                ((size ushr 16) and 0xFFL).toByte(),
                ((size ushr 8) and 0xFFL).toByte(),
                (size and 0xFFL).toByte()
            )
        }
    }

    private fun encodeUnknownSize8(): ByteArray = byteArrayOf(
        0x01, 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(),
        0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()
    )

    private fun encodeUInt(value: Long): ByteArray {
        if (value == 0L) return byteArrayOf(0)
        val tmp = ArrayList<Byte>(8)
        var v = value
        while (v > 0L) {
            tmp.add((v and 0xFFL).toByte())
            v = v ushr 8
        }
        tmp.reverse()
        return tmp.toByteArray()
    }

    private fun elem(id: Long, payload: ByteArray, unknownSize: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(encodeId(id))
        out.write(if (unknownSize) encodeUnknownSize8() else encodeVintSize(payload.size.toLong()))
        out.write(payload)
        return out.toByteArray()
    }

    private fun ebmlHeader(): ByteArray = elem(0x1A45DFA3L, elem(0x4282L, "matroska".toByteArray(Charsets.US_ASCII)))

    private fun seekEntry(targetId: Long, relPos: Long): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(elem(0x53ABL, encodeId(targetId)))
        out.write(elem(0x53ACL, encodeUInt(relPos)))
        return elem(0x4DBBL, out.toByteArray())
    }

    private fun seekHead(vararg entries: Pair<Long, Long>): ByteArray {
        val out = ByteArrayOutputStream()
        for ((id, pos) in entries) out.write(seekEntry(id, pos))
        return elem(0x114D9B74L, out.toByteArray())
    }

    private fun chapterDisplay(title: String, lang: String? = null, ietf: String? = null): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(elem(0x85L, title.toByteArray(Charsets.UTF_8)))
        if (lang != null) out.write(elem(0x437CL, lang.toByteArray(Charsets.US_ASCII)))
        if (ietf != null) out.write(elem(0x437DL, ietf.toByteArray(Charsets.US_ASCII)))
        return elem(0x80L, out.toByteArray())
    }

    private fun chapterAtom(
        startMs: Long,
        displays: List<ByteArray>,
        hidden: Boolean = false
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(elem(0x91L, encodeUInt(startMs * 1_000_000L)))
        if (hidden) out.write(elem(0x98L, encodeUInt(1L)))
        displays.forEach { out.write(it) }
        return elem(0xB6L, out.toByteArray())
    }

    private fun editionEntry(
        atoms: List<ByteArray>,
        isDefault: Boolean = false,
        isHidden: Boolean = false
    ): ByteArray {
        val out = ByteArrayOutputStream()
        if (isDefault) out.write(elem(0x45DBL, encodeUInt(1L)))
        if (isHidden) out.write(elem(0x45BDL, encodeUInt(1L)))
        atoms.forEach { out.write(it) }
        return elem(0x45B9L, out.toByteArray())
    }

    private fun chaptersElement(vararg editions: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        editions.forEach { out.write(it) }
        return elem(0x1043A770L, out.toByteArray())
    }

    private fun sparseReader(chunks: Map<Long, ByteArray>): MkvRangeReader = MkvRangeReader { offset, length ->
        val out = ByteArray(length)
        var maxWritten = 0
        for ((chunkStart, data) in chunks) {
            val chunkEnd = chunkStart + data.size.toLong()
            val reqEnd = offset + length.toLong()
            val overlapStart = maxOf(offset, chunkStart)
            val overlapEnd = minOf(reqEnd, chunkEnd)
            if (overlapStart < overlapEnd) {
                val srcPos = (overlapStart - chunkStart).toInt()
                val dstPos = (overlapStart - offset).toInt()
                val copyLen = (overlapEnd - overlapStart).toInt()
                System.arraycopy(data, srcPos, out, dstPos, copyLen)
                if (dstPos + copyLen > maxWritten) maxWritten = dstPos + copyLen
            }
        }
        if (maxWritten == length) out else out.copyOf(maxWritten)
    }

    @Test
    fun parseInlineChaptersBeforeClusterInSingleRead() {
        val chapters = chaptersElement(
            editionEntry(
                listOf(
                    chapterAtom(0L, listOf(chapterDisplay("序幕", lang = "chi"))),
                    chapterAtom(615_000L, listOf(chapterDisplay("第一章：重逢", lang = "chi"))),
                    chapterAtom(1_840_000L, listOf(chapterDisplay("片尾", lang = "chi")))
                )
            )
        )
        val cluster = elem(0x1F43B675L, byteArrayOf(1, 2, 3, 4))
        val segPayload = ByteArrayOutputStream().apply {
            write(chapters)
            write(cluster)
        }.toByteArray()
        val fileBytes = ByteArrayOutputStream().apply {
            write(ebmlHeader())
            write(elem(0x18538067L, segPayload, unknownSize = true))
        }.toByteArray()

        val result = MkvChapterParser.parse(sparseReader(mapOf(0L to fileBytes)))
        assertEquals("inline_head", result.source)
        assertEquals(1, result.readCount)
        assertEquals(3, result.chapters.size)
        assertEquals(EmbyChapterInfo("序幕", 0L), result.chapters[0])
        assertEquals(EmbyChapterInfo("第一章：重逢", 615_000L), result.chapters[1])
        assertEquals(EmbyChapterInfo("片尾", 1_840_000L), result.chapters[2])
    }

    @Test
    fun parseChaptersLocatedViaPrimarySeekHeadBeyondHeadWindow() {
        val chaptersRelOffset = 500_000_000L // ~500 MB into a 4K Remux MKV
        val sh = seekHead(0x1043A770L to chaptersRelOffset)
        val cluster = elem(0x1F43B675L, ByteArray(64))

        val ebml = ebmlHeader()
        val segHeader = ByteArrayOutputStream().apply {
            write(encodeId(0x18538067L))
            write(encodeUnknownSize8())
        }.toByteArray()
        val segmentDataOffset = (ebml.size + segHeader.size).toLong()

        val headChunk = ByteArrayOutputStream().apply {
            write(ebml)
            write(segHeader)
            write(sh)
            write(cluster)
        }.toByteArray()

        val chapters = chaptersElement(
            editionEntry(
                listOf(
                    chapterAtom(1_200_000L, listOf(chapterDisplay("Chapter 02", lang = "eng"))),
                    chapterAtom(0L, listOf(chapterDisplay("Chapter 01", lang = "eng"))),
                    chapterAtom(3_600_000L, listOf(chapterDisplay("Chapter 03", lang = "eng")))
                )
            )
        )

        val reader = sparseReader(
            mapOf(
                0L to headChunk,
                (segmentDataOffset + chaptersRelOffset) to chapters
            )
        )
        val result = MkvChapterParser.parse(reader)
        assertEquals("seekhead_chapters", result.source)
        assertEquals(2, result.readCount)
        assertEquals(
            listOf(
                EmbyChapterInfo("Chapter 01", 0L),
                EmbyChapterInfo("Chapter 02", 1_200_000L),
                EmbyChapterInfo("Chapter 03", 3_600_000L)
            ),
            result.chapters
        )
    }

    @Test
    fun parseChaptersLocatedViaSecondarySeekHeadAtTail() {
        val secondarySeekHeadRel = 2_000_000_000L // ~2 GB
        val chaptersRel = 2_000_004_096L
        val primarySh = seekHead(0x114D9B74L to secondarySeekHeadRel)
        val secondarySh = seekHead(0x1043A770L to chaptersRel)

        val ebml = ebmlHeader()
        val segHeader = ByteArrayOutputStream().apply {
            write(encodeId(0x18538067L))
            write(encodeUnknownSize8())
        }.toByteArray()
        val segmentDataOffset = (ebml.size + segHeader.size).toLong()

        val headChunk = ByteArrayOutputStream().apply {
            write(ebml)
            write(segHeader)
            write(primarySh)
            write(elem(0x1F43B675L, ByteArray(16)))
        }.toByteArray()

        val chapters = chaptersElement(
            editionEntry(
                listOf(
                    chapterAtom(0L, listOf(chapterDisplay("Intro"))),
                    chapterAtom(90_000L, listOf(chapterDisplay("Main Title")))
                )
            )
        )

        val reader = sparseReader(
            mapOf(
                0L to headChunk,
                (segmentDataOffset + secondarySeekHeadRel) to secondarySh,
                (segmentDataOffset + chaptersRel) to chapters
            )
        )
        val result = MkvChapterParser.parse(reader)
        assertEquals("seekhead_chapters", result.source)
        assertEquals(3, result.readCount)
        assertEquals(2, result.chapters.size)
        assertEquals("Main Title", result.chapters[1].name)
        assertEquals(90_000L, result.chapters[1].startPositionMs)
    }

    @Test
    fun prefersDefaultVisibleEditionChineseDisplayAndSkipsHiddenAtoms() {
        val hiddenEdition = editionEntry(
            atoms = listOf(
                chapterAtom(0L, listOf(chapterDisplay("Hidden A"))),
                chapterAtom(10_000L, listOf(chapterDisplay("Hidden B")))
            ),
            isHidden = true
        )
        val defaultEdition = editionEntry(
            atoms = listOf(
                chapterAtom(
                    0L,
                    listOf(
                        chapterDisplay("Prologue", lang = "eng"),
                        chapterDisplay("序幕", ietf = "zh-Hans")
                    )
                ),
                chapterAtom(
                    300_000L,
                    listOf(chapterDisplay("Secret Marker", lang = "eng")),
                    hidden = true
                ),
                chapterAtom(
                    600_000L,
                    listOf(
                        chapterDisplay("Le Départ", lang = "fre"),
                        chapterDisplay("Departure", lang = "eng")
                    )
                )
            ),
            isDefault = true
        )
        val fileBytes = ByteArrayOutputStream().apply {
            write(ebmlHeader())
            write(elem(0x18538067L, chaptersElement(hiddenEdition, defaultEdition), unknownSize = true))
        }.toByteArray()

        val result = MkvChapterParser.parse(sparseReader(mapOf(0L to fileBytes)))
        assertEquals(
            listOf(
                EmbyChapterInfo("序幕", 0L),
                EmbyChapterInfo("Departure", 600_000L)
            ),
            result.chapters
        )
    }

    @Test
    fun returnsEmptyWhenNoChaptersOrSingleChapterOrNonMkvOrIoFailure() {
        // 1. Valid MKV with no Chapters entry
        val noChaptersMkv = ByteArrayOutputStream().apply {
            write(ebmlHeader())
            write(
                elem(
                    0x18538067L,
                    ByteArrayOutputStream().apply {
                        write(seekHead(0x1549A966L to 128L)) // Info only
                        write(elem(0x1F43B675L, ByteArray(16)))
                    }.toByteArray(),
                    unknownSize = true
                )
            )
        }.toByteArray()
        assertTrue(MkvChapterParser.parse(sparseReader(mapOf(0L to noChaptersMkv))).chapters.isEmpty())

        // 2. Single chapter only (< 2) -> never fabricate notches
        val oneChapterMkv = ByteArrayOutputStream().apply {
            write(ebmlHeader())
            write(
                elem(
                    0x18538067L,
                    chaptersElement(editionEntry(listOf(chapterAtom(0L, listOf(chapterDisplay("Only One")))))),
                    unknownSize = true
                )
            )
        }.toByteArray()
        assertTrue(MkvChapterParser.parse(sparseReader(mapOf(0L to oneChapterMkv))).chapters.isEmpty())

        // 3. MP4 / ftyp magic -> fails soft with empty list
        val mp4Head = byteArrayOf(0, 0, 0, 24, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte(), 0, 0, 0, 0, 0, 0, 0, 0)
        assertTrue(MkvChapterParser.parse(sparseReader(mapOf(0L to mp4Head))).chapters.isEmpty())

        // 4. Throwing reader -> fails soft without crashing
        val throwingReader = MkvRangeReader { _, _ -> throw RuntimeException("network dropped") }
        assertTrue(MkvChapterParser.parse(throwingReader).chapters.isEmpty())
    }

    @Test
    fun candidateMatroskaDetectionAndActiveChapterResolution() {
        assertTrue(MkvChapterParser.isCandidateMatroska(fileName = "Movie.4K.HDR.mkv"))
        assertTrue(MkvChapterParser.isCandidateMatroska(ext = "webm"))
        assertTrue(MkvChapterParser.isCandidateMatroska(fileName = "no_extension_stream"))
        assertFalse(MkvChapterParser.isCandidateMatroska(fileName = "video.mp4"))
        assertFalse(MkvChapterParser.isCandidateMatroska(ext = "m3u8"))

        val mkvChapters = listOf(
            EmbyChapterInfo("序幕", 0L),
            EmbyChapterInfo("第二章", 1_000_000L)
        )
        val embyChapters = listOf(
            EmbyChapterInfo("Emby 1", 0L),
            EmbyChapterInfo("Emby 2", 500_000L)
        )
        // Non-Emby (Quark / SMB) resolves container chapters cleanly
        assertEquals(
            mkvChapters,
            PlayerChapterScrubberHelper.resolveActiveChapters(
                isEmby = false,
                fileChapters = null,
                detailChapters = null,
                containerChapters = mkvChapters
            )
        )
        // Emby continues preferring Emby server chapters
        assertEquals(
            embyChapters,
            PlayerChapterScrubberHelper.resolveActiveChapters(
                isEmby = true,
                fileChapters = embyChapters,
                detailChapters = null,
                containerChapters = mkvChapters
            )
        )
        // No chapters -> empty list (scrubber stays solid single bar)
        assertTrue(
            PlayerChapterScrubberHelper.resolveActiveChapters(
                isEmby = false,
                fileChapters = null,
                detailChapters = null,
                containerChapters = emptyList()
            ).isEmpty()
        )
    }
}
