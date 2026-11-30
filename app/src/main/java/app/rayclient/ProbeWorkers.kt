package app.rayclient

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Fixed workers consume indices; no queued task per server. */
internal object ProbeWorkers {
    fun <T> forEach(items: List<T>, workers: Int, action: (T) -> Unit) {
        require(workers > 0)
        if (items.isEmpty()) return
        val count = minOf(workers, items.size)
        val cursor = AtomicInteger()
        val pool = Executors.newFixedThreadPool(count)
        try {
            pool.invokeAll(List(count) {
                Callable {
                    while (!Thread.currentThread().isInterrupted) {
                        val index = cursor.getAndIncrement()
                        if (index >= items.size) break
                        action(items[index])
                    }
                }
            }).forEach { it.get() }
        } finally { pool.shutdownNow() }
    }
}

/** Auto plans have no single host/port; use one comparable HTTP method for a mixed catalog. */
internal object CatalogPingPolicy {
    fun effectiveMode(requested: Int, hasAuto: Boolean): Int =
        if (hasAuto && requested in 0..1) 2 else requested
}

/** Exclusive reservation shared by foreground and background server measurements. */
internal class ProbeLease {
    private val active = AtomicBoolean(false)
    fun acquire(): Boolean = active.compareAndSet(false, true)
    fun release() { active.set(false) }
}

internal object ProbeCandidateOrder {
    fun <T> choose(items: List<T>, favorite: (T) -> Boolean, rank: (T) -> Double, limit: Int): List<T> {
        data class Candidate<T>(val item: T, val favorite: Boolean, val rank: Double)
        return items.map { Candidate(it, favorite(it), rank(it)) }
            .sortedWith(compareByDescending<Candidate<T>> { it.favorite }.thenByDescending { it.rank })
            .take(limit).map { it.item }
    }
}

/** One scheduling policy for latency, game and throughput. Serial throughput never overlaps. */
internal object ProbeDispatch {
    fun <T> run(
        items: List<T>, isAuto: (T) -> Boolean, workers: Int,
        ordinary: (List<T>, Int) -> Unit, auto: (T) -> Unit
    ) {
        require(workers > 0)
        val (plans, links) = items.partition(isAuto)
        if (links.isNotEmpty()) ordinary(links, workers)
        if (workers == 1) plans.forEach(auto)
        else ProbeWorkers.forEach(plans, minOf(workers, 2), auto)
    }
}
