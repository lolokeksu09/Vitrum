package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class ShieldAuxEvidenceTest {
    private val session = ProbeSession("a", 100, 7, "/synthetic.sock", true)
    @Test fun traceRequiresSameReadySessionAndEvidenceGeneration() {
        val trace = TraceResult(emptyList(), 1000, 100, 7)
        assertTrue(ShieldAuxEvidence.traceCurrent(trace, session))
        assertFalse(ShieldAuxEvidence.traceCurrent(trace, session.copy(token = 8)))
        assertFalse(ShieldAuxEvidence.traceCurrent(trace, session.copy(since = 101)))
        assertFalse(ShieldAuxEvidence.traceCurrent(trace, session.copy(ready = false)))
        assertFalse(ShieldAuxEvidence.traceCurrent(TraceResult(emptyList(), 1000, 100), session))
    }

}
