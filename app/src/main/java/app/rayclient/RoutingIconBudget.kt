package app.rayclient

/** Bound retained icon allocations as well as entry count; not a process-wide memory cap. */
internal object RoutingIconBudget {
    const val MAX_BYTES = 3 * 1024 * 1024
    const val MAX_ENTRIES = 96
    const val MIN_CHARGE = MAX_BYTES / MAX_ENTRIES

    fun charge(allocationBytes: Int): Int = allocationBytes.coerceAtLeast(MIN_CHARGE)
}
