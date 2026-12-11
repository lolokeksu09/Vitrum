package app.rayclient

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** UI-owned request slot. Calls and publication are confined to the owner's main scope.
 * The decoder may be blocking; a single IO lane prevents overlapping image allocations.
 * Cancellation suppresses publication even if a provider read cannot stop immediately. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
internal class QrImageImport(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)
) {
    private var request: Job? = null

    fun invalidate() {
        request?.cancel()
        request = null
    }

    fun submit(decode: suspend () -> String?, publish: (String?) -> Unit): Job {
        invalidate()
        return scope.launch {
            val result = try { withContext(io) { decode() } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
            ensureActive()
            publish(result)
        }.also { request = it }
    }
}
