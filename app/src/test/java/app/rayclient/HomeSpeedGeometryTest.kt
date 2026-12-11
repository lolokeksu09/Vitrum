package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class HomeSpeedGeometryTest {
    private fun points(history: List<Long>, width: Float = 100f, height: Float = 40f): List<Pair<Float, Float>> =
        buildList { HomeSpeedGeometry.points(history, width, height) { _, x, y -> add(x to y) } }

    @Test fun emptyAndSingleSampleHaveNoPath() {
        assertTrue(points(emptyList()).isEmpty())
        assertTrue(points(listOf(10L)).isEmpty())
    }

    @Test fun coordinatesMatchExistingChartScale() {
        assertEquals(listOf(0f to 40f, 50f to 0f, 100f to 20f), points(listOf(0L, 100L, 50L)))
    }

    @Test fun zeroAndNegativeSamplesStayOnBaseline() {
        assertEquals(listOf(0f to 40f, 50f to 40f, 100f to 40f), points(listOf(0L, -10L, 0L)))
    }

    @Test fun largeValuesAndAdaptiveDimensionsKeepFiniteCoordinates() {
        val rows = points(listOf(0L, Long.MAX_VALUE, Long.MAX_VALUE / 2), 300f, 80f)
        assertEquals(0f, rows.first().first, 0f)
        assertEquals(300f, rows.last().first, 0f)
        assertEquals(0f, rows[1].second, 0f)
        assertTrue(rows.all { it.first.isFinite() && it.second.isFinite() })
        assertEquals(listOf(0f to 0f, 0f to 0f), points(listOf(1L, 2L), 0f, 0f))
    }

    @Test fun fortySamplesKeepOrderAndResizeWithDrawingArea() {
        val history = (0L until 40L).toList()
        val small = points(history, 78f, 39f)
        val large = points(history, 156f, 78f)
        assertEquals(40, small.size)
        small.zip(large).forEach { (a, b) ->
            assertEquals(a.first * 2f, b.first, 0.0001f)
            assertEquals(a.second * 2f, b.second, 0.0001f)
        }
    }
}
