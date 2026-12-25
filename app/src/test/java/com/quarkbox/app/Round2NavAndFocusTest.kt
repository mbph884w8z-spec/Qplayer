package com.quarkbox.app

import com.quarkbox.app.ui.screens.DetailFocusRestore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Round2NavAndFocusTest {

    @Test
    fun heroToken_matchesOnlyHeroAndExtractsNoItemId() {
        val tok = DetailFocusRestore.forHero()
        assertTrue(DetailFocusRestore.isHero(tok))
        assertNull(DetailFocusRestore.matchRecent(tok))
        assertNull(DetailFocusRestore.matchCategory(tok, "电影"))
        assertNull(DetailFocusRestore.matchWall(tok))
        assertNull(DetailFocusRestore.extractItemId(tok))
        assertFalse(DetailFocusRestore.isHero("recent:m1"))
    }

    @Test
    fun categoryTokens_disambiguateSameItemAcrossRows() {
        val fromMovieRow = DetailFocusRestore.forCategory("电影", "m123")
        val from4kRow = DetailFocusRestore.forCategory("4K / HDR", "m123")

        assertEquals("m123", DetailFocusRestore.matchCategory(fromMovieRow, "电影"))
        assertNull(DetailFocusRestore.matchCategory(fromMovieRow, "4K / HDR"))
        assertNull(DetailFocusRestore.matchRecent(fromMovieRow))

        assertEquals("m123", DetailFocusRestore.matchCategory(from4kRow, "4K / HDR"))
        assertNull(DetailFocusRestore.matchCategory(from4kRow, "电影"))

        assertEquals("m123", DetailFocusRestore.extractItemId(fromMovieRow))
        assertEquals("m123", DetailFocusRestore.extractItemId(from4kRow))
    }

    @Test
    fun recentWallAndEmbyTokens_roundTripCleanly() {
        val recent = DetailFocusRestore.forRecent("r1")
        assertEquals("r1", DetailFocusRestore.matchRecent(recent))
        assertEquals("r1", DetailFocusRestore.extractItemId(recent))

        val wall = DetailFocusRestore.forWall("w1")
        assertEquals("w1", DetailFocusRestore.matchWall(wall))
        assertEquals("w1", DetailFocusRestore.extractItemId(wall))

        val embyRow = DetailFocusRestore.forEmbyRow("view-movies", "ep:99")
        assertEquals("ep:99", DetailFocusRestore.matchEmbyRow(embyRow, "view-movies"))
        assertNull(DetailFocusRestore.matchEmbyRow(embyRow, "view-tv"))
        assertEquals("ep:99", DetailFocusRestore.extractItemId(embyRow))

        val embyResume = DetailFocusRestore.forEmbyResume("res-7")
        assertEquals("res-7", DetailFocusRestore.matchEmbyResume(embyResume))
        assertEquals("res-7", DetailFocusRestore.extractItemId(embyResume))
    }
}
