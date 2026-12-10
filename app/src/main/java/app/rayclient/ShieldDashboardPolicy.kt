package app.rayclient

internal data class ShieldDistribution(val counts: Map<St, Int>) {
    val total: Int get() = counts.values.sum()
    fun count(state: St): Int = counts[state] ?: 0
}

internal data class ShieldCategorySummary(val category: ShieldCategory, val state: St,
    val distribution: ShieldDistribution)

internal data class ShieldHistoryRow(val index: Int, val entry: ShieldAuditEntry,
    val previous: ShieldAuditEntry?)

internal object ShieldDashboardPolicy {
    val order = listOf(St.BAD, St.WARN, St.UNKNOWN, St.OK, St.INFO)

    fun distribution(checks: List<Check>): ShieldDistribution =
        ShieldDistribution(order.associateWith { state -> checks.count { it.st == state } })

    fun categories(checks: List<Check>): List<ShieldCategorySummary> =
        ShieldCategory.entries.map { category ->
            val rows = checks.filter { ShieldPresentation.category(it.key) == category }
            ShieldCategorySummary(category, ShieldPresentation.status(rows), distribution(rows))
        }

    fun availableFilter(distribution: ShieldDistribution, requested: St?): St? =
        requested?.takeIf { distribution.count(it) > 0 }

    fun filtered(checks: List<Check>, state: St?): List<Check> =
        if (state == null) checks else checks.filter { it.st == state }

    /** Compare against the previous recorded entry of the same kind, not a different test.
     * Retain recording order even when the device wall clock moves backwards. */
    fun history(entries: List<ShieldAuditEntry>, kind: ShieldAuditKind?): List<ShieldHistoryRow> {
        val previous = mutableMapOf<ShieldAuditKind, ShieldAuditEntry>()
        return entries.mapIndexedNotNull { index, entry ->
            val old = previous.put(entry.kind, entry)
            if (kind == null || entry.kind == kind) ShieldHistoryRow(index, entry, old) else null
        }.asReversed()
    }
}
