package app.rayclient

/** Activity-scoped ViewModel owns the single outstanding Android permission request.
 * No pending request is restored after process death. Never persist or log the selected link.
 */
internal class VpnPermissionGate {
    private var pending: QuickStart? = null

    fun begin(source: HomeSource, measured: QuickStart? = null): Boolean {
        if (pending != null || !source.connection.idle) return false
        val server = source.selected ?: return false
        if (server.id != source.connection.selectedId) return false
        if (measured != null && (!HomeActionPolicy.canStart(measured, source.connection) ||
                !measured.matches(server))) return false
        pending = measured ?: QuickStart(server.id, source.connection.evidenceToken, server.link)
        return true
    }

    /** Consume even on denial/staleness; repeated callbacks cannot start the service. */
    fun finish(granted: Boolean, current: HomeSource, validate: (QuickStart) -> Boolean = { false }): Boolean {
        val request = pending ?: return false
        pending = null
        return granted && HomeActionPolicy.canStart(request, current.connection) && request.matches(current.selected) &&
            (request.evidence == null || validate(request))
    }
}
