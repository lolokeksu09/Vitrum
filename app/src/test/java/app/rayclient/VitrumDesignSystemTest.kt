package app.rayclient

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.pow

class VitrumDesignSystemTest {
    private fun luminance(value: Long): Double {
        fun channel(shift: Int): Double {
            val x = ((value shr shift) and 255).toDouble() / 255
            return if (x <= 0.04045) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4)
        }
        return channel(16) * 0.2126 + channel(8) * 0.7152 + channel(0) * 0.0722
    }
    private fun assertContrast(a: Long, b: Long) {
        val x = luminance(a); val y = luminance(b)
        assertTrue("Contrast below 4.5:1", (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05) >= 4.5)
    }
    @Test fun paletteTextAndActionsMeetTextContrast() {
        with(VitrumPalette) {
            assertContrast(DARK_TEXT, DARK_BG)
            assertContrast(DARK_MUTED, DARK_SURFACE)
            assertContrast(DARK_ACCENT, DARK_SELECTED)
            assertContrast(DARK_ACCENT, DARK_BG)
            assertContrast(DARK_ON_ACCENT, DARK_ACCENT)
            assertContrast(0xFFFFFFFFL, DARK_ACTION)
            assertContrast(LIGHT_TEXT, LIGHT_BG)
            assertContrast(LIGHT_MUTED, LIGHT_SURFACE)
            assertContrast(LIGHT_ACCENT, LIGHT_SELECTED)
            assertContrast(LIGHT_ON_ACCENT, LIGHT_ACCENT)
            assertContrast(DARK_ERROR, DARK_SELECTED)
            assertContrast(LIGHT_ERROR, LIGHT_SELECTED)
            assertContrast(DARK_MUTED, DARK_SELECTED)
            assertContrast(LIGHT_MUTED, LIGHT_SELECTED)
        }
    }
    @Test fun orbitalControlRespectsMeasuredWidthAndLargeText() {
        // V33–V34 deliberately reduce the decorative diameter; the action remains >=48dp.
        assertEquals(156f, VitrumVisualTokens.orbDiameter(320f, 1f), 0f)
        assertEquals(112f, VitrumVisualTokens.orbDiameter(240f, 1f), 0f)
        assertEquals(112f, VitrumVisualTokens.orbDiameter(600f, 1.5f), 0f)
        assertEquals(112f, VitrumVisualTokens.orbDiameter(320f, 1.3f), 0f)
        assertEquals(100f, VitrumVisualTokens.orbDiameter(100f, 2f), 0f)
        assertEquals(0f, VitrumVisualTokens.orbDiameter(0f, 1f), 0f)
    }

    @Test fun homeLayoutKeepsCompactActionAndImportantStatusExplanations() {
        assertTrue(VitrumVisualTokens.TOUCH_MIN >= 48)
        assertFalse(VitrumVisualTokens.showConnectionSubtitle(HomeVisualMode.OFF))
        for (mode in HomeVisualMode.entries.filter { it != HomeVisualMode.OFF })
            assertTrue(VitrumVisualTokens.showConnectionSubtitle(mode))
        for (width in listOf(320f, 360f, 411f, 600f)) {
            for (scale in listOf(1f, 1.3f, 2f)) {
                val available = width - 2 * (VitrumVisualTokens.PAGE_GUTTER + VitrumVisualTokens.CONTENT_PADDING)
                val diameter = VitrumVisualTokens.orbDiameter(available, scale)
                assertTrue(diameter > 0f && diameter <= available)
                if (scale >= 1.3f) assertTrue(diameter <= VitrumVisualTokens.ORB_COMPACT_MAX)
            }
        }
    }

    @Test fun actionPairsStackForNarrowWidthOrLargeFonts() {
        assertFalse(VitrumAdaptiveLayout.stackActions(320f, 1f))
        assertTrue(VitrumAdaptiveLayout.stackActions(280f, 1f))
        assertTrue(VitrumAdaptiveLayout.stackActions(360f, 1.5f))
        assertTrue(VitrumAdaptiveLayout.stackActions(600f, 2f))
        assertFalse(VitrumAdaptiveLayout.stackActions(300f, 1.29f))
    }
    @Test fun navigationUsesTwoRowsWhenFourLabelsWouldBeTooNarrow() {
        assertFalse(VitrumAdaptiveLayout.twoRowNavigation(393f, 1f))
        assertTrue(VitrumAdaptiveLayout.twoRowNavigation(393f, 1.5f))
        assertFalse(VitrumAdaptiveLayout.twoRowNavigation(440f, 1.5f))
        assertTrue(VitrumAdaptiveLayout.twoRowNavigation(350f, 1.3f))
        assertTrue(VitrumAdaptiveLayout.twoRowNavigation(393f, 2f))
        assertTrue(VitrumAdaptiveLayout.twoRowNavigation(280f, 1f))
        assertFalse(VitrumAdaptiveLayout.twoRowNavigation(700f, 2f))
    }
    @Test fun trafficDashboardAdaptsToNarrowWidthsAndTextScale() {
        assertEquals(680, VitrumAdaptiveLayout.HOME_MAX_WIDTH_DP)
        assertTrue(VitrumAdaptiveLayout.stackTraffic(319f, 1f))
        assertFalse(VitrumAdaptiveLayout.stackTraffic(320f, 1f))
        assertFalse(VitrumAdaptiveLayout.stackTraffic(600f, 1.29f))
        assertTrue(VitrumAdaptiveLayout.stackTraffic(600f, 1.3f))
    }

    @Test fun segmentedChoicesRespectWidthCountAndFontScale() {
        assertFalse(VitrumAdaptiveLayout.stackOptions(320f, 1f, 3))
        assertTrue(VitrumAdaptiveLayout.stackOptions(250f, 1f, 3))
        assertTrue(VitrumAdaptiveLayout.stackOptions(320f, 1f, 4))
        assertTrue(VitrumAdaptiveLayout.stackOptions(320f, 2f, 2))
        assertTrue(VitrumAdaptiveLayout.stackOptions(600f, 1.5f, 3))
        assertFalse(VitrumAdaptiveLayout.stackOptions(600f, 1f, 5))
        assertFalse(VitrumAdaptiveLayout.stackOptions(100f, 2f, 1))
    }
    @Test fun legacyIndicesAndFourDestinationsRemainStable() {
        assertEquals(listOf(0, 2, 3, 1), RootTabs.order)
        assertEquals(1, RootTabs.SETTINGS)
        assertFalse(RootTabs.valid(4))
    }
    @Test fun selectingTabClosesOverlayAndBackReturnsHome() {
        val initial = RootNavigationState(RootTabs.HOME, true)
        val server = RootTabs.select(initial, RootTabs.SERVERS)
        assertFalse(server.servers)
        assertEquals(RootTabs.SERVERS, server.tab)
        assertEquals(RootNavigationState(), RootTabs.back(server))
        assertEquals(RootNavigationState(), RootTabs.back(initial))
    }
}
