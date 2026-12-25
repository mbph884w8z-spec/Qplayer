package com.quarkbox.app

import com.quarkbox.app.data.AppConfig
import com.quarkbox.app.data.LOCAL_LIBRARY_SOURCE_ID
import com.quarkbox.app.data.SourceRecord
import com.quarkbox.app.data.SourceRepository
import com.quarkbox.app.data.SourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceRepositoryTest {

    @Test
    fun configuredSourcesFollowStrictFixedOrderAndExcludePending() {
        val cfg = AppConfig(
            sources = listOf(
                SourceRecord(id = "e1", type = "emby", name = "Living Emby", status = "connected"),
                SourceRecord(id = "w1", type = "webdav", name = "Cloud WebDAV", status = "connected"),
                SourceRecord(id = "s-pending", type = "smb", name = "Pending NAS", status = "pending"),
                SourceRecord(id = "e-pending", type = "emby", name = "Pending Emby", status = "pending"),
                SourceRecord(id = "s1", type = "smb", name = "Home NAS", status = "connected"),
                SourceRecord(id = "e2", type = "emby", name = "Bedroom Emby", status = "connected"),
                SourceRecord(id = "w2", type = "webdav", name = "Backup WebDAV", status = "connected"),
                SourceRecord(id = "s2", type = "smb", name = "Media NAS", status = "connected")
            )
        )

        val ordered = SourceRepository.buildConfiguredSources(
            config = cfg,
            quarkLoggedIn = true,
            net115LoggedIn = true
        )

        assertEquals(
            listOf(
                SourceType.LOCAL_QUARK,
                SourceType.LOCAL_115,
                SourceType.SMB,
                SourceType.SMB,
                SourceType.WEBDAV,
                SourceType.WEBDAV,
                SourceType.EMBY,
                SourceType.EMBY
            ),
            ordered.map { it.type }
        )
        assertEquals(
            listOf("夸克网盘", "115 网盘", "Home NAS", "Media NAS", "Cloud WebDAV", "Backup WebDAV", "Living Emby", "Bedroom Emby"),
            ordered.map { it.name }
        )
    }

    @Test
    fun switchableHomeSourcesCollapseSelfBuiltAndSeparateEmby() {
        val cfg = AppConfig(
            sources = listOf(
                SourceRecord(id = "s1", type = "smb", name = "NAS", status = "connected"),
                SourceRecord(id = "w1", type = "webdav", name = "DAV", status = "connected"),
                SourceRecord(id = "e1", type = "emby", name = "Emby A", status = "connected"),
                SourceRecord(id = "e2", type = "emby", name = "Emby B", status = "connected")
            )
        )

        val switchable = SourceRepository.buildSwitchableHomeSources(
            config = cfg,
            quarkLoggedIn = true,
            net115LoggedIn = true
        )

        assertEquals(listOf(LOCAL_LIBRARY_SOURCE_ID, "emby:e1", "emby:e2"), switchable.map { it.id })
        assertEquals(listOf("自建片库", "Emby A", "Emby B"), switchable.map { it.name })
        assertTrue(SourceRepository.shouldShowSourceCapsule(switchable))
    }

    @Test
    fun capsuleHiddenWhenOnlySelfBuiltSourcesExist() {
        val cfg = AppConfig(
            sources = listOf(
                SourceRecord(id = "s1", type = "smb", name = "NAS", status = "connected"),
                SourceRecord(id = "w1", type = "webdav", name = "DAV", status = "connected")
            )
        )

        val switchable = SourceRepository.buildSwitchableHomeSources(
            config = cfg,
            quarkLoggedIn = true,
            net115LoggedIn = true
        )

        assertEquals(1, switchable.size)
        assertEquals(LOCAL_LIBRARY_SOURCE_ID, switchable.first().id)
        assertFalse(SourceRepository.shouldShowSourceCapsule(switchable))
    }

    @Test
    fun capsuleShownWithOneLocalAndOneEmbyOrTwoEmbyOnly() {
        val oneEmbyCfg = AppConfig(
            sources = listOf(SourceRecord(id = "e1", type = "emby", name = "Emby A", status = "connected"))
        )
        val withLocal = SourceRepository.buildSwitchableHomeSources(oneEmbyCfg, quarkLoggedIn = true, net115LoggedIn = false)
        assertEquals(2, withLocal.size)
        assertTrue(SourceRepository.shouldShowSourceCapsule(withLocal))

        val twoEmbyCfg = AppConfig(
            sources = listOf(
                SourceRecord(id = "e1", type = "emby", name = "Emby A", status = "connected"),
                SourceRecord(id = "e2", type = "emby", name = "Emby B", status = "connected")
            )
        )
        val embyOnly = SourceRepository.buildSwitchableHomeSources(twoEmbyCfg, quarkLoggedIn = false, net115LoggedIn = false)
        assertEquals(listOf("emby:e1", "emby:e2"), embyOnly.map { it.id })
        assertTrue(SourceRepository.shouldShowSourceCapsule(embyOnly))
    }

    @Test
    fun resolveActiveSourceIdFallsBackWhenMissing() {
        val cfg = AppConfig(
            sources = listOf(SourceRecord(id = "e1", type = "emby", name = "Emby A", status = "connected"))
        )
        val switchable = SourceRepository.buildSwitchableHomeSources(cfg, quarkLoggedIn = true, net115LoggedIn = false)

        assertEquals("emby:e1", SourceRepository.resolveActiveSourceId("emby:e1", switchable))
        assertEquals(LOCAL_LIBRARY_SOURCE_ID, SourceRepository.resolveActiveSourceId("emby:deleted", switchable))
    }

    @Test
    fun gridColumnsAndWrappingMatch1080pBudget() {
        val cols = SourceRepository.computeGridColumns(availableWidthDp = 1792f, cardWidthDp = 300f, gapDp = 24f)
        assertEquals(5, cols)

        val wrapped = (1..7).toList().chunked(cols)
        assertEquals(listOf(listOf(1, 2, 3, 4, 5), listOf(6, 7)), wrapped)
    }

    @Test
    fun sourceRecordDefaultPortForEmbyIs8096() {
        assertEquals(8096, SourceRecord.defaultPortFor("emby"))
    }
}
