package app.rayclient

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class OwnedDnsObservationTest {
    @Test fun noKeyObservationUntilInspectionAndStopsAfterReset() = runBlocking {
        withTimeout(5000) {
            val key = DnsInspectionKey("profile", emptyList(), emptyList(), 1L)
            val result = DnsInspection(null, null, AndroidPrivateDnsMode.UNKNOWN)
            val keys = MutableStateFlow(key)
            val inspection = MutableStateFlow<OwnedDnsInspection?>(null)
            val observed = Channel<DnsInspection?>(Channel.UNLIMITED)
            val started = CompletableDeferred<Unit>()
            val stopped = CompletableDeferred<Unit>()
            val job = launch {
                inspection.observeOwnedDns {
                    flow {
                        started.complete(Unit)
                        try { emitAll(keys) } finally { stopped.complete(Unit) }
                    }
                }.collect { observed.send(it) }
            }
            try {
                assertNull(observed.receive())
                assertFalse(started.isCompleted)
                inspection.value = OwnedDnsInspection(result, key)
                assertEquals(result, observed.receive())
                assertTrue(started.isCompleted)
                keys.value = key.copy(token = 2L)
                assertNull(observed.receive())
                inspection.value = null
                stopped.await()
                assertNull(observed.receive())
            } finally { job.cancelAndJoin(); observed.cancel() }
        }
    }
}
