package app.rayclient

/** A missing record is not a measured zero or a statement about device traffic. */
internal data class TrafficDay(val date: String, val totals: TrafficTotals?)

internal enum class TrafficAnalyticsPeriod(val title: String) {
    WEEK("7 дней"), DAYS_30("30 дней"), MONTH("Этот месяц"), TODAY("Сегодня")
}
internal data class TrafficAnalyticsSnapshot(val days: List<TrafficDay>, val totals: TrafficTotals,
    val peak: Double, val recorded: Int) {
    val hasRecords: Boolean get() = recorded > 0
    fun fraction(bytes: Long): Float = (bytes.coerceAtLeast(0L).toDouble() / peak)
        .coerceIn(0.0, 1.0).toFloat()
}

internal object TrafficAnalyticsPolicy {
    /** Use the date owned by the coherent repository snapshot, not another clock read.
     * Month chart ends today; existing calendar-month limit accounting is unchanged. */
    fun project(daily: List<TrafficDay>, period: TrafficAnalyticsPeriod): TrafficAnalyticsSnapshot {
        val today = daily.firstOrNull()?.date
        val rows = when (period) {
            TrafficAnalyticsPeriod.TODAY -> daily.take(1)
            TrafficAnalyticsPeriod.WEEK -> daily.take(7)
            TrafficAnalyticsPeriod.DAYS_30 -> daily.take(30)
            TrafficAnalyticsPeriod.MONTH -> if (today == null) emptyList()
                else daily.takeWhile { it.date.take(7) == today.take(7) }
        }
        var sum = TrafficTotals()
        var peak = 1.0
        var recorded = 0
        for (day in rows) {
            day.totals?.let { value ->
                recorded++
                sum += value
                peak = maxOf(peak, value.rx.toDouble() + value.tx.toDouble())
            }
        }
        return TrafficAnalyticsSnapshot(rows, sum, peak, recorded)
    }

    fun select(snapshot: TrafficAnalyticsSnapshot, requested: String?): TrafficDay? =
        snapshot.days.firstOrNull { it.date == requested } ?: snapshot.days.firstOrNull()
}
