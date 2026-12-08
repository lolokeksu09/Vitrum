package app.rayclient

/** One generation and one lock for session-owned commits; do not hold it during DNS or probes. */
internal class VpnSessionGate {
    val lock = Any()
    @Volatile var generation: Int = 0
        private set

    fun advance(): Int = synchronized(lock) { ++generation }

    /** Invalidate the failed generation before its terminal cleanup. New commands cannot
     * enter until cleanup returns, and old workers cannot publish even during cleanup. */
    fun retire(expected: Int, cleanup: (Int) -> Unit): Boolean = synchronized(lock) {
        if (generation != expected) false
        else {
            cleanup(++generation)
            true
        }
    }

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
        try {
            thread.start()
        } catch (e: RuntimeException) {
            threads.remove(thread)
            throw e
        }
    }

    @Synchronized fun cancel() {
        // A watcher may initiate its own terminal cleanup. Do not interrupt that
        // caller while it stops the native process or saves the final counters.
        val caller = Thread.currentThread()
        threads.forEach { if (it !== caller) it.interrupt() }
        threads.clear()
    }
}
