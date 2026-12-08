package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class AccessibilityPolicyTest {
    @Test fun progressValuesAreFiniteAndBounded() {
        assertEquals(0f, UiValuePolicy.fraction(Float.NaN), 0f)
        assertEquals(0f, UiValuePolicy.fraction(Float.NEGATIVE_INFINITY), 0f)
        assertEquals(1f, UiValuePolicy.fraction(Float.POSITIVE_INFINITY), 0f)
        assertEquals(1f, UiValuePolicy.fraction(2f), 0f)
        assertEquals(.5f, UiValuePolicy.fraction(.5f), 0f)
    }
    @Test fun searchNormalizesRussianYoAndWhitespace() {
        assertTrue(SettingsSearch.matches("  отчет   темная ", "Тёмная тема", "Отчёт"))
        assertFalse(SettingsSearch.matches("отчет сервер", "Тёмная тема", "Отчёт"))
    }

    @Test fun headerActionsStackOnCompactWidthOrLargeFont() {
        assertTrue(UiValuePolicy.stackHeaderActions(320f, 1f))
        assertTrue(UiValuePolicy.stackHeaderActions(600f, 1.3f))
        assertFalse(UiValuePolicy.stackHeaderActions(360f, 1f))
        assertFalse(UiValuePolicy.stackHeaderActions(600f, 1.29f))
    }

    @Test fun enlargedTextRemovesDetailLineLimit() {
        assertEquals(1, UiValuePolicy.detailLines(1f, 1))
        assertEquals(2, UiValuePolicy.detailLines(1.29f, 2))
        assertEquals(Int.MAX_VALUE, UiValuePolicy.detailLines(1.3f, 1))
        assertEquals(Int.MAX_VALUE, UiValuePolicy.detailLines(2f, 2))
    }
}
