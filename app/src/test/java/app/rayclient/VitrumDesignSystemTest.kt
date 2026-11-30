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
        }
    }
    @Test fun actionPairsStackForNarrowWidthOrLargeFonts() {
        assertFalse(VitrumAdaptiveLayout.stackActions(320f, 1f))
        assertTrue(VitrumAdaptiveLayout.stackActions(280f, 1f))
        assertTrue(VitrumAdaptiveLayout.stackActions(360f, 1.5f))
        assertTrue(VitrumAdaptiveLayout.stackActions(600f, 2f))
        assertFalse(VitrumAdaptiveLayout.stackActions(300f, 1.29f))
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
