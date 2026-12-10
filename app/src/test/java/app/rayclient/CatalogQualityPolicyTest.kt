package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class CatalogQualityPolicyTest {
    @Test fun missingAndZeroAreNotSuccessfulMeasurements() {
        for (ping in listOf(null, 0)) {
            assertEquals(CatalogPingKind.UNKNOWN, CatalogQualityPolicy.kind(ping))
            assertEquals("Нет данных", CatalogQualityPolicy.label(ping))
        }
    }

    @Test fun pendingFailureAndSuccessRemainDistinct() {
        assertEquals(CatalogPingKind.MEASURING, CatalogQualityPolicy.kind(-2))
        assertEquals("Замер…", CatalogQualityPolicy.label(-2))
        assertEquals(CatalogPingKind.FAILED, CatalogQualityPolicy.kind(-1))
        assertEquals("Нет ответа", CatalogQualityPolicy.label(-1))
        assertEquals(CatalogPingKind.MEASURED, CatalogQualityPolicy.kind(48))
        assertEquals("Задержка · 48 мс", CatalogQualityPolicy.label(48))
    }
}
