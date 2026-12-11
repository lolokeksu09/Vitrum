package app.rayclient

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class HomeStateStreamsTest {
    private fun source(status: String) = HomeSource(
        HomeConnection(false, false, false, false, false, 0, null, 1, ""),
        status, "", null, false, null, false, false, null, "",
        emptyList(), emptyList(), 0, 0, null)

    @Test fun unusedDashboardDoesNotReadRepositoryOrBuildFlow() = runBlocking<Unit> {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            HomeStateStreams(scope, { error("eager read") }, { error("eager flow") },
                MutableStateFlow(false), { 1000L })
        } finally { scope.cancel() }
    }

    @Test fun firstAccessUsesOneCurrentSeedAndKeepsLiveUpdates() = runBlocking<Unit> {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            var reads = 0
            var flows = 0
            val updates = MutableStateFlow(source("initial"))
            val busy = MutableStateFlow(false)
            val streams = HomeStateStreams(scope, { reads++; updates.value }, { flows++; updates }, busy, { 1000L })
            updates.value = source("before opening")
            busy.value = true
            val state = streams.state
            assertEquals(1, reads)
            assertEquals(1, flows)
            assertEquals("before opening", state.value.source.status)
            assertTrue(state.value.ipBusy)
            assertSame(state, streams.state)
            updates.value = source("latest")
            busy.value = false
            withTimeout(5000) { state.first { it.source.status == "latest" && !it.ipBusy } }
            assertEquals(1, reads)
        } finally { scope.cancel() }
    }
}
