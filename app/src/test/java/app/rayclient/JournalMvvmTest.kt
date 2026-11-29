package app.rayclient

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class JournalMvvmTest {
    private val settings = JournalSettings(true, false, "Main")
    private fun entry(host: String, out: Int, count: Int = 1, last: Long = 1) =
        ConnEntry(host, false, 443, "tcp", out, count, last, false)

    @Test fun groupedRowsAndTotalsComeFromTheSameSnapshot() {
        val input = listOf(entry("api.example.com", 0, 3), entry("cdn.example.com", 0, 2, 5), entry("other.net", 2, 4))
        val ui = JournalProjection.build(input, emptyList(), settings, JournalSelection(filter = 1))
        assertEquals(2, ui.all.size)
        assertEquals(listOf(5, 0, 4), ui.totals)
        assertEquals("example.com", ui.rows.single().host)
        assertEquals(5, ui.rows.single().count)
        assertEquals(3, input.first().count)
    }

    @Test fun publishedEntriesAreNotMutatedBySubsequentLogWrites() {
        ConnLog.clear()
        try {
            val p = ParsedConn("example.com", 443, "tcp", 0, false)
            ConnLog.add(p, 1)
            val first = ConnLog.snapshots.value
            ConnLog.add(p, 2)
            assertEquals(1, first.single().count)
            assertEquals(2, ConnLog.snapshots.value.single().count)
        } finally { ConnLog.clear() }
    }

    @Test fun stoppedReaderAndPreClearBatchCannotPublish() {
        assertTrue(ConnLog.mayPublish(7, 7, 3, 3))
        assertFalse(ConnLog.mayPublish(7, 8, 3, 3))
        assertFalse(ConnLog.mayPublish(7, 7, 3, 4))
    }

    @Test fun viewModelReactsToRepositoryAndDelegatesActions() = runBlocking<Unit> {
        val source = object : JournalRepository {
            override val traffic = MutableStateFlow(listOf(entry("api.example.com", 0), entry("other.net", 1)))
            override val events = MutableStateFlow(emptyList<VpnEvent>())
            override val settings = MutableStateFlow(this@JournalMvvmTest.settings)
            var added: ConnEntry? = null
            override fun currentSettings() = settings.value
            override fun setLogging(enabled: Boolean) { settings.value = settings.value.copy(logging = enabled) }
            override fun clearTraffic() { traffic.value = emptyList() }
            override fun clearEvents() { events.value = emptyList() }
            override fun addRule(entry: ConnEntry, wholeDomain: Boolean, action: Int) { added = entry }
        }
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val vm = JournalViewModel(source, scope)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { vm.state.collect {} }
        try {
            withTimeout(3000) {
                vm.selectFilter(2)
                val filtered = vm.state.first { it.selection.filter == 2 }
                assertEquals("other.net", filtered.rows.single().host)
                vm.addRule(filtered.rows.single(), true, 0)
                assertEquals("other.net", source.added?.host)
                source.events.value = listOf(VpnEvent(VpnEventType.NETWORK_LOST, 1000))
                assertEquals(1, vm.state.first { it.events.isNotEmpty() }.summary.networkLosses)
                vm.setLogging(false)
                vm.state.first { !it.settings.logging }
                vm.clear(0)
                vm.state.first { it.all.isEmpty() }
                vm.clear(1)
                vm.state.first { it.events.isEmpty() }
                vm.reset()
                vm.state.first { it.selection == JournalSelection() }
            }
        } finally { collector.cancel(); scope.cancel() }
    }

    @Test fun rootNavigationClosesSheetWhenSwitchingPrimaryDestination() {
        val vm = RootViewModel(RootNavigationState(1, true))
        vm.selectTab(0)
        assertEquals(RootNavigationState(0, false), vm.state.value)
        vm.showServers(true)
        assertEquals(RootNavigationState(0, true), vm.state.value)
        vm.back()
        assertEquals(RootNavigationState(0, false), vm.state.value)
    }
}
