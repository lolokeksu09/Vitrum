package app.rayclient

import java.util.concurrent.atomic.AtomicBoolean

/** A stopped periodic execution cannot become current again if a setting is re-enabled.
 * This is cooperative: an already-blocking provider call retains its existing timeout. */
internal class PeriodicWorkLifetime(private val active: () -> Boolean) {
    private val retired = AtomicBoolean(false)

    fun allowed(): Boolean {
        if (retired.get()) return false
        if (!active()) retired.set(true)
        return !retired.get()
    }

    fun <T> forEach(items: Iterable<T>, action: (T) -> Unit) {
        for (item in items) {
            if (!allowed()) break
            action(item)
        }
    }
}

/** Only identical automatic requests coalesce. A different configuration can still
 * be submitted, and the underlying resource owner keeps its existing serialization.
 * The reservation survives until the action finishes, even when it fails. */
internal class MaintenanceSingleFlight<K>(
    private val launch: (Runnable) -> Unit = { Thread(it, "VitrumAutoMaintenance").start() }
) {
    private val running = HashMap<K, Any>()

    private fun release(key: K, owner: Any) = synchronized(running) {
        if (running[key] === owner) running.remove(key)
        Unit
    }

    fun submit(key: K, action: () -> Unit): Boolean {
        val owner = Any()
        synchronized(running) {
            if (running.containsKey(key)) return false
            running[key] = owner
        }
        return try {
            launch(Runnable {
                try { action() }
                finally { release(key, owner) }
            })
            true
        } catch (_: Exception) {
            release(key, owner)
            false
        }
    }
}
