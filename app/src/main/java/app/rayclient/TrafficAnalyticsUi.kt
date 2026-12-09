package app.rayclient

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun TrafficAnalyticsPanel(daily: List<TrafficDay>, modifier: Modifier = Modifier) {
    var period by rememberSaveable { mutableStateOf(TrafficAnalyticsPeriod.WEEK) }
    var selectedDate by rememberSaveable { mutableStateOf<String?>(null) }
    val chart = remember(daily, period) { TrafficAnalyticsPolicy.project(daily, period) }
    val selected = TrafficAnalyticsPolicy.select(chart, selectedDate)
    val scheme = MaterialTheme.colorScheme
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = scheme.surfaceContainer) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(I18n.tr("Аналитика трафика"), style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold)
            Segmented(TrafficAnalyticsPeriod.entries.map { I18n.tr(it.title) }, period.ordinal) {
                period = TrafficAnalyticsPeriod.entries[it]
                selectedDate = null
            }
            Text(size(chart.totals.total), style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold)
            Text(I18n.tr("Дни с записью") + ": " + chart.recorded + "/" + chart.days.size,
                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            AdaptiveActionPair(
                first = { m -> TrafficMetric(m, "Загрузка", size(chart.totals.rx), scheme.primary) },
                second = { m -> TrafficMetric(m, "Отдача", size(chart.totals.tx), Pal.Blue) }
            )
            Text(I18n.tr("Мобильная сеть") + " · ≈ " + size(chart.totals.mobile),
                style = MaterialTheme.typography.bodyMedium)
            if (chart.days.isNotEmpty()) {
                Text(I18n.tr("Максимум за день") + ": " + size(chart.days.maxOfOrNull { it.totals?.total ?: 0L } ?: 0L),
                    style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                key(period) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        chart.days.forEach { day ->
                            key(day.date) {
                                TrafficDayBar(day, chart, selected?.date == day.date,
                                    onSelect = { selectedDate = day.date })
                            }
                        }
                    }
                }
                Text(I18n.tr("Новые дни слева. Нажмите на день; прокрутите для остальных."),
                    style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(9.dp).background(scheme.primary, CircleShape))
                    Text(I18n.tr("Загрузка"), style = MaterialTheme.typography.labelSmall)
                    Box(Modifier.size(9.dp).background(Pal.Blue, CircleShape))
                    Text(I18n.tr("Отдача"), style = MaterialTheme.typography.labelSmall)
                }
                selected?.let { day ->
                    HorizontalDivider(color = scheme.outlineVariant)
                    Text(day.date, style = MaterialTheme.typography.titleSmall)
                    val value = day.totals
                    if (value == null) Text(I18n.tr("Нет записи за этот день"), color = scheme.onSurfaceVariant)
                    else {
                        AdaptiveLabelValue(
                            label = { Text(I18n.tr("Загрузка"), it) },
                            value = { Text(size(value.rx)) })
                        AdaptiveLabelValue(
                            label = { Text(I18n.tr("Отдача"), it) },
                            value = { Text(size(value.tx)) })
                        AdaptiveLabelValue(
                            label = { Text(I18n.tr("Мобильная сеть"), it) },
                            value = { Text("≈ " + size(value.mobile)) })
                    }
                }
            } else Text(I18n.tr("Нет данных"), color = scheme.onSurfaceVariant)
            Text(I18n.tr("Счётчики приложения во время работы VPN. Пропуски не означают нулевой трафик устройства; мобильная разбивка приблизительная."),
                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TrafficMetric(modifier: Modifier, label: String, value: String, tint: Color) {
    Column(modifier.padding(vertical = 4.dp)) {
        Text(I18n.tr(label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
        Box(Modifier.padding(top = 4.dp).height(3.dp).width(28.dp).background(tint, RoundedCornerShape(2.dp)))
    }
}

@Composable
private fun TrafficDayBar(day: TrafficDay, chart: TrafficAnalyticsSnapshot, selected: Boolean, onSelect: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val download = scheme.primary
    val upload = Pal.Blue
    val muted = scheme.outline
    val value = day.totals
    val label = day.date + " · " + (value?.let { I18n.tr("Загрузка") + " " + size(it.rx) + " · " +
        I18n.tr("Отдача") + " " + size(it.tx) } ?: I18n.tr("Нет записи за этот день"))
    Column(Modifier.widthIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
        .background(if (selected) scheme.primaryContainer else Color.Transparent)
        .selectable(selected, role = Role.Tab, onClick = onSelect)
        .semantics { contentDescription = label }.padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.width(32.dp).height(100.dp)) {
            val bottom = size.height - 2.dp.toPx()
            val barWidth = size.width * 0.62f
            val left = (size.width - barWidth) / 2f
            if (value == null) {
                drawLine(muted, Offset(left, bottom), Offset(left + barWidth, bottom), 1.dp.toPx())
            } else {
                val rx = chart.fraction(value.rx) * bottom
                val tx = chart.fraction(value.tx) * bottom
                if (rx > 0f) drawRect(download, Offset(left, bottom - rx), Size(barWidth, rx))
                if (tx > 0f) drawRect(upload, Offset(left, (bottom - rx - tx).coerceAtLeast(0f)), Size(barWidth, tx))
                if (rx == 0f && tx == 0f) drawCircle(download, 2.dp.toPx(), Offset(size.width / 2f, bottom))
            }
        }
        Text(day.date.takeLast(2), style = MaterialTheme.typography.labelMedium,
            color = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant)
    }
}
