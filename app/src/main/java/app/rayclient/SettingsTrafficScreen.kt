@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package app.rayclient

import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun MainActivity.SettingsTraffic() {
    val act = this
    val model = trafficViewModel
    val ui by model.state.collectAsStateWithLifecycle()
    val diagnostic = diagnosticViewModel
    val diagnostics by diagnostic.appTrafficState.collectAsStateWithLifecycle()
    var confirmTrafficClear by remember { mutableStateOf(false) }
    TrafficAnalyticsPanel(ui.overview.daily)
    var limitExpanded by rememberSaveable { mutableStateOf(false) }
    GroupTitle("Как считается трафик", "Сколько данных прошло через приложение, пока VPN был подключён: счётчик системы для приложения (зашифрованный обмен с сервером, прямой трафик и служебные запросы). Нужен, чтобы следить за лимитом тарифа. Это не счёт оператора: он может отличаться. Хранится только на телефоне, до 62 дней.")
    Text(I18n.tr("Счётчик приложения, не оператора. История до 62 дней."), Modifier.padding(horizontal = 4.dp),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    HomeSectionHeading("Лимит трафика")
    Panel {
        val limit = ui.limit
        Column(Modifier.padding(VitrumVisualTokens.CONTENT_PADDING.dp),
            verticalArrangement = Arrangement.spacedBy(VitrumVisualTokens.INLINE_GAP.dp)) {
            if (!limit.enabled) Text(I18n.tr("Лимит не задан"), style = MaterialTheme.typography.titleMedium)
            if (limit.enabled) {
                Text(I18n.tr("Использовано") + ": " + I18n.tr(size(limit.used)) + " / " + I18n.tr(size(limit.bytes)),
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
                UsageBar(limit.progress, Modifier.fillMaxWidth(), color = when (limit.level) { 100 -> Pal.Red; 80 -> Pal.Amber; else -> Pal.Green }, height = 6.dp)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth().heightIn(min = VitrumVisualTokens.TOUCH_MIN.dp)
            .semantics { stateDescription = I18n.tr(if (limitExpanded) "Развёрнуто" else "Свёрнуто") }
            .clickable(role = Role.Button) { limitExpanded = !limitExpanded }
            .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(I18n.tr("Настроить лимит"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Icon(RayIcons.Chevron, null, Modifier.size(20.dp).rotate(if (limitExpanded) 90f else 0f),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (limitExpanded) Column(Modifier.padding(VitrumVisualTokens.CONTENT_PADDING.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(limit.text, model::setLimit, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true,
                label = { Text(I18n.tr("Лимит за месяц, ГБ")) }, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                supportingText = { Text(I18n.tr("Пусто или 0: не предупреждать. Иначе уведомление при 80 % и при 100 % лимита, по разу в месяц.")) })
            if (limit.enabled) SwitchRow("Лимит только по мобильной сети", "Wi-Fi в лимит не входит. Тип сети определяется раз в несколько секунд, поэтому разбивка приблизительная; общий итог выше не меняется.", ui.settings.mobileOnly) { model.setMobileOnly(it) }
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
                                Text(I18n.tr(size(row.total)), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
                            }
                            UsageBar(row.total.toFloat() / peak, Modifier.fillMaxWidth(), height = 4.dp)
                            Text(if (r.mobileKnown) I18n.tr("Wi-Fi ${size(row.wifi)} · мобильная ${size(row.mobile)}") else "Wi-Fi " + I18n.tr(size(row.wifi)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (!r.mobileKnown) Text(I18n.tr("Мобильную сеть система не отдала: показан только Wi-Fi."), style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
                    if (r.rows.size > 15) Text(I18n.tr("Показаны 15 самых больших из ${r.rows.size}."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    GroupTitle("Управление историей")
    Panel {
        Column(Modifier.padding(VitrumVisualTokens.CONTENT_PADDING.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(I18n.tr("Удаляется только локальная история трафика."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton({ confirmTrafficClear = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                Text(I18n.tr("Сбросить статистику"))
            }
        }
    }
    if (confirmTrafficClear) RayConfirmDialog(
        title = I18n.tr("Сбросить статистику"), message = I18n.tr("Будет удалена локальная история трафика. Настройки VPN не изменятся."),
        confirmLabel = I18n.tr("Очистить"), destructive = true,
        onConfirm = { confirmTrafficClear = false; model.clearHistory() }, onDismiss = { confirmTrafficClear = false })
}
