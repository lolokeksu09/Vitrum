package app.rayclient

/** Ownership of an explicitly requested Shield observation, including offline port inventory. */
internal object ShieldProbePolicy {
    fun current(): ProbeSession = ProbeSession(
        AppState.selectedId, RayVpnService.since, ConnectionEvidence.token, Pinger.probePath,
        RayVpnService.connected && !RayVpnService.busy && !RayVpnService.blocked &&
            !RayVpnService.switching && RayVpnService.since > 0L && Pinger.probePath.isNotBlank())

    fun allows(owner: ProbeSession, current: ProbeSession, frozen: Boolean, demo: Boolean): Boolean =
        !frozen && !demo && owner == current

    fun active(owner: ProbeSession): Boolean = allows(owner, current(), AppState.frozen, Demo.active)

    fun collect(owner: ProbeSession, compareDirect: Boolean, allowed: () -> Boolean,
                scan: () -> List<Int>, direct: () -> Pair<String?, Long?>,
                vpn: () -> Pair<String?, String>, now: () -> Long): ShieldNet {
        requireDiagnosticActive(allowed)
        val ports = scan()
        requireDiagnosticActive(allowed)
        val pair = if (compareDirect && owner.ready) direct() else (null to null)
        requireDiagnosticActive(allowed)
        val exit = if (owner.ready) vpn() else (null to "")
        requireDiagnosticActive(allowed)
        return ShieldNet(ports, pair.first, exit.first, exit.second, now(),
            owner.serverId, owner.since, pair.second, owner.token)
    }
}
