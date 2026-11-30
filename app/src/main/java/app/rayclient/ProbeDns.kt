package app.rayclient

import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.FutureTask
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Bounded shared resolver for probes only. Stuck platform DNS cannot spawn unlimited threads. */
internal class ProbeDns(private val lookup: (String) -> String?, private val workers: Int = 4) {
    private val pool = ThreadPoolExecutor(workers, workers, 30L, TimeUnit.SECONDS,
        ArrayBlockingQueue<Runnable>(32), { r -> Thread(r, "VitrumProbeDns").apply { isDaemon = true } })
        .apply { allowCoreThreadTimeOut(true) }

    internal fun queuedCount(): Int = pool.queue.size

    fun resolve(names: Set<String>, timeoutMs: Long, active: () -> Boolean): Map<String, String> {
        val queue = names.iterator()
        val completion = LinkedBlockingQueue<FutureTask<Pair<String, String?>>>()
        val pending = HashSet<FutureTask<Pair<String, String?>>>()
        val result = HashMap<String, String>()
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        fun submit(): Boolean {
            if (!queue.hasNext() || !active() || System.nanoTime() >= deadline) return false
            val name = queue.next()
            // Queue the actual FutureTask, not ExecutorCompletionService's wrapper.
            // Cancellation can then remove the exact pending runnable immediately.
            val task = object : FutureTask<Pair<String, String?>>(
                java.util.concurrent.Callable { name to runCatching { lookup(name) }.getOrNull() }) {
                override fun done() { completion.offer(this) }
            }
            return try {
                pool.execute(task)
                pending += task
                true
            } catch (_: RejectedExecutionException) { false }
        }
        try {
            repeat(workers) { submit() }
            while (pending.isNotEmpty() && active()) {
                val remaining = deadline - System.nanoTime()
                if (remaining <= 0) break
                val done = completion.poll(minOf(remaining, TimeUnit.MILLISECONDS.toNanos(100)), TimeUnit.NANOSECONDS) ?: continue
                pending.remove(done)
                runCatching { done.get() }.getOrNull()?.let { (name, value) -> if (value != null) result[name] = value }
                submit()
            }
        } finally {
            pending.forEach { task ->
                task.cancel(true)
                pool.remove(task)
            }
        }
        return if (active()) result else emptyMap()
    }
    companion object {
        val shared = ProbeDns({ host -> InetAddress.getAllByName(host).let { a ->
            (a.firstOrNull { it is Inet4Address } ?: a.first()).hostAddress
        } })
    }
}
