package app.rayclient

/** Elapsed-time intervals only. Wall time remains the source for user-visible dates. */
internal class ConnectionWatchTiming(private val elapsed: () -> Long) {
    private var lastStart = elapsed()
    private var lastCheck = lastStart

    /** A process/route restart keeps the existing probe clock unless the owner resets it. */
    fun restarted(resetCheck: Boolean = false) {
        lastStart = elapsed()
        if (resetCheck) lastCheck = lastStart
    }

    fun now(): Long = elapsed()
    fun sinceStart(now: Long): Long = now - lastStart
    fun stable(now: Long): Boolean = sinceStart(now) > 60_000L
    fun probeDue(now: Long): Boolean = sinceStart(now) > 12_000L && now - lastCheck >= 10_000L
    fun checked(now: Long) { lastCheck = now }
}
