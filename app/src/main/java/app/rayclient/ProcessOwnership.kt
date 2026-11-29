package app.rayclient

/**
 * Only the registry may observe or terminate a child. Handles are never recycled.
 * Synchronizing raw waitpid and kill prevents an observer from reaping a child
 * between the ownership check and the old JNI signal sequence.
 */
internal class ProcessOwnership(
    private val alive: (Int) -> Boolean,
    private val kill: (Int) -> Unit,
    private val scheduleReap: (() -> Boolean) -> Unit
) {
    private val children = HashMap<Int, Int>()
    private val retired = HashMap<Int, Int>()
    private var next = 1

    @Synchronized fun start(spawn: () -> Int): Int {
        if (next == Int.MAX_VALUE) return -1
        val pid = spawn()
        if (pid <= 0) return -1
        val handle = next++
        retired.remove(pid) // A recycled PID now belongs to this new handle.
        children[handle] = pid
        return handle
    }

    @Synchronized fun isRunning(handle: Int): Boolean {
        val pid = children[handle] ?: return false
        if (alive(pid)) return true
        children.remove(handle)
        return false
    }

    @Synchronized fun stop(handle: Int) {
        val pid = children.remove(handle) ?: return
        if (!alive(pid)) return
        kill(pid)
        if (!alive(pid)) return
        retired[pid] = handle
        var attempts = 0
        try {
            scheduleReap { reap(pid, handle, ++attempts >= 40) }
        } catch (_: Exception) {
            if (retired[pid] == handle) retired.remove(pid)
        }
    }

    @Synchronized private fun reap(pid: Int, handle: Int, lastAttempt: Boolean): Boolean {
        if (retired[pid] != handle) return false
        val stillAlive = alive(pid)
        if (!stillAlive || lastAttempt) retired.remove(pid)
        return stillAlive && !lastAttempt
    }
}
