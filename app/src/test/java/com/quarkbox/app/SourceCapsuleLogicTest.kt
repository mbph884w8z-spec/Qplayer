package com.quarkbox.app

import com.quarkbox.app.ui.components.SourceCapsuleFocusLogic
import com.quarkbox.app.ui.components.SourceCapsuleFocusLogic.TopLeftNavTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceCapsuleLogicTest {

    @Test
    fun leftmostTabLeftEntersCapsuleWhenVisible() {
        assertEquals(
            TopLeftNavTarget.CAPSULE to -1,
            SourceCapsuleFocusLogic.onNavTabLeft(tabIndex = 0, tabCount = 4, capsuleVisible = true)
        )
    }

    @Test
    fun leftmostTabLeftWrapsWhenCapsuleHidden() {
        assertEquals(
            TopLeftNavTarget.TAB to 3,
            SourceCapsuleFocusLogic.onNavTabLeft(tabIndex = 0, tabCount = 4, capsuleVisible = false)
        )
    }

    @Test
    fun nonLeftmostTabLeftMovesToPreviousTab() {
        assertEquals(
            TopLeftNavTarget.TAB to 1,
            SourceCapsuleFocusLogic.onNavTabLeft(tabIndex = 2, tabCount = 4, capsuleVisible = true)
        )
    }

    @Test
    fun capsuleKeysFollowFocusChainContract() {
        assertEquals(
            TopLeftNavTarget.TAB to 0,
            SourceCapsuleFocusLogic.onCapsuleKey("right", currentTabIndex = 0)
        )
        assertEquals(
            TopLeftNavTarget.HERO to -1,
            SourceCapsuleFocusLogic.onCapsuleKey("down", currentTabIndex = 0)
        )
        assertEquals(
            TopLeftNavTarget.NO_OP to -1,
            SourceCapsuleFocusLogic.onCapsuleKey("up", currentTabIndex = 0)
        )
        assertEquals(
            TopLeftNavTarget.NO_OP to -1,
            SourceCapsuleFocusLogic.onCapsuleKey("left", currentTabIndex = 0)
        )
    }

    @Test
    fun sharedScrollFadeOutControlsAlphaAndFocusability() {
        val top = SourceCapsuleFocusLogic.computeBarAlphaAndEnabled(isHomeTab = true, homeScrollProgress = 0f)
        assertEquals(1f, top.first, 0.001f)
        assertTrue(top.second)

        val mid = SourceCapsuleFocusLogic.computeBarAlphaAndEnabled(isHomeTab = true, homeScrollProgress = 0.6f)
        assertEquals(0.4f, mid.first, 0.001f)
        assertFalse(mid.second)

        val bottom = SourceCapsuleFocusLogic.computeBarAlphaAndEnabled(isHomeTab = true, homeScrollProgress = 1.0f)
        assertEquals(0f, bottom.first, 0.001f)
        assertFalse(bottom.second)

        val otherTab = SourceCapsuleFocusLogic.computeBarAlphaAndEnabled(isHomeTab = false, homeScrollProgress = 1.0f)
        assertEquals(1f, otherTab.first, 0.001f)
        assertTrue(otherTab.second)
    }
}
