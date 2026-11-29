package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class DiagnosticPresentationTest {
    @Test fun jitterRequiresTwoSuccessfulMeasurements() {
        assertFalse(DiagnosticPresentation.hasJitter(emptyList()))
        assertFalse(DiagnosticPresentation.hasJitter(listOf(-1, 25, -1)))
        assertTrue(DiagnosticPresentation.hasJitter(listOf(25, -1, 30)))
    }
    @Test fun targetRejectsInvalidPortsAndHeaderControlCharacters() {
        assertTrue(DiagnosticPresentation.validGameTarget("http://example.org:8080/health"))
        assertTrue(DiagnosticPresentation.validGameTarget("example.org"))
        for (invalid in listOf("", "example.org:0", "example.org:65536", "http://example.org/a\r\nX-Test: bad", "http:///path")) {
            assertFalse(invalid, DiagnosticPresentation.validGameTarget(invalid))
        }
    }
}
