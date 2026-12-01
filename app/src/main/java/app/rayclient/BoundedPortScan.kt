package app.rayclient

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** At most one task per worker, even for the full 65,535-port inventory. */
internal object BoundedPortScan {
    fun scan(ports: List<Int>, workers: Int = 64, allowed: () -> Boolean = { true }, probe: (Int) -> Boolean): List<Int> {
        requireDiagnosticActive(allowed)
        require(workers > 0)
        if (ports.isEmpty()) return emptyList()
        val count = minOf(workers, ports.size)
        val cursor = AtomicInteger()
        val pool = Executors.newFixedThreadPool(count)
        try {
            val results = pool.invokeAll(List(count) {
                Callable {
                    val open = ArrayList<Int>()
                    while (!Thread.currentThread().isInterrupted && allowed()) {
                        val index = cursor.getAndIncrement()
                        if (index >= ports.size) break
                        val port = ports[index]
                        if (!allowed()) break
                        if (probe(port)) open += port
                    }
                    open
                }
            })
            requireDiagnosticActive(allowed)
            return results.flatMap { it.get() }.sorted()
        } finally { pool.shutdownNow() }
    }
}
