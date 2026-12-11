package app.rayclient

/** Process-local update request ownership. All calls are serialized by AppState's monitor.
 * Invalidating a request does not release its physical IO slot until it finishes. */
internal class UpdateCheckOwner {
    internal class Ticket(val source: String, val silent: Boolean) {
        internal var valid = true
    }

    private var active: Ticket? = null
    val running: Boolean get() = active != null

    fun begin(source: String, silent: Boolean, autoDefault: Boolean, lastSuccess: Long,
              now: Long, allowed: Boolean): Ticket? {
        if (!allowed || running) return null
        if (silent && ((source.isEmpty() && !autoDefault) ||
                    (lastSuccess > 0 && (now <= lastSuccess || now - lastSuccess <= DAY)))) return null
        return Ticket(source, silent).also { active = it }
    }

    fun sourceChanged() { active?.valid = false }

    fun automaticDisabled() {
        active?.let { if (it.silent && it.source.isEmpty()) it.valid = false }
    }

    fun finish(ticket: Ticket, currentSource: String, autoDefault: Boolean, allowed: Boolean): Boolean {
        if (active !== ticket) return false
        active = null
        return ticket.valid && allowed && ticket.source == currentSource &&
            (!ticket.silent || ticket.source.isNotEmpty() || autoDefault)
    }

    companion object { const val DAY = 24 * 3600 * 1000L }
}
