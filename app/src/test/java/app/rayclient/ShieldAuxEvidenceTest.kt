package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class ShieldAuxEvidenceTest {
    private val session = ProbeSession("a", 100, 7, "/synthetic.sock", true)
    private fun net(at: Long = 1000, token: Long = 7) =
        ShieldNet(listOf(443), null, null, "", at, "a", 100, proofToken = token)

    @Test fun expiredOrChangedPortObservationIsNotCurrent() {
        val scan = net()
        assertTrue(ShieldAuxEvidence.portsCurrent(scan, session, 1001))
        assertFalse(ShieldAuxEvidence.portsCurrent(scan, session, 1000 + ShieldEvidencePolicy.MAX_AGE_MS + 1))
        assertFalse(ShieldAuxEvidence.portsCurrent(scan, session.copy(token = 8), 1001))
        assertFalse(ShieldAuxEvidence.portsCurrent(null, session, 1001))
    }

    @Test fun rootPortResultsBelongToExactScanEvenAtSameTime() {
        val scan = net()
        val result = PortOwnersResult(emptyList(), 1001, scan)
        assertTrue(result.belongsTo(scan))
        assertFalse(result.belongsTo(net()))
        assertFalse(result.belongsTo(null))
    }

    @Test fun traceRequiresSameReadySessionAndEvidenceGeneration() {
        val trace = TraceResult(emptyList(), 1000, 100, 7)
        assertTrue(ShieldAuxEvidence.traceCurrent(trace, session))
        assertFalse(ShieldAuxEvidence.traceCurrent(trace, session.copy(token = 8)))
        assertFalse(ShieldAuxEvidence.traceCurrent(trace, session.copy(since = 101)))
        assertFalse(ShieldAuxEvidence.traceCurrent(trace, session.copy(ready = false)))
        assertFalse(ShieldAuxEvidence.traceCurrent(TraceResult(emptyList(), 1000, 100), session))
    }

    @Test fun rootTruthBelongsToExactTraceEvenAtSameTime() {
        val trace = TraceResult(emptyList(), 1000, 100, 7)
        val truth = TruthResult(emptyList(), 1001, trace.at, trace)
        assertTrue(truth.belongsTo(trace))
        assertFalse(truth.belongsTo(TraceResult(emptyList(), 1000, 100, 7)))
        assertFalse(truth.belongsTo(null))
    }
}
