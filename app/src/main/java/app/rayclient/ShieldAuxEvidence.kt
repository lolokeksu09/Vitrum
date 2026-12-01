package app.rayclient

/** Auxiliary diagnostics are observations of a specific scan or connection, not permanent facts. */
internal object ShieldAuxEvidence {
    fun portsCurrent(net: ShieldNet?, owner: ProbeSession, now: Long): Boolean =
        ShieldEvidencePolicy.isCurrent(net, owner.serverId, owner.since, owner.token, now)

    fun traceCurrent(trace: TraceResult?, owner: ProbeSession): Boolean =
        trace != null && owner.ready && trace.session == owner.since && trace.evidenceToken == owner.token

    fun currentPorts(): ShieldNet? {
        val owner = ShieldProbePolicy.current()
        return AppState.shieldNet.takeIf { portsCurrent(it, owner, System.currentTimeMillis()) }
    }

    fun currentTrace(): TraceResult? {
        val owner = ShieldProbePolicy.current()
        return AppState.traceResult.takeIf { traceCurrent(it, owner) }
    }
}
