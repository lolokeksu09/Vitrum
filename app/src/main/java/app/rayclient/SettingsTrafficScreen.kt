@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package app.rayclient

import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun MainActivity.SettingsTraffic() {
    val act = this
    val model = settingsViewModel
    val ui by model.state.collectAsStateWithLifecycle()
    val diagnostic = diagnosticViewModel
    val diagnostics by diagnostic.state.collectAsStateWithLifecycle()
    var confirmTrafficClear by remember { mutableStateOf(false) }
    GroupTitle("Статистика трафика", "Сколько данных прошло через приложение, пока VPN был подключён: счётчик системы для приложения (зашифрованный обмен с сервером, прямой трафик и служебные запросы). Нужен, чтобы следить за лимитом тарифа. Это не счёт оператора: он может отличаться. Хранится только на телефоне, до 62 дней.")
    Panel {
        val tick = TrafficLog.tick   // перерисовка при новых данных
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            fun row(label: String, v: Pair<Long, Long>) = Triple(label, v, v.first + v.second)
            listOf(row("Сегодня", TrafficLog.lastDays(1)), row("7 дней", TrafficLog.lastDays(7)), row("Этот месяц", TrafficLog.month())).forEach { (label, v, total) ->
                AdaptiveLabelValue(
                    label = { Text(I18n.tr(label), it, style = MaterialTheme.typography.bodyLarge) },
                    value = { Text("↓ ${size(v.first)}  ↑ ${size(v.second)}  = ${size(total)}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant) }
                )
            }
            Text(I18n.tr("По мобильной сети: сегодня ${size(TrafficLog.mobileLastDays(1))} · 7 дней ${size(TrafficLog.mobileLastDays(7))} · месяц ${size(TrafficLog.mobileMonth())}"),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            val rows = TrafficLog.byDay(7)
            val peak = (rows.maxOfOrNull { it.second + it.third } ?: 0L).coerceAtLeast(1L)
            rows.forEach { (d, rx, tx) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(d.substring(5), Modifier.widthIn(min = 52.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    UsageBar((rx + tx).toFloat() / peak, Modifier.weight(1f).padding(horizontal = 8.dp), height = 6.dp)
                    Text(size(rx + tx), Modifier.widthIn(min = 64.dp), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), textAlign = TextAlign.End)
                }
            }
            var lim by remember { mutableStateOf(if (ui.trafficLimitGb > 0) ui.trafficLimitGb.toString() else "") }
            OutlinedTextField(lim, { v -> lim = v.filter { it.isDigit() }.take(5); model.setTrafficLimitGb(lim.toIntOrNull() ?: 0) }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true,
                label = { Text(I18n.tr("Лимит за месяц, ГБ")) }, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                supportingText = { Text(I18n.tr("Пусто или 0: не предупреждать. Иначе уведомление при 80 % и при 100 % лимита, по разу в месяц.")) })
            if (ui.trafficLimitGb > 0) SwitchRow("Лимит только по мобильной сети", "Wi-Fi в лимит не входит. Тип сети определяется раз в несколько секунд, поэтому разбивка приблизительная; общий итог выше не меняется.", ui.trafficLimitMobileOnly) { model.setTrafficLimitMobileOnly(it) }
            if (ui.trafficLimitGb > 0) {
                val used = TrafficLimit.used(TrafficLog.month().let { it.first + it.second }, TrafficLog.mobileMonth(), ui.trafficLimitMobileOnly); val limit = ui.trafficLimitGb.toLong() * 1024 * 1024 * 1024
                UsageBar(used.toFloat() / limit, Modifier.fillMaxWidth(), color = if (used >= limit) Pal.Red else if (used * 10 >= limit * 8) Pal.Amber else Pal.Green, height = 6.dp)
            }
            TextButton({ confirmTrafficClear = true }, Modifier.padding(top = 4.dp).heightIn(min = 48.dp)) { Text(I18n.tr("Сбросить статистику")) }
        }
    }
    GroupTitle("Трафик по приложениям", "Какие приложения расходуют трафик по Wi-Fi и по мобильной сети. Нужен «Доступ к истории использования» (особое разрешение, выдаётся в системных настройках). Приложение читает только счётчики трафика на этом телефоне и никуда их не отправляет.")
    Panel {
        var period by remember { mutableStateOf(AppTraffic.Period.TODAY) }
        var tick by remember { mutableIntStateOf(0) }
        val access = remember(tick) { AppTraffic.hasAccess(act) }
        fun load(p: AppTraffic.Period) = diagnostic.loadTraffic(p)
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!access) {
                Text(I18n.tr("Доступ к истории использования не выдан."), style = MaterialTheme.typography.bodyMedium)
                FilledTonalButton({ AppTraffic.openAccessSettings(act) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Открыть настройки доступа")) }
                TextButton({ tick++ }, contentPadding = PaddingValues(0.dp), modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Я выдал доступ: проверить снова")) }
            } else {
                Segmented(listOf(I18n.tr("Сегодня"), I18n.tr("7 дней"), I18n.tr("Месяц")), period.ordinal) { period = AppTraffic.Period.entries[it]; load(period) }
                FilledTonalButton({ load(period) }, enabled = !diagnostics.appTrafficBusy, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (diagnostics.appTrafficBusy) I18n.tr("Считаю…") else I18n.tr("Показать")) }
                val r = diagnostics.appTraffic
                if (r == null || r.period != period) Text(I18n.tr("Нажмите «Показать»."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else {
                    if (r.rows.isEmpty()) Text(I18n.tr("За этот период данных нет."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val peak = r.rows.maxOfOrNull { it.total }?.coerceAtLeast(1L) ?: 1L
                    r.rows.take(15).forEach { row ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(row.label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                Text(size(row.total), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
                            }
                            UsageBar(row.total.toFloat() / peak, Modifier.fillMaxWidth(), height = 4.dp)
                            Text(if (r.mobileKnown) I18n.tr("Wi-Fi ${size(row.wifi)} · мобильная ${size(row.mobile)}") else "Wi-Fi ${size(row.wifi)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (!r.mobileKnown) Text(I18n.tr("Мобильную сеть система не отдала: показан только Wi-Fi."), style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
                    if (r.rows.size > 15) Text(I18n.tr("Показаны 15 самых больших из ${r.rows.size}."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (confirmTrafficClear) RayConfirmDialog(
        title = I18n.tr("Сбросить статистику"), message = I18n.tr("Будет удалена локальная история трафика. Настройки VPN не изменятся."),
        confirmLabel = I18n.tr("Очистить"), destructive = true,
        onConfirm = { confirmTrafficClear = false; diagnostic.clearTraffic() }, onDismiss = { confirmTrafficClear = false })
}
