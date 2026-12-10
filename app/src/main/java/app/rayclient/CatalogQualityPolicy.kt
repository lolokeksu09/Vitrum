package app.rayclient

internal enum class CatalogPingKind { UNKNOWN, MEASURING, FAILED, MEASURED }

internal object CatalogQualityPolicy {
    fun kind(ping: Int?): CatalogPingKind = when {
        ping == null || ping == 0 -> CatalogPingKind.UNKNOWN
        ping == -2 -> CatalogPingKind.MEASURING
        ping < 0 -> CatalogPingKind.FAILED
        else -> CatalogPingKind.MEASURED
    }

    fun label(ping: Int?): String = when (kind(ping)) {
        CatalogPingKind.UNKNOWN -> "Нет данных"
        CatalogPingKind.MEASURING -> "Замер…"
        CatalogPingKind.FAILED -> "Нет ответа"
        CatalogPingKind.MEASURED -> "Задержка · $ping мс"
    }
}
