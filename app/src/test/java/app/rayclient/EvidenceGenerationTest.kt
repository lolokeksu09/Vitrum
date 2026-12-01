package app.rayclient

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test

class EvidenceGenerationTest {
    @Test fun invalidationRefreshesSnapshotEvenWithoutOtherStateChanges() = runBlocking {
        val generation = EvidenceGeneration()
        val observed = mutableListOf<Long>()
        val first = CompletableDeferred<Unit>()
        val job = launch {
            generation.observe { flowOf(generation.token) }.take(2).collect {
                observed.add(it)
                if (observed.size == 1) first.complete(Unit)
            }
        }
        withTimeout(5000) { first.await() }
        assertEquals(1L, generation.advance())
        withTimeout(5000) { job.join() }
        assertEquals(listOf(0L, 1L), observed)
    }

    @Test fun generationRetainsLatestValueAcrossCollectorGaps() = runBlocking {
        val generation = EvidenceGeneration()
        assertEquals(0L, generation.observe { flowOf(generation.token) }.first())
        generation.advance()
        generation.advance()
        assertEquals(2L, generation.observe { flowOf(generation.token) }.first())
    }

    @Test fun concurrentInvalidationNeverLosesAnIncrement() = runBlocking {
        val generation = EvidenceGeneration()
        val results = java.util.concurrent.ConcurrentLinkedQueue<Long>()
        coroutineScope {
            repeat(8) { launch(Dispatchers.Default) { repeat(100) { results.add(generation.advance()) } } }
        }
        assertEquals(800L, generation.token)
        assertEquals((1L..800L).toList(), results.sorted())
    }

    @Test fun activeCollectorReplacesPreviousSourceOnGenerationChange() = runBlocking {
        val generation = EvidenceGeneration()
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val updated = CompletableDeferred<Unit>()
        val job = launch {
            generation.observe {
                val captured = generation.token
                flow {
                    try {
                        emit(captured)
                        awaitCancellation()
                    } finally {
                        if (captured == 0L) stopped.complete(Unit)
                    }
                }
            }.collect {
                if (it == 0L) started.complete(Unit)
                else if (it == 1L) updated.complete(Unit)
            }
        }
        try {
            withTimeout(5000) { started.await() }
            generation.advance()
            withTimeout(5000) { stopped.await(); updated.await() }
        } finally { job.cancelAndJoin() }
    }
}
