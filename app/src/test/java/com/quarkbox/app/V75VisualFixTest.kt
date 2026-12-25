package com.quarkbox.app

import com.quarkbox.app.data.EmbyUrlHelper
import com.quarkbox.app.ui.components.SourceSwitcherMenuSizing
import com.quarkbox.app.ui.screens.DetailFocusZone
import com.quarkbox.app.ui.screens.EmbyDetailBackdropBlurPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V75VisualFixTest {

    @Test
    fun embyBackdropBlurPolicy_onlyBlursForEmbyLowerInfo() {
        assertFalse(EmbyDetailBackdropBlurPolicy.shouldBlurBackdrop(isEmbySource = true, DetailFocusZone.TOP_HERO))
        assertFalse(EmbyDetailBackdropBlurPolicy.shouldBlurBackdrop(isEmbySource = true, DetailFocusZone.EPISODES))
        assertTrue(EmbyDetailBackdropBlurPolicy.shouldBlurBackdrop(isEmbySource = true, DetailFocusZone.LOWER_INFO))

        // Local media detail page must never enable Emby blur
        assertFalse(EmbyDetailBackdropBlurPolicy.shouldBlurBackdrop(isEmbySource = false, DetailFocusZone.TOP_HERO))
        assertFalse(EmbyDetailBackdropBlurPolicy.shouldBlurBackdrop(isEmbySource = false, DetailFocusZone.EPISODES))
        assertFalse(EmbyDetailBackdropBlurPolicy.shouldBlurBackdrop(isEmbySource = false, DetailFocusZone.LOWER_INFO))
    }

    @Test
    fun embyBackdropBlurPolicy_timingAndScrimWithinSpec() {
        assertTrue(
            "Crossfade duration should be within 300..400ms",
            EmbyDetailBackdropBlurPolicy.CROSSFADE_DURATION_MS in 300..400
        )
        assertTrue(
            "Dark scrim alpha should be within 0.25..0.35",
            EmbyDetailBackdropBlurPolicy.BLUR_DARK_SCRIM_ALPHA in 0.25f..0.35f
        )
        assertTrue(
            "Blur saturation should preserve backdrop color atmosphere",
            EmbyDetailBackdropBlurPolicy.BLUR_SATURATION >= 0.70f
        )
        assertTrue(
            "Downscale factor should be >= 4 for TV CPU performance",
            EmbyDetailBackdropBlurPolicy.BLUR_DOWNSCALE_FACTOR >= 4
        )
    }

    @Test
    fun sourceSwitcherMenuSizing_respectsMinFloorAnd40PercentScreenCap() {
        assertTrue(SourceSwitcherMenuSizing.MIN_WIDTH_DP >= 128f)
        assertEquals(0.40f, SourceSwitcherMenuSizing.MAX_WIDTH_SCREEN_FRACTION, 0.0001f)

        val tv960Max = SourceSwitcherMenuSizing.maxWidthDp(screenWidthDp = 960, anchorStartDp = 32f)
        assertEquals(384f, tv960Max, 0.01f)

        val tv1920Max = SourceSwitcherMenuSizing.maxWidthDp(screenWidthDp = 1920, anchorStartDp = 64f)
        assertEquals(768f, tv1920Max, 0.01f)

        val narrowMax = SourceSwitcherMenuSizing.maxWidthDp(screenWidthDp = 300, anchorStartDp = 16f)
        assertEquals(SourceSwitcherMenuSizing.MIN_WIDTH_DP, narrowMax, 0.01f)
    }

    @Test
    fun embyAuthHeader_usesQplayerBrandWithoutQuarkBox() {
        val header = EmbyUrlHelper.buildAuthorizationHeader("tv-123", "tok-abc")
        assertTrue(header.contains("Client=\"Qplayer\""))
        assertTrue(header.contains("Version=\"${BuildConfig.VERSION_NAME}\""))
        assertFalse(header.contains("QuarkBox", ignoreCase = true))
    }
}
