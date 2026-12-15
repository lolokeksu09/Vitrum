package app.rayclient

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** Draw measured responses only. A failed request has a cross and breaks the line;
 * unattempted slots remain empty. All compared series use the same vertical scale. */
@Composable
internal fun GameSeriesChart(samples: List<Int>, slots: Int, scaleMs: Int, modifier: Modifier = Modifier) {
    if (samples.isEmpty() || slots < samples.size) return
    val accent = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val failed = Pal.Red
    Canvas(modifier.fillMaxWidth().height(104.dp)) {
        val inset = 6.dp.toPx().coerceAtMost(size.width / 2)
        val top = 6.dp.toPx().coerceAtMost(size.height / 2)
        val bottom = size.height - top
        val usable = (size.width - 2 * inset).coerceAtLeast(0f)
        for (i in 0..4) {
            val y = top + (bottom - top) * i / 4f
            drawLine(grid, Offset(inset, y), Offset(size.width - inset, y))
        }
        var previous: Offset? = null
        samples.forEachIndexed { index, value ->
            val x = inset + if (slots == 1) usable / 2 else usable * index / (slots - 1)
            if (value < 0) {
                val d = 3.dp.toPx()
                drawLine(failed, Offset(x - d, bottom - d), Offset(x + d, bottom + d), 1.5.dp.toPx())
                drawLine(failed, Offset(x + d, bottom - d), Offset(x - d, bottom + d), 1.5.dp.toPx())
                previous = null
            } else {
                val y = bottom - (bottom - top) * (value.toFloat() / scaleMs.coerceAtLeast(1)).coerceIn(0f, 1f)
                val point = Offset(x, y)
                previous?.let { drawLine(accent, it, point, 2.dp.toPx(), StrokeCap.Round) }
                drawCircle(accent, 2.5.dp.toPx(), point)
                previous = point
            }
        }
    }
}

@Composable
internal fun GameBatchOverviewPanel(overview: GameBatchOverview, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(I18n.tr("Сводка серии"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(I18n.tr("Серверы") + ": " + overview.servers +
                " · " + I18n.tr("Полные серии") + ": " + overview.complete,
                style = MaterialTheme.typography.bodyMedium)
            Text(I18n.tr("Успешные ответы: ${overview.responses}/${overview.attempted}"),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (overview.attempted > 0) {
                LinearProgressIndicator(
                    progress = { overview.responses.toFloat() / overview.attempted },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
            }
        }
    }
}

@Composable
internal fun GameComparisonPanel(rows: List<GameRow>, modifier: Modifier = Modifier) {
    if (rows.isEmpty()) return
    val maxMs = GameAnalysisPolicy.chartScale(rows.map { GameAnalysisPolicy.series(it).orEmpty() })
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(I18n.tr("Сравнение HTTP-замеров") + " · " + rows.size + "/" + GameAnalysisPolicy.COMPARE_LIMIT,
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(I18n.tr("Единая шкала") + ": 0–" + I18n.tr("$maxMs мс"),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            rows.forEachIndexed { index, row ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(row.name, style = MaterialTheme.typography.titleSmall)
                Text(I18n.tr("Среднее") + ": " + (GameDashboardPolicy.metrics(row).average?.let { I18n.tr("$it мс") } ?: "—"),
                    style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Text(I18n.tr("Успешные ответы: ${row.successCount}/${row.sampleCount}") +
                    " · " + I18n.tr("Выполнено замеров: ${row.sampleCount}/${SmartGamingPolicy.SERIES_SIZE}"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                GameQualityDetails(row, MaterialTheme.colorScheme.onSurfaceVariant)
                val samples = GameAnalysisPolicy.series(row)
                if (samples != null) {
                    GameSeriesChart(samples, SmartGamingPolicy.SERIES_SIZE, maxMs)
                    Text(samples.joinToString(" · ") { if (it >= 0) it.toString() else "×" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(I18n.tr("Подробные замеры недоступны"),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(I18n.tr("× — нет HTTP-ответа; пустые позиции не измерялись. Числа в мс."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Show only observed statistics; incomplete series remain inspectable, not recommended. */
@Composable
internal fun GameQualityDetails(row: GameRow, color: androidx.compose.ui.graphics.Color) {
    val quality = row.quality ?: return
    fun ms(value: Int?): String = value?.let { I18n.tr("$it мс") } ?: "—"
    Text(I18n.tr("Медиана") + ": " + ms(quality.medianMs) +
        " · P90: " + ms(quality.p90Ms),
        style = MaterialTheme.typography.bodySmall, color = color)
    Text(I18n.tr("Максимум неответов подряд: {0}".replace("{0}", quality.longestNoReply.toString())),
        style = MaterialTheme.typography.bodySmall, color = color)
    if (SmartGamingPolicy.eligible(row)) Text(I18n.tr("Оценка HTTP-серии: {0}".replace("{0}",
        kotlin.math.round(quality.score).toLong().toString())),
        style = MaterialTheme.typography.labelMedium, color = color)
}
