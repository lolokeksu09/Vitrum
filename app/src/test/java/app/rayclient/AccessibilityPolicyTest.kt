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
}
