package app.rayclient

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class DiagnosticStateStreamsTest {
    private val session = ProbeSession(null, 0, 0, "", false)
    private fun full(log: String = "") = DiagnosticUiState(
        null, false, null, null, false, false, emptyMap(), emptyList(), null, session, log)
    private fun result(period: AppTraffic.Period) = AppTraffic.Result(emptyList(), true, period)

    @Test fun trafficOnlyNeverReadsOrCollectsFullDiagnostics() = runBlocking<Unit> {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        var fullReads = 0
        var fullCollections = 0
        val traffic = MutableStateFlow(DiagnosticAppTrafficState(null, false))
        val fullUpdates = MutableStateFlow(full())
        val streams = DiagnosticStateStreams(scope, { fullReads++; fullUpdates.value },
            flow { fullCollections++; fullUpdates.collect { emit(it) } }, { traffic.value }, traffic, flowOf(null))
        assertEquals(0, fullReads)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { streams.traffic.collect {} }
        try {
            withTimeout(5000) {
                traffic.value = DiagnosticAppTrafficState(null, true)
                streams.traffic.first { it.appTrafficBusy }
                val report = result(AppTraffic.Period.WEEK)
                fullUpdates.value = full("unrelated journal update")
                traffic.value = DiagnosticAppTrafficState(report, false)
                assertSame(report, streams.traffic.first { it.appTraffic === report }.appTraffic)
                assertFalse(streams.traffic.value.appTrafficBusy)
                assertEquals(0, fullReads)
                assertEquals(0, fullCollections)
            }
        } finally { collector.cancelAndJoin(); scope.cancel() }
    }

    @Test fun fullDiagnosticsStartsIndependentlyAndStillPublishesUpdates() = runBlocking<Unit> {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        var trafficReads = 0
        var fullReads = 0
        val fullUpdates = MutableStateFlow(full())
        val traffic = MutableStateFlow(DiagnosticAppTrafficState(null, false))
        val streams = DiagnosticStateStreams(scope, { fullReads++; fullUpdates.value }, fullUpdates,
            { trafficReads++; traffic.value }, traffic, flowOf(null))
        assertEquals(0, fullReads)
        assertSame(streams.full, streams.full)
        assertEquals(1, fullReads)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { streams.full.collect {} }
        try {
            withTimeout(5000) {
                fullUpdates.value = full("new log")
                assertEquals("new log", streams.full.first { it.logTail == "new log" }.logTail)
                assertEquals(0, trafficReads)
            }
        } finally { collector.cancelAndJoin(); scope.cancel() }
    }

    @Test fun leavingTrafficStopsUpstreamAndReopeningReadsLatestResult() = runBlocking<Unit> {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val traffic = MutableStateFlow(DiagnosticAppTrafficState(null, false))
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val upstream = flow {
            try { started.complete(Unit); traffic.collect { emit(it) } }
            finally { stopped.complete(Unit) }
        }
        val streams = DiagnosticStateStreams(scope, { error("full diagnostics not requested") },
            flow { error("full stream not requested") }, { traffic.value }, upstream, flowOf(null))
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { streams.traffic.collect {} }
        try {
            withTimeout(5000) { started.await() }
            collector.cancelAndJoin()
            withTimeout(5000) { stopped.await() }
            val report = result(AppTraffic.Period.MONTH)
            traffic.value = DiagnosticAppTrafficState(report, false)
            withTimeout(5000) {
                assertSame(report, streams.traffic.first { it.appTraffic === report }.appTraffic)
            }
        } finally { collector.cancelAndJoin(); scope.cancel() }
    }

    @Test fun rootReportDoesNotInitializeOrCollectFullDiagnosticsOrAppTraffic() = runBlocking<Unit> {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val pending = MutableStateFlow<String?>(null)
        val streams = DiagnosticStateStreams(scope, { error("full diagnostics not requested") },
            flow { error("full diagnostics not collected") },
            { error("app traffic not requested") }, flow { error("app traffic not collected") }, pending)
        val observed = MutableStateFlow<String?>(null)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { streams.reports.collect { observed.value = it } }
        try {
            withTimeout(5000) {
                pending.value = "completed after leaving settings"
                assertEquals(pending.value, observed.first { it != null })
                pending.value = null
                observed.first { it == null }
                pending.value = "new report"
                assertEquals("new report", observed.first { it != null })
            }
        } finally { collector.cancelAndJoin(); scope.cancel() }
    }

    @Test fun rootReportRechecksGenerationAndRejectsObsoleteOwner() = runBlocking<Unit> {
        val generation = EvidenceGeneration()
        val original = session.copy(token = generation.token, link = "fixture")
        val owner = DiagnosticOwner(original, original.link)
        val observed = MutableStateFlow<String?>(null)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            generation.observe {
                flowOf(visibleDiagnosticReport("fixture report", owner, false) {
                    original.copy(token = generation.token)
                })
            }.collect { observed.value = it }
        }
        try {
            withTimeout(5000) {
                assertEquals("fixture report", observed.first { it != null })
                generation.advance()
                observed.first { it == null }
            }
        } finally { collector.cancelAndJoin() }
    }
}
