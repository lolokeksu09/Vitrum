package app.rayclient

/** Saved rule counts, never packet counters or a prediction of route coverage. */
internal data class RoutingFlowSummary(val vpn: Int, val direct: Int, val blocked: Int,
    val disabled: Int, val otherDirect: Int, val appMode: Int, val apps: Int,
    val fallback: RouteVerdict?)

internal object RoutingFlowPolicy {
    fun action(value: Int): RouteVerdict? = when (value) {
        0 -> RouteVerdict.VPN
        1 -> RouteVerdict.DIRECT
        2 -> RouteVerdict.BLOCK
        else -> null
    }

    fun summarize(rules: List<Rule>, presets: Set<String>, exceptRu: Boolean,
                  whitelist: Boolean, appMode: Int, apps: List<String>,
                  defaultAction: Int): RoutingFlowSummary {
        var vpn = 0
        var direct = 0
        var block = 0
        var disabled = 0
        for (rule in rules) {
            if (!rule.enabled) { disabled++; continue }
            when (action(rule.action)) {
                RouteVerdict.VPN -> vpn++
                RouteVerdict.DIRECT -> direct++
                RouteVerdict.BLOCK -> block++
                else -> Unit
            }
        }
        return RoutingFlowSummary(vpn, direct, block, disabled,
            presets.size + (if (exceptRu) 1 else 0) + (if (whitelist) 1 else 0),
            appMode, apps.distinct().size, action(defaultAction))
    }

    /** EXCLUDED never reaches Xray. UNKNOWN does not identify a destination route. */
    fun stages(verdict: RouteVerdict): List<RouteFlowStage> =
        if (verdict == RouteVerdict.EXCLUDED)
            listOf(RouteFlowStage.APP, RouteFlowStage.ANDROID_EXCLUDED)
        else listOf(RouteFlowStage.APP, RouteFlowStage.TUN_CHECK,
            RouteFlowStage.XRAY_RULES, when (verdict) {
                RouteVerdict.VPN -> RouteFlowStage.VPN
                RouteVerdict.DIRECT -> RouteFlowStage.DIRECT
                RouteVerdict.BLOCK -> RouteFlowStage.BLOCK
                else -> RouteFlowStage.UNKNOWN
            })

    fun label(verdict: RouteVerdict): String = when (verdict) {
        RouteVerdict.VPN -> "Через VPN"
        RouteVerdict.DIRECT -> "Напрямую"
        RouteVerdict.BLOCK -> "Блокировать"
        RouteVerdict.EXCLUDED -> "Вне Android VPN"
        RouteVerdict.UNKNOWN -> "UNKNOWN · маршрут не определён"
    }
}

internal enum class RouteFlowStage(val title: String) {
    APP("Приложение"),
    TUN_CHECK("Проверка Android TUN"),
    XRAY_RULES("Правила Xray"),
    VPN("Через VPN"),
    DIRECT("Напрямую"),
    BLOCK("Блокировать"),
    ANDROID_EXCLUDED("Вне Android VPN"),
    UNKNOWN("UNKNOWN · маршрут не определён")
}
