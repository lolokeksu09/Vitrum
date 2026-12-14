package app.rayclient

/** Orchestrates the existing restart phases without owning VPN state, TUN or native handles. */
internal object VpnRouteRestart {
    fun run(sessions: VpnSessionGate, expected: Int, tunnelOpen: () -> Boolean,
            eligible: () -> Boolean, retireChild: () -> Boolean, clearProbe: () -> Unit,
            relaunch: () -> Boolean, confirm: () -> Boolean,
            pause: (Long) -> Unit = { Thread.sleep(it) }): RouteRestartDecision {
        val admission = sessions.admitRouteRestart(expected, tunnelOpen, eligible, retireChild)
        if (admission != RouteRestartDecision.PROCEED) return admission
        pause(300)
        if (sessions.generation != expected || !tunnelOpen()) return RouteRestartDecision.ABORTED
        if (!sessions.commit(expected, clearProbe)) return RouteRestartDecision.ABORTED
        if (!relaunch()) return RouteRestartDecision.ABORTED
        pause(1500)
        return if (confirm()) RouteRestartDecision.PROCEED else RouteRestartDecision.ABORTED
    }
}
