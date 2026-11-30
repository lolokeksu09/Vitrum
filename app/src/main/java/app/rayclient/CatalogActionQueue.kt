package app.rayclient

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Process-scoped FIFO: accepted edits survive screen recreation, not process death. */
internal class CatalogActionQueue(capacity: Int = 32, threadName: String = "vitrum-catalog-io", private val onFailure: () -> Unit) : AutoCloseable {
    private val worker = ThreadPoolExecutor(1, 1, 30L, TimeUnit.SECONDS,
        ArrayBlockingQueue<Runnable>(capacity), { task -> Thread(task, threadName) })
        .apply { allowCoreThreadTimeOut(true) }

    fun submit(action: () -> Unit): Boolean = try {
        worker.execute {
            try { action() } catch (_: Exception) { onFailure() }
        }
        true
    } catch (_: RejectedExecutionException) {
        false
    }

    override fun close() { worker.shutdown() }
}
