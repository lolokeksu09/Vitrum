package app.rayclient

internal enum class VpnSwitchFailure { PREPARATION, LAUNCH, DEAD, NO_REPLY }

internal sealed interface VpnSwitchAttemptResult {
    data class Verified(val pid: Int) : VpnSwitchAttemptResult
    data class Failed(val reason: VpnSwitchFailure) : VpnSwitchAttemptResult
    data object Cancelled : VpnSwitchAttemptResult
}

/** Runs candidate verification only; the service admits each operation and owns selection,
 * persistence, native handles, TUN and final publication. No new threads or locks. */
internal class VpnSwitchAttempt(
    private val current: () -> Boolean,
    private val prepare: () -> Unit,
    private val retire: () -> Boolean,
    private val launch: () -> Boolean,
    private val pid: () -> Int,
    private val alive: (Int) -> Boolean,
    private val clearDead: (Int) -> Boolean,
    private val probe: () -> Boolean,
    private val pause: (Long) -> Unit = { Thread.sleep(it) }
) {
    /** The caller already admitted manual switching. Preserve failure reasons for rollback. */
    fun manual(): VpnSwitchAttemptResult {
        if (runCatching { prepare() }.isFailure)
            return VpnSwitchAttemptResult.Failed(VpnSwitchFailure.PREPARATION)
        if (!current() || !retire()) return VpnSwitchAttemptResult.Cancelled
        pause(300)
        if (!current()) return VpnSwitchAttemptResult.Cancelled
        if (!launch()) return VpnSwitchAttemptResult.Failed(VpnSwitchFailure.LAUNCH)
        pause(1500)
        if (!current()) return VpnSwitchAttemptResult.Cancelled
        val candidate = pid()
        if (!alive(candidate)) {
            if (!current() || !clearDead(candidate)) return VpnSwitchAttemptResult.Cancelled
            return VpnSwitchAttemptResult.Failed(VpnSwitchFailure.DEAD)
        }
        var replied = probe()
        if (!current()) return VpnSwitchAttemptResult.Cancelled
        if (!replied) replied = probe()
        if (!current()) return VpnSwitchAttemptResult.Cancelled
        if (!replied || pid() != candidate || !alive(candidate))
            return VpnSwitchAttemptResult.Failed(VpnSwitchFailure.NO_REPLY)
        return VpnSwitchAttemptResult.Verified(candidate)
    }

    /** Automatic recovery retains its separate admission and dead-child policy. */
    fun automatic(current: () -> Boolean, begin: () -> Boolean): Boolean {
        if (!current()) return false
        val prepared = runCatching { prepare() }.isSuccess
        if (!current() || !prepared) return false
        if (!begin() || !retire()) return false
        pause(300)
        if (!current() || !launch()) return false
        pause(1500)
        if (!current()) return false
        val candidate = pid()
        if (!alive(candidate)) return false
        var replied = probe()
        if (!current()) return false
        if (!replied) replied = probe()
        if (!current()) return false
        return replied && pid() == candidate && alive(candidate)
    }
}
