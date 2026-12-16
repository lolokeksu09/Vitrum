package app.rayclient

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

/** Owns exactly one platform listener; the service retains TUN and restart
 * decisions. Register/unregister remain in the session's existing critical
 * section. No DNS, probe, route changes, or new worker is introduced here.
 */
internal class VpnDefaultNetworkMonitor(
    private val context: Context,
    private val sessions: VpnSessionGate,
    established: () -> Boolean,
    reconnectEnabled: () -> Boolean,
    onInvalidated: (VpnEventType) -> Unit
) {
    private val registration = VpnNetworkRegistration<Network>(sessions, established, reconnectEnabled, onInvalidated)
    @Volatile private var manager: ConnectivityManager? = null
    private var callback: ConnectivityManager.NetworkCallback? = null

    val state: NetworkEvidenceState<Network> get() = registration.state
    fun resetEvidence() = registration.resetEvidence()
    fun claimReconnect(g: Int): Boolean = registration.claimReconnect(g)

    fun register(g: Int) = synchronized(sessions.lock) {
        if (g != sessions.generation) return@synchronized
        unregister()
        val token = registration.begin(g) ?: return@synchronized
        try {
            val c = context.getSystemService(ConnectivityManager::class.java)
            manager = c
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) = registration.available(token, network)
                override fun onLost(network: Network) = registration.lost(token, network)
            }
            callback = cb
            c.registerDefaultNetworkCallback(cb)
        } catch (_: Exception) {
            // The original registration was best-effort. Retire even a partially
            // registered listener so late callbacks can never publish evidence.
            unregister()
        }
    }

    fun unregister() = synchronized(sessions.lock) {
        val old = callback
        callback = null
        registration.retire()
        runCatching { old?.let { manager?.unregisterNetworkCallback(it) } }
        Unit
    }

    /** Unknown platform state must not be treated as a server failure.
     * The watcher separately revalidates session, network epoch and child ownership.
     */
    fun hasNetwork(): Boolean = NetworkEvidencePolicy.networkAvailableForFailover {
        val c = manager ?: context.getSystemService(ConnectivityManager::class.java)
        val n = c.activeNetwork
        n != null &&
            c.getNetworkCapabilities(n)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            c.activeNetwork == n
    }
}
