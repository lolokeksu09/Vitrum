@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package app.rayclient

import androidx.compose.material.icons.rounded.*
import android.content.Intent
import android.provider.Settings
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
import androidx.compose.ui.unit.dp

@Composable
internal fun MainActivity.SettingsConnection() {
    val act = this
    val model = settingsViewModel
    val ui by model.state.collectAsStateWithLifecycle()
    var backgroundHelp by rememberSaveable { mutableStateOf(false) }
    var subscriptionSchedule by rememberSaveable { mutableStateOf(false) }
    var monitorSchedule by rememberSaveable { mutableStateOf(false) }
        GroupTitle("Запуск")
        Panel {
            SwitchRow("При открытии приложения", "Подключится к выбранному серверу.", ui.autoOpen) { model.setAutoOpen(it) }
            Divider()
            SwitchRow("При включении телефона", "Один раз подтвердите разрешение VPN в приложении. На части прошивок нужен автозапуск в системных настройках.", ui.autoBoot) { model.setAutoBoot(it) }
        }
        GroupTitle("Работа в фоне", "Чтобы VPN не отключался, когда приложение свёрнуто, на многих телефонах нужно исключить его из экономии заряда и разрешить автозапуск. Приложение само этого сделать не может, это настройки системы.")
        Panel {
            var ignoring by remember { mutableStateOf(Background.ignoringBatteryOptimizations(act)) }
            // после возврата из системных настроек состояние обновляется
            DisposableEffect(Unit) {
                val ob = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) ignoring = Background.ignoringBatteryOptimizations(act) }
                act.lifecycle.addObserver(ob); onDispose { act.lifecycle.removeObserver(ob) }
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(if (ignoring) RayIcons.Check else RayIcons.Info, null,
                        tint = if (ignoring) MaterialTheme.colorScheme.primary else Pal.Amber)
                    Text(I18n.tr(if (ignoring) "Экономия заряда отключена" else "Экономия заряда включена"),
                        style = MaterialTheme.typography.titleSmall,
                        color = if (ignoring) MaterialTheme.colorScheme.onSurface else Pal.Amber)
                }
                Text(I18n.tr(if (ignoring) "Система реже закрывает VPN в фоне." else "Система может закрыть VPN в фоне."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!ignoring) FilledTonalButton({
                    runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }.onFailure {
                        runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + packageName))) }
                    }
                }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Открыть настройки экономии заряда")) }
                TextButton({ backgroundHelp = !backgroundHelp }, Modifier.heightIn(min = 48.dp)) {
                    Text(I18n.tr(if (backgroundHelp) "Скрыть инструкцию" else "Инструкция для телефона"))
                    Spacer(Modifier.width(6.dp))
                    Icon(RayIcons.Chevron, null, Modifier.size(18.dp).rotate(if (backgroundHelp) 90f else 0f))
                }
                if (backgroundHelp) {
                    if (!ignoring) Text(I18n.tr("В списке найдите приложение и выберите «Не оптимизировать» (или «Без ограничений»)."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(I18n.tr(Background.hint(android.os.Build.MANUFACTURER)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(I18n.tr("Названия пунктов зависят от версии прошивки."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        GroupTitle("Подписки")
        Panel {
            SwitchRow("Автообновление", "Обновление идёт в фоне, в том числе при закрытом приложении. Идентификатор устройства панели не передаётся.", ui.autoUpd) { model.setAutoUpd(it) }
            if (ui.autoUpd) {
                Divider()
                ConnectionScheduleRow("Интервал обновления", ui.updMinutes, subscriptionSchedule) {
                    subscriptionSchedule = !subscriptionSchedule
                }
                if (subscriptionSchedule) {
                    ConnectionIntervalEditor(ui.updMinutes, 5) { model.setUpdMinutes(it) }
                }
            }
        }
        GroupTitle("Мониторинг серверов", "Приложение по расписанию проверяет серверы. История используется для рейтинга стабильности, Smart Connect и автопереключения.")
        Panel {
            SwitchRow("Фоновый мониторинг", "Фоновые проверки пополняют историю для Smart Connect и рейтинга стабильности. Примерно 300 КБ за круг.", ui.monitor) { model.setMonitor(it) }
            if (ui.monitor) {
                Divider()
                SwitchRow("Только по Wi-Fi", "Не тратить мобильный трафик на проверки.", ui.monitorWifi) { model.setMonitorWifi(it) }
                Divider()
                ConnectionScheduleRow("Интервал проверок", ui.monitorMin, monitorSchedule) {
                    monitorSchedule = !monitorSchedule
                }
                if (monitorSchedule) {
                    ConnectionIntervalEditor(ui.monitorMin, 4) { model.setMonitorMin(it) }
                }
            }
            Divider()
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(I18n.tr("Записей в истории: ${ui.historyCount}"), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                var confirmClear by remember { mutableStateOf(false) }
                TextButton({ confirmClear = true }, modifier = Modifier.heightIn(min = 48.dp), enabled = ui.historyCount > 0) { Text(I18n.tr("Очистить"), color = MaterialTheme.colorScheme.error) }
                if (confirmClear) RayConfirmDialog(title = I18n.tr("Очистить историю замеров?"),
                    message = I18n.tr("Рейтинг серверов будет рассчитываться заново. Серверы и подписки останутся."), confirmLabel = I18n.tr("Очистить"), destructive = true,
                    onConfirm = { confirmClear = false; model.clearHealth() }, onDismiss = { confirmClear = false })
            }
        }
}

/** A compact summary of the saved interval; expanding it never changes the schedule. */
@Composable
private fun ConnectionScheduleRow(title: String, minutes: Int, expanded: Boolean, onClick: () -> Unit) {
    val interval = ConnectionIntervalPolicy.display(minutes)
    val summary = I18n.tr(when (interval.unit) {
        ConnectionIntervalUnit.DAYS -> "${interval.value} сут."
        ConnectionIntervalUnit.HOURS -> "${interval.value} ч"
        ConnectionIntervalUnit.MINUTES -> "${interval.value} мин"
    })
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .semantics { stateDescription = I18n.tr(if (expanded) "Развёрнуто" else "Свёрнуто") }
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(I18n.tr(title), style = MaterialTheme.typography.titleSmall)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(RayIcons.Chevron, null, Modifier.size(20.dp).rotate(if (expanded) 90f else 0f),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ConnectionIntervalEditor(minutes: Int, maxDigits: Int, onMinutes: (Int) -> Unit) {
    // Preserve the existing per-edit update behavior and the 15-minute minimum.
    var draft by remember { mutableStateOf(minutes.toString()) }
    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
        OutlinedTextField(draft, { input ->
            draft = ConnectionIntervalPolicy.filter(input, maxDigits)
            ConnectionIntervalPolicy.minutes(draft)?.let(onMinutes)
        }, Modifier.fillMaxWidth(), singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
            label = { Text(I18n.tr("Каждые, минут (не меньше 15)")) },
            supportingText = {
                if (draft.toIntOrNull()?.let { it < 15 } == true)
                    Text(I18n.tr("Минимальный интервал — 15 минут."))
            })
    }
}
