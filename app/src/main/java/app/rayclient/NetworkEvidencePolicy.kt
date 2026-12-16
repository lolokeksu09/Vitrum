package app.rayclient

/**
 * Tracks default-network callbacks without assuming Android delivers onLost before onAvailable.
 * A lost network remains the reference until a new onAvailable: reconnect must occur only when
 * a network is available again, while previous manual HTTP evidence expires immediately.
 */
internal data class NetworkEvidenceState<T>(val last: T? = null, val lost: Boolean = false,
    val reconnectPending: Boolean = false)

internal data class NetworkEvidenceEvent<T>(
    val state: NetworkEvidenceState<T>,
    val invalidateProof: Boolean,
    val reconnect: Boolean
)

internal object NetworkEvidencePolicy {
    fun <T> available(
        previous: NetworkEvidenceState<T>,
        network: T,
        connected: Boolean,
        reconnectEnabled: Boolean
    ): NetworkEvidenceEvent<T> {
        val changed = connected && previous.last != null &&
            (previous.last != network || previous.lost)
        return NetworkEvidenceEvent(
            NetworkEvidenceState(last = network, reconnectPending = reconnectEnabled && (previous.reconnectPending || changed)),
            invalidateProof = changed,
            reconnect = changed && reconnectEnabled
        )
    }

    fun <T> lost(
        previous: NetworkEvidenceState<T>,
        network: T,
        connected: Boolean
    ): NetworkEvidenceEvent<T> {
        val tracked = previous.last != null && previous.last == network
        return NetworkEvidenceEvent(
            state = if (tracked) previous.copy(lost = true) else previous,
            invalidateProof = tracked && !previous.lost && connected,
            reconnect = false
        )
    }

    /** A queued handover is claimed only with a currently available network. A later
     * loss suspends it, and a later replacement coalesces into the same request.
     * Caller serializes callbacks, claims and session retirement under pidLock. */
    fun <T> claimReconnect(state: NetworkEvidenceState<T>, enabled: Boolean): Pair<NetworkEvidenceState<T>, Boolean> {
        if (!enabled) return state.copy(reconnectPending = false) to false
        if (!state.reconnectPending || state.lost || state.last == null) return state to false
        return state.copy(reconnectPending = false) to true
    }

    /** A platform query failure is unknown, not evidence that a failed probe
     * belongs to the server. Do not count it toward automatic failover.
     * INTERNET capability is only an advisory prerequisite, not reachability proof.
     */
    fun networkAvailableForFailover(query: () -> Boolean): Boolean =
        try { query() } catch (_: Exception) { false }

    /** An optional timed restart must not disrupt an established tunnel during known loss. */
    fun <T> allowPeriodicRestart(state: NetworkEvidenceState<T>): Boolean = !state.lost && !state.reconnectPending

    /** The established session survives a transient Xray restart; blocked/stopped sessions do not. */
    fun established(tunnelOpen: Boolean, since: Long, blocked: Boolean): Boolean =
        tunnelOpen && since > 0L && !blocked
}
