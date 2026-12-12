@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package app.rayclient

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.rotate
import kotlin.math.roundToInt
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.net.Uri

@Composable
internal fun ServerComparisonDialog(model: ServerCatalogViewModel, comparison: List<String>, onDismiss: () -> Unit) {
    val period by model.comparisonPeriod.collectAsStateWithLifecycle()
    val history by model.comparisonHistory.collectAsStateWithLifecycle()
    val rows = history?.takeIf { it.period == period && it.rows.map { row -> row.id } == comparison }?.rows
    RayDialogFrame(title = I18n.tr("Сравнение серверов"), onDismiss = onDismiss,
        content = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Segmented(listOf("24 часа", "7 дней").map(I18n::tr), period.ordinal) {
                    model.setComparisonPeriod(CatalogHistoryPeriod.entries[it])
                }
                Text(I18n.tr("Сравнивайте одинаковые методы. Показаны только сохранённые замеры, а не непрерывное наблюдение."), style = MaterialTheme.typography.bodySmall)
                if (comparison.isEmpty()) Text(I18n.tr("Нет данных"))
                else if (rows == null) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                } else rows.forEachIndexed { index, row ->
                    if (index > 0) HorizontalDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(row.name, style = MaterialTheme.typography.titleSmall)
                        Text(I18n.tr("Последняя задержка") + ": " +
                            (row.ping?.takeIf { it >= 0 }?.let { "$it " + I18n.tr("мс") } ?: "—"),
                            style = MaterialTheme.typography.bodySmall)
                        if (row.isAuto) Text(I18n.tr("История авто-сервера может относиться к предыдущей конфигурации."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (row.methods.isEmpty()) Text(I18n.tr("Нет данных"), style = MaterialTheme.typography.bodySmall)
                        row.methods.forEach { stat ->
                            val method = when (stat.method) {
                                HealthMethod.HEAD -> "HEAD"
                                HealthMethod.QUICK -> I18n.tr("Быстрый HEAD")
                                HealthMethod.MONITOR -> I18n.tr("Мониторинг серверов")
                                HealthMethod.GAME -> I18n.tr("Игровой HTTP-тест")
                                HealthMethod.UNKNOWN -> I18n.tr("Метод неизвестен")
                            }
                            val success = (100.0 * stat.successes / stat.count).roundToInt()
                            Text(method, style = MaterialTheme.typography.labelLarge)
                            Text(I18n.tr("Успешные ответы: ${stat.successes}/${stat.count}") + " · $success%",
                                style = MaterialTheme.typography.bodySmall)
                            if (stat.medianMs != null) Text(I18n.tr("Медиана") + ": ${stat.medianMs} " + I18n.tr("мс") +
                                " · P90: " + (stat.p90Ms?.let { "$it " + I18n.tr("мс") } ?: "—"),
                                style = MaterialTheme.typography.bodySmall)
                            val last = java.text.DateFormat.getDateTimeInstance(
                                java.text.DateFormat.SHORT, java.text.DateFormat.SHORT, I18n.locale
                            ).format(java.util.Date(stat.lastAt))
                            Text(last, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Text(I18n.tr("P90 — задержка, в которую уложились 90% успешных замеров. Нужно не менее 10 успешных замеров."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }, confirmButton = { TextButton({ model.clearComparison(); onDismiss() }) { Text(I18n.tr("Очистить")) } },
        dismissButton = { TextButton(onDismiss) { Text(I18n.tr("Закрыть")) } })
}
