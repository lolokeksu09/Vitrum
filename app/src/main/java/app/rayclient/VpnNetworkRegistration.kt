package app.rayclient

/** Callback identity is separate from generation: a queued callback from an
 * unregistered listener cannot mutate even the same session. All writes and
 * invalidation callbacks share the existing session gate, never a second lock.
 */
internal class VpnNetworkRegistration<T>(
    private val sessions: VpnSessionGate,
    private val established: () -> Boolean,
    private val reconnectEnabled: () -> Boolean,
    private val onInvalidated: (VpnEventType) -> Unit
) {
    internal class Owner(val generation: Int)
    private var owner: Owner? = null
    @Volatile var state = NetworkEvidenceState<T>()
        private set

    fun begin(g: Int): Owner? = synchronized(sessions.lock) {
        if (sessions.generation != g) return@synchronized null
        Owner(g).also { owner = it; state = NetworkEvidenceState() }
    }

    fun retire(expected: Owner? = null) = synchronized(sessions.lock) {
        if (expected == null || owner === expected) {
            owner = null
            state = NetworkEvidenceState()
        }
    }

    fun resetEvidence() = synchronized(sessions.lock) { state = NetworkEvidenceState() }

    private fun owns(token: Owner): Boolean =
        owner === token && token.generation == sessions.generation

    fun available(token: Owner, network: T) = synchronized(sessions.lock) {
        if (!owns(token)) return@synchronized
        val event = NetworkEvidencePolicy.available(state, network, established(), reconnectEnabled())
        state = event.state
        if (event.invalidateProof) onInvalidated(VpnEventType.NETWORK_AVAILABLE)
    }

    fun lost(token: Owner, network: T) = synchronized(sessions.lock) {
        if (!owns(token)) return@synchronized
        val event = NetworkEvidencePolicy.lost(state, network, established())
        state = event.state
        if (event.invalidateProof) onInvalidated(VpnEventType.NETWORK_LOST)
    }

    fun claimReconnect(g: Int): Boolean = synchronized(sessions.lock) {
        if (g != sessions.generation || owner?.generation != g) return@synchronized false
        val (next, claimed) = NetworkEvidencePolicy.claimReconnect(state, reconnectEnabled())
        state = next
        claimed
    }
}
