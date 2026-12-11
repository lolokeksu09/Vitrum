package app.rayclient

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class QrImageImportTest {
    @Test fun replacementSuppressesLateOldResult() = runBlocking<Unit> {
        val owner = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val importer = QrImageImport(owner, Dispatchers.Default)
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val seen = mutableListOf<String?>()
            val old = importer.submit({
                withContext(NonCancellable) {
                    entered.complete(Unit)
                    release.await()
                    "old"
                }
            }) { seen += it }
            withTimeout(5000) { entered.await() }
            val latest = importer.submit({ "new" }) { seen += it }
            try { withTimeout(5000) { latest.join() } }
            finally { release.complete(Unit) }
            withTimeout(5000) { old.join() }
            assertEquals(listOf("new"), seen)
        } finally { owner.cancel() }
    }

    @Test fun externalInputInvalidatesPendingImageWithoutPublishingAnError() = runBlocking<Unit> {
        val owner = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val importer = QrImageImport(owner, Dispatchers.Default)
            val entered = CompletableDeferred<Unit>()
            val pending = CompletableDeferred<String?>()
            val job = importer.submit({ entered.complete(Unit); pending.await() }) { fail("obsolete publication") }
            withTimeout(5000) { entered.await() }
            importer.invalidate()
            withTimeout(5000) { job.join() }
            assertTrue(job.isCancelled)
        } finally { owner.cancel() }
    }

    @Test fun decodeFailurePublishesNullAndNextRequestCanSucceed() = runBlocking<Unit> {
        val owner = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val importer = QrImageImport(owner, Dispatchers.Default)
            val seen = mutableListOf<String?>()
            withTimeout(5000) {
                importer.submit({ throw java.io.IOException("fixture") }) { seen += it }.join()
                importer.submit({ "valid" }) { seen += it }.join()
            }
            assertEquals(listOf(null, "valid"), seen)
        } finally { owner.cancel() }
    }

    @Test fun ownerCancellationRetiresPendingDecode() = runBlocking<Unit> {
        val owner = CoroutineScope(coroutineContext + SupervisorJob())
        val importer = QrImageImport(owner, Dispatchers.Default)
        val entered = CompletableDeferred<Unit>()
        val pending = CompletableDeferred<String?>()
        try {
            val job = importer.submit({ entered.complete(Unit); pending.await() }) { fail("retired owner published") }
            withTimeout(5000) { entered.await() }
            owner.cancel()
            withTimeout(5000) { job.join() }
            assertTrue(job.isCancelled)
        } finally { owner.cancel() }
    }
}
