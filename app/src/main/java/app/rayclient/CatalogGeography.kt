package app.rayclient

internal data class CatalogCountry(val code: String, val count: Int,
    val measured: Int, val bestLastPing: Int?, val hasSelected: Boolean)

internal data class CatalogGeography(val countries: List<CatalogCountry> = emptyList(),
    val unflagged: Int = 0) {
    val total: Int get() = countries.sumOf { it.count } + unflagged
    val unmapped: Int get() = unflagged + countries.filter { CountryAtlas.point(it.code) == null }.sumOf { it.count }
}

/** Accumulate only catalog labels and existing measurements in the metadata scan.
 * No server addresses, links, location permissions, probes or persistence. */
internal class CatalogGeographyBuilder {
    private data class Count(var total: Int = 0, var measured: Int = 0,
        var best: Int? = null, var selected: Boolean = false)
    private val countries = HashMap<String, Count>()
    private var unflagged = 0
    fun add(code: String?, ping: Int?, selected: Boolean) {
        if (code == null) { unflagged++; return }
        val count = countries.getOrPut(code) { Count() }
        count.total++
        count.selected = count.selected || selected
        if (ping != null && ping > 0) {
            count.measured++
            count.best = minOf(count.best ?: ping, ping)
        }
    }
    fun build(): CatalogGeography = CatalogGeography(countries.map { (code, c) ->
        CatalogCountry(code, c.total, c.measured, c.best, c.selected)
    }.sortedWith(compareByDescending<CatalogCountry> { it.count }.thenBy { it.code }), unflagged)
}

internal data class AtlasCluster(val column: Int, val row: Int, val countries: List<CatalogCountry>) {
    val key: String get() = "$column:$row"
    val count: Int get() = countries.sumOf { it.count }
    val hasSelected: Boolean get() = countries.any { it.hasSelected }
}

internal object AtlasLayout {
    const val ROWS = 4
    fun columns(widthDp: Float): Int = (widthDp / 48f).toInt().coerceIn(1, 10)
    fun clusters(countries: List<CatalogCountry>, columns: Int): List<AtlasCluster> {
        val cols = columns.coerceIn(1, 10)
        return countries.mapNotNull { country ->
            val point = CountryAtlas.point(country.code) ?: return@mapNotNull null
            val x = (point.x * cols).toInt().coerceIn(0, cols - 1)
            val y = (point.y * ROWS).toInt().coerceIn(0, ROWS - 1)
            (x to y) to country
        }.groupBy({ it.first }, { it.second }).map { (cell, rows) ->
            AtlasCluster(cell.first, cell.second, rows)
        }.sortedWith(compareBy<AtlasCluster> { it.row }.thenBy { it.column })
    }
}
