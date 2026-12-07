package app.rayclient

import java.util.concurrent.atomic.AtomicBoolean

/** Coalesced configuration reloads. A request after claim belongs to the next pass. */
internal class VpnReloadRequests {
    private val requested = AtomicBoolean(false)
    val pending: Boolean get() = requested.get()
    fun request() { requested.set(true) }
    fun claim(): Boolean = requested.getAndSet(false)
}
