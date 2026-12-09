package app.rayclient

import org.junit.Assert.*
import org.junit.Test

class GameAnalysisPolicyTest {
    private fun row(id: String, samples: List<Int>) =
        GameStats.row(id, id, Series(1, samples, ""))

    @Test fun rawSeriesIsIndependentOfMutableInputAndNeverSynthesized() {
        val input = mutableListOf(0, 40, -1, 25)
        val r = row("a", input)
        input[0] = 900
        assertEquals(listOf(0, 40, -1, 25), GameAnalysisPolicy.series(r))
        val legacy = GameRow("b", "b", 50, 30, 70, 5, 0, 1, "", 12, 12)
        assertNull(GameAnalysisPolicy.series(legacy))
        assertNull(GameAnalysisPolicy.series(row("long", List(13) { 4 })))
    }

    @Test fun overviewDoesNotCountUnattemptedRequestsAsLosses() {
        val full = row("a", List(12) { if (it == 0) -1 else 40 })
        val partial = row("b", listOf(10, -1))
        val empty = row("c", emptyList())
        val invalid = GameRow("d", "d", -1, -1, -1, 0, 0, 0, "", 20, 20)
        assertEquals(GameBatchOverview(4, 1, 14, 12),
            GameAnalysisPolicy.overview(listOf(full, partial, empty, invalid)))
    }

    @Test fun sharedScaleUsesActualResponsesAndNeverZero() {
        assertEquals(100, GameAnalysisPolicy.chartScale(listOf(emptyList(), listOf(-1, 0, 30))))
        assertEquals(240, GameAnalysisPolicy.chartScale(listOf(listOf(40, 120), listOf(240, -1))))
    }

    @Test fun comparisonKeepsThreeCurrentDistinctIdsInSelectionOrder() {
        val rows = listOf("a", "b", "c", "d").map { row(it, listOf(10)) }
        val selection = listOf("b", "b", "missing", "a", "c", "d")
        assertEquals(listOf("b", "a", "c"), GameAnalysisPolicy.retain(selection, rows))
        assertEquals(listOf("b", "a", "c"), GameAnalysisPolicy.toggle(selection, "d", rows))
        assertEquals(listOf("a", "c"), GameAnalysisPolicy.toggle(selection, "b", rows))
        assertEquals(listOf("b", "a", "c"), GameAnalysisPolicy.comparison(selection, rows).map { it.id })
        assertEquals(listOf("a"), GameAnalysisPolicy.retain(selection, listOf(rows.first())))
    }
}
