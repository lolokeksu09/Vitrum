package app.rayclient

/** One child handle, using the existing session lock; the service still owns the TUN
 * and admits START/relaunch before spawning. A failed stop never detaches a live handle. */
internal class VpnChildProcess(private val sessions: VpnSessionGate, private val stop: (Int) -> Unit) {
    @Volatile var pid: Int = 0
        private set

    /** Called from the service's already-admitted START/relaunch under the session lock. */
    fun spawn(launch: () -> Int): Int = synchronized(sessions.lock) {
        pid = launch()
        pid
    }

    fun retire(expected: Int, tunnelOpen: () -> Boolean): Boolean = synchronized(sessions.lock) {
        if (sessions.generation != expected || !tunnelOpen()) return false
        release()
        true
    }

    /** Native liveness check already reaped this child; never signal a recycled PID. */
    fun clearDead(expected: Int, checked: Int): Boolean = synchronized(sessions.lock) {
        if (sessions.generation != expected || pid != checked) return false
        pid = 0
        true
    }

    /** Terminal cleanup is admitted by the service's generation gate. */
    fun release() = synchronized(sessions.lock) {
        stop(pid)
        pid = 0
    }
}
