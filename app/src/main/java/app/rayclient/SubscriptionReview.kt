package app.rayclient

/** A bounded display projection; no server links, tokens, panel URLs or raw metadata. */
internal data class SubscriptionDiff(
    val added: Int, val removed: Int, val retained: Int, val renamed: Int,
    val addedNames: List<String>, val removedNames: List<String>,
    val metadataChanged: Boolean, val selectedRemoved: Boolean
) {
    companion object {
        const val NAME_LIMIT = 30
        private fun label(name: String): String =
            name.takeUnless { "://" in it || it.any(Char::isISOControl) }?.take(100).orEmpty()

        fun between(before: AutoCatalogSnapshot, next: AutoCatalogSnapshot, subId: String): SubscriptionDiff {
            val previous = before.servers.filter { it.subId == subId && !it.isAuto }.associateBy { it.link }
            val incoming = next.servers.filter { it.subId == subId && !it.isAuto }.associateBy { it.link }
            val added = incoming.filterKeys { it !in previous }.values
            val removed = previous.filterKeys { it !in incoming }.values
            val retained = previous.keys.intersect(incoming.keys)
            val oldSub = before.subs.first { it.id == subId }
            val newSub = next.subs.first { it.id == subId }
            return SubscriptionDiff(added.size, removed.size, retained.size,
                retained.count { previous.getValue(it).name != incoming.getValue(it).name },
                added.take(NAME_LIMIT).map { label(it.name) }, removed.take(NAME_LIMIT).map { label(it.name) },
                oldSub.copy(updated = 0) != newSub.copy(updated = 0),
                removed.any { it.id == before.selectedId })
        }
    }
}

/** Contains private in-memory catalog data. Never exposed through UI, persisted or logged. */
internal class SubscriptionReviewProposal(
    val sub: Sub, val epoch: Long, val before: AutoCatalogSnapshot, val next: AutoCatalogSnapshot,
    val proposedUrl: String?, val counts: SubscriptionImportCounts, val fallback: Boolean
) {
    fun matches(current: AutoCatalogSnapshot) = before == current
    fun mayApply(selected: Server?, routeProtected: Boolean): Boolean {
        if (selected == null || selected.isAuto) return true
        val incoming = next.servers.filter { it.subId == sub.id && !it.isAuto }.mapTo(HashSet()) { it.link }
        return SubscriptionRefreshPolicy.mayApply(selected.subId, selected.link, sub.id, incoming, routeProtected)
    }
}

internal data class SubscriptionReviewUi(val ticket: Long, val title: String, val json: Boolean,
    val diff: SubscriptionDiff? = null) {
    /** Advisory UI guard; the catalog owner revalidates the live snapshot and VPN state. */
    fun canApply(routeProtected: Boolean): Boolean = diff?.let { !it.selectedRemoved || !routeProtected } == true
}

/** Single-owner, bounded lifetime; caller serializes access with AppState. */
internal class SubscriptionReviewSlot {
    private var sequence = 0L
    private var started = 0L
    var ui: SubscriptionReviewUi? = null
        private set
    private var proposal: SubscriptionReviewProposal? = null

    fun begin(sub: Sub, now: Long): Long? {
        expire(now)
        if (ui != null) return null
        val ticket = ++sequence
        started = now
        ui = SubscriptionReviewUi(ticket, sub.name.takeUnless { "://" in it || it.any(Char::isISOControl) }?.take(100).orEmpty(), sub.json)
        return ticket
    }
    fun active(ticket: Long, now: Long): Boolean {
        expire(now)
        return ui?.ticket == ticket
    }
    fun stage(ticket: Long, value: SubscriptionReviewProposal, now: Long): Boolean {
        if (!active(ticket, now) || proposal != null) return false
        proposal = value
        return true
    }
    fun take(ticket: Long, now: Long): SubscriptionReviewProposal? {
        if (!active(ticket, now)) return null
        if (ui?.diff == null) return null
        val result = proposal ?: return null
        invalidate()
        return result
    }
    fun finishDownload(ticket: Long, now: Long) {
        // A delayed completion must not publish an expired proposal even if the UI timer has not run.
        if (!active(ticket, now)) return
        val ready = proposal ?: run { invalidate(); return }
        ui = ui!!.copy(diff = SubscriptionDiff.between(ready.before, ready.next, ready.sub.id))
    }
    fun cancel(ticket: Long) { if (ui?.ticket == ticket) invalidate() }
    fun invalidate() { proposal = null; ui = null }
    fun expire(now: Long) {
        if (ui != null && (now < started || now - started >= TTL_MS)) invalidate()
    }
    companion object { const val TTL_MS = 300_000L }
}
