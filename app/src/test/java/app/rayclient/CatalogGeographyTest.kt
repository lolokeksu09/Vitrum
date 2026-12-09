package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class CatalogGeographyTest {
    @Test fun aggregatesOnlyPositiveExistingMeasurements() {
        val b = CatalogGeographyBuilder()
        b.add("DE", 80, false)
        b.add("DE", 35, true)
        b.add("DE", -1, false)
        b.add("DE", null, false)
        b.add("NL", 0, false)
        b.add(null, 10, true)
        val g = b.build()
        assertEquals(6, g.total)
        assertEquals(1, g.unmapped)
        assertEquals(CatalogCountry("DE", 4, 2, 35, true), g.countries.first())
        assertEquals(CatalogCountry("NL", 1, 0, null, false), g.countries.last())
    }

    @Test fun atlasProjectionAndClusteringAreBoundedAndDeterministic() {
        val rows = listOf(CatalogCountry("DE", 2, 1, 35, true),
            CatalogCountry("NL", 3, 0, null, false), CatalogCountry("US", 1, 0, null, false),
            CatalogCountry("ZZ", 4, 0, null, false))
        val result = AtlasLayout.clusters(rows, 6)
        assertEquals(result, AtlasLayout.clusters(rows, 6))
        assertEquals(6, result.sumOf { it.count })
        assertEquals(3, result.sumOf { it.countries.size })
        assertTrue(result.all { it.column in 0..5 && it.row in 0..3 })
        assertEquals(3, result.flatMap { it.countries }.map { it.code }.distinct().size)
        assertTrue(result.any { it.hasSelected })
        assertNull(CountryAtlas.point("ZZ"))
        assertNull(CountryAtlas.point("UM"))
        assertTrue(CountryAtlas.point("DE")!!.x > CountryAtlas.point("US")!!.x)
        assertTrue(CountryAtlas.point("DE")!!.y < CountryAtlas.point("AU")!!.y)
        assertEquals(1, AtlasLayout.columns(40f))
        assertEquals(6, AtlasLayout.columns(300f))
        assertEquals(10, AtlasLayout.columns(1000f))
    }
}
