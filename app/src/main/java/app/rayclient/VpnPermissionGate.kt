package app.rayclient

/** Activity-scoped ViewModel owns the single outstanding Android permission request.
 * No pending request is restored after process death. Never persist or log the selected link.
 */
internal class VpnPermissionGate {
    private class Request(val start: QuickStart, val link: String)
    private var pending: Request? = null

    fun begin(source: HomeSource): Boolean {
        if (pending != null || !source.connection.idle) return false
        val server = source.selected ?: return false
        if (server.id != source.connection.selectedId) return false
        pending = Request(QuickStart(server.id, source.connection.evidenceToken), server.link)
        return true
    }

    /** Consume even on denial/staleness; repeated callbacks cannot start the service. */
    fun finish(granted: Boolean, current: HomeSource): Boolean {
        val request = pending ?: return false
        pending = null
        return granted && HomeActionPolicy.canStart(request.start, current.connection) &&
            current.selected?.let { it.id == request.start.serverId && it.link == request.link } == true
    }
}
