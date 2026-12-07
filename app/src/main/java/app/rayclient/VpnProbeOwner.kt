package app.rayclient

/** In-memory identity of the exact route and Unix socket that own a probe.
 * Never persist or print the link or socket path. */
internal class VpnProbeOwner(val route: FailoverObservationOwner, val link: String, val path: String) {
    override fun equals(other: Any?): Boolean = other is VpnProbeOwner &&
        route == other.route && link == other.link && path == other.path
    override fun hashCode(): Int = 31 * (31 * route.hashCode() + link.hashCode()) + path.hashCode()
    companion object {
        fun accepts(captured: VpnProbeOwner, current: VpnProbeOwner?): Boolean = captured == current
    }
}

/** Keep the existing failure threshold, but never carry its streak or disable state across owners. */
internal class OwnedFailoverWatch {
    private val watch = Failover.Watch()
    private var owner: VpnProbeOwner? = null
    val disabled: Boolean get() = watch.disabled

    fun reset() { owner = null; watch.reset() }
    fun sync(current: VpnProbeOwner?) {
        if (current != owner) { watch.reset(); owner = current }
    }
    fun accept(captured: VpnProbeOwner, current: VpnProbeOwner?, ok: Boolean, note: String,
               hasNetwork: Boolean): Failover.Verdict? {
        sync(current)
        if (!VpnProbeOwner.accepts(captured, current)) return null
        return watch.onResult(ok, note, hasNetwork)
    }
}
