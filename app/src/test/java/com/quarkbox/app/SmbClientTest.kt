package com.quarkbox.app

import com.hierynomus.mssmb2.SMB2Dialect
import com.quarkbox.app.data.SmbClient
import com.quarkbox.app.data.SmbPathHelper
import com.quarkbox.app.data.SmbSrvSvcRpc
import com.quarkbox.app.data.SubtitleDrawerLabelHelper
import com.quarkbox.app.data.SubtitleTrack
import com.quarkbox.app.data.parseSmbRecordId
import com.quarkbox.app.data.smbProviderKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SmbClientTest {

    @Test
    fun parseEndpointHandlesPrefixesDomainsAndSharePaths() {
        val ep1 = SmbPathHelper.parseEndpoint("smb://192.168.1.20:4450", 445, "/Movies/4K/", "WORKGROUP\\alice")
        assertEquals("192.168.1.20", ep1.host)
        assertEquals(4450, ep1.port)
        assertEquals("Movies", ep1.shareName)
        assertEquals("4K", ep1.baseSubPath)
        assertEquals("WORKGROUP", ep1.domain)
        assertEquals("alice", ep1.username)

        val ep2 = SmbPathHelper.parseEndpoint("10.0.2.2", 445, "", "bob@nas.local")
        assertEquals("10.0.2.2", ep2.host)
        assertEquals(445, ep2.port)
        assertEquals("", ep2.shareName)
        assertEquals("", ep2.baseSubPath)
        assertEquals("nas.local", ep2.domain)
        assertEquals("bob", ep2.username)
    }

    @Test
    fun resolveTargetSupportsAutoEnumAndDirectShareModes() {
        val autoEp = SmbPathHelper.parseEndpoint("10.0.2.2", 445, "", "u")
        assertNull(SmbPathHelper.resolveTarget(autoEp, "/"))
        val t1 = SmbPathHelper.resolveTarget(autoEp, "/QBoxMovieRO")!!
        assertEquals("QBoxMovieRO", t1.shareName)
        assertEquals("", t1.subPath)
        val t2 = SmbPathHelper.resolveTarget(autoEp, "/QBoxMovieRO/Movies/Sub")!!
        assertEquals("QBoxMovieRO", t2.shareName)
        assertEquals("Movies\\Sub", t2.subPath)

        val directEp = SmbPathHelper.parseEndpoint("10.0.2.2", 445, "Movies/HDR", "u")
        val t3 = SmbPathHelper.resolveTarget(directEp, "/")!!
        assertEquals("Movies", t3.shareName)
        assertEquals("HDR", t3.subPath)
        val t4 = SmbPathHelper.resolveTarget(directEp, "/Inception (2010)")!!
        assertEquals("Movies", t4.shareName)
        assertEquals("HDR\\Inception (2010)", t4.subPath)
    }

    @Test
    fun srvsvcBindAndNetShareEnumParsingWithChineseAndHiddenFiltering() {
        val bind = SmbSrvSvcRpc.buildBindPdu(1)
        assertEquals(72, bind.size)
        assertEquals(11.toByte(), bind[2]) // PTYPE_BIND

        val req = SmbSrvSvcRpc.buildNetShareEnumAllPdu("10.0.2.2", 2)
        assertEquals(0.toByte(), req[2]) // PTYPE_REQUEST
        assertEquals(15, ByteBuffer.wrap(req).order(ByteOrder.LITTLE_ENDIAN).getShort(22).toInt()) // opnum 15

        // Build synthetic NDR SHARE_INFO_1 response with Chinese share + IPC$ + C$
        fun encodeNdrStr(s: String): ByteArray {
            val raw = (s + "\u0000").toByteArray(Charsets.UTF_16LE)
            val charCount = s.length + 1
            val pad = (4 - (raw.size % 4)) % 4
            return ByteBuffer.allocate(12 + raw.size + pad).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(charCount); putInt(0); putInt(charCount)
                put(raw)
                repeat(pad) { put(0) }
            }.array()
        }

        val entries = listOf(
            Triple("影音库", 0, "电影"),
            Triple("IPC$", 0x80000003.toInt(), "Remote IPC"),
            Triple("C$", 0x80000000.toInt(), "Default share"),
            Triple("QBoxMovieRO", 0, "ReadOnly")
        )
        val out = ByteArrayOutputStream()
        val hdr = ByteBuffer.allocate(24 + entries.size * 12).order(ByteOrder.LITTLE_ENDIAN)
        hdr.putInt(1) // level
        hdr.putInt(1) // switch_is
        hdr.putInt(0x00020004) // container ptr
        hdr.putInt(entries.size) // entries_read
        hdr.putInt(0x00020008) // array ptr
        hdr.putInt(entries.size) // max_count
        for (e in entries) {
            hdr.putInt(0x00020010) // name ptr
            hdr.putInt(e.second) // type
            hdr.putInt(0x00020020) // remark ptr
        }
        out.write(hdr.array())
        for (e in entries) {
            out.write(encodeNdrStr(e.first))
            out.write(encodeNdrStr(e.third))
        }

        val parsed = SmbSrvSvcRpc.parseNetShareEnumAllResponse(out.toByteArray())
        assertEquals(4, parsed.size)
        val visible = parsed.filterNot { SmbPathHelper.isHiddenOrAdminShare(it.name, it.type) }
        assertEquals(listOf("影音库", "QBoxMovieRO"), visible.map { it.name })
    }

    @Test
    fun smbConfigAndProviderHelpersWork() {
        val cfg = SmbClient.buildConfig(encryptData = true, requireSigning = true)
        assertTrue(cfg.isEncryptData)
        assertTrue(cfg.isSigningRequired)

        assertEquals("smb:nas-1", smbProviderKey("nas-1"))
        assertEquals("nas-1", parseSmbRecordId("smb:nas-1"))
        assertNull(parseSmbRecordId("webdav:nas-1"))
        assertNull(parseSmbRecordId("smb:"))

        assertTrue(SmbClient.isSmb3Dialect(SMB2Dialect.SMB_3_0))
        assertTrue(SmbClient.isSmb3Dialect(SMB2Dialect.SMB_3_0_2))
        assertTrue(SmbClient.isSmb3Dialect(SMB2Dialect.SMB_3_1_1))
        assertFalse(SmbClient.isSmb3Dialect(SMB2Dialect.SMB_2_1))
        assertFalse(SmbClient.isSmb3Dialect(null))
    }

    @Test
    fun subtitleDrawerLabelHelperDisambiguatesEpisodesAndLanguages() {
        val episodeSubs = listOf(
            SubtitleTrack(
                fid = "/d/ep1.srt",
                name = "ロングバケーション 第01話 前 [1280x720 x264 AAC]-TTG.srt",
                ext = "srt",
                provider = "webdav:srv1"
            ),
            SubtitleTrack(
                fid = "/d/ep2.srt",
                name = "ロングバケーション 第02話 [1280x720 x264 AAC]-TTG.srt",
                ext = "srt",
                provider = "webdav:srv1"
            ),
            SubtitleTrack(
                fid = "/d/ep3.srt",
                name = "ロングバケーション 第03話 [1280x720 x264 AAC]-TTG.srt",
                ext = "srt",
                provider = "webdav:srv1"
            )
        )
        val epDisplays = SubtitleDrawerLabelHelper.formatSubtitleList(episodeSubs)
        assertEquals(3, epDisplays.size)
        assertEquals("第01話 前", epDisplays[0].primary)
        assertEquals("第02話", epDisplays[1].primary)
        assertEquals("第03話", epDisplays[2].primary)
        assertEquals("WebDAV · SRT", epDisplays[0].badge)
        assertEquals(epDisplays.map { it.primary }.toSet().size, 3)

        val langSubs = listOf(
            SubtitleTrack(fid = "/m/zh.srt", name = "Inception.2010.2160p.HDR.zh.srt", ext = "srt", provider = "smb:n1"),
            SubtitleTrack(fid = "/m/en.srt", name = "Inception.2010.2160p.HDR.en.srt", ext = "srt", provider = "smb:n1")
        )
        val langDisplays = SubtitleDrawerLabelHelper.formatSubtitleList(langSubs)
        assertNotEquals(langDisplays[0].primary, langDisplays[1].primary)
        assertTrue(langDisplays[0].primary.contains("中文"))
        assertTrue(langDisplays[1].primary.contains("英文"))
        assertEquals("SMB · SRT", langDisplays[0].badge)

        val single = SubtitleDrawerLabelHelper.formatSubtitleList(listOf(episodeSubs[0]))
        assertEquals("ロングバケーション 第01話 前 [1280x720 x264 AAC]-TTG", single[0].primary)
        assertNull(single[0].secondary)
        assertFalse(single[0].badge.isBlank())
    }
}
