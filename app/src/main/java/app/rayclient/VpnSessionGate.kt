package app.rayclient

/** One generation and one lock for session-owned commits; do not hold it during DNS or probes. */
internal class VpnSessionGate {
    val lock = Any()
    @Volatile var generation: Int = 0
        private set

    fun advance(): Int = synchronized(lock) { ++generation }

    fun commit(expected: Int, action: () -> Unit): Boolean = synchronized(lock) {
        if (generation != expected) false
        else { action(); true }
    }
}

internal class ObsoleteVpnSession : IllegalStateException()

/** Owns only the watcher/monitor threads. START/STOP lifecycle commands remain serialized separately. */
internal class VpnSessionWorkers {
    private val threads = mutableSetOf<Thread>()

    @Synchronized fun start(name: String, work: () -> Unit) {
        val thread = Thread({
            try { work() }
            finally { synchronized(this) { threads.remove(Thread.currentThread()) } }
        }, name)
        threads += thread
        thread.start()
    }

    @Synchronized fun cancel() {
        threads.forEach { it.interrupt() }
        threads.clear()
    }
}
