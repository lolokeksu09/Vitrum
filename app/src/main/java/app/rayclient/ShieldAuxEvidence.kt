package app.rayclient

/** A visibility observation belongs to one ready VPN session and evidence generation. */
internal object ShieldAuxEvidence {
    fun traceCurrent(trace: TraceResult?, owner: ProbeSession): Boolean =
        trace != null && owner.ready && trace.session == owner.since && trace.evidenceToken == owner.token
}
