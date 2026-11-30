@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package app.rayclient

import androidx.compose.material.icons.rounded.*
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun MainActivity.SettingsConnection() {
    val act = this
    val model = settingsViewModel
    val ui by model.state.collectAsStateWithLifecycle()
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
                Text(if (ignoring) I18n.tr("Экономия заряда для приложения отключена: система реже закрывает VPN в фоне.")
                    else I18n.tr("Для приложения включена экономия заряда: на части телефонов система может закрыть VPN в фоне."),
                    style = MaterialTheme.typography.bodyMedium, color = if (ignoring) Pal.Green else Pal.Amber)
                if (!ignoring) FilledTonalButton({
                    runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }.onFailure {
                        runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + packageName))) }
                    }
                }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Открыть настройки экономии заряда")) }
                if (!ignoring) Text(I18n.tr("В списке найдите приложение и выберите «Не оптимизировать» (или «Без ограничений»)."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Background.hint(android.os.Build.MANUFACTURER), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(I18n.tr("Названия пунктов зависят от версии прошивки."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        GroupTitle("Работа в фоне (root)", "Нужен root. Вместо ручной настройки команды root исключают приложение из экономии заряда и разрешают работу в фоне. Меняется только это приложение, после подтверждения. «Сбросить к умолчанию» возвращает системные значения, в том числе убирает исключение из экономии заряда, даже если вы включили его вручную раньше. Команды взяты по памяти и на вашей прошивке не проверялись. Автозапуск оболочек производителей так не включается.")
        Panel {
            var confirmBg by remember { mutableStateOf(0) }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!ui.rootOn) Text(I18n.tr("Функция выключена: включите «Root-функции» в «Настройки → Сервис → Root»."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else {
                    ui.bgRootInfo?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton({ confirmBg = 1 }, enabled = !ui.bgRootBusy, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (ui.bgRootBusy) I18n.tr("Работаю…") else I18n.tr("Применить (root)")) }
                        FilledTonalButton({ BgRoot.run(act, 0) }, enabled = !ui.bgRootBusy, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Проверить (root)")) }
                    }
                    FilledTonalButton({ confirmBg = 2 }, enabled = !ui.bgRootBusy, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Сбросить к умолчанию (root)")) }
                }
            }
            if (confirmBg != 0) RayConfirmDialog(
                title = if (confirmBg == 1) I18n.tr("Разрешить работу в фоне?") else I18n.tr("Сбросить к умолчанию?"),
                message = if (confirmBg == 1) I18n.tr("Через root будут выполнены три команды только для ${BRAND}: исключение из экономии заряда (dumpsys deviceidle whitelist) и разрешение работы в фоне (cmd appops RUN_IN_BACKGROUND и RUN_ANY_BACKGROUND). Менеджер root может спросить разрешение.")
                    else I18n.tr("Через root будут выполнены три команды только для ${BRAND}: приложение уберут из исключений экономии заряда, а разрешения работы в фоне вернут к значениям по умолчанию."),
                confirmLabel = I18n.tr("Выполнить"),
                onConfirm = { BgRoot.run(act, confirmBg); confirmBg = 0 },
                onDismiss = { confirmBg = 0 }
            )
        }
        GroupTitle("Подписки")
        Panel {
            SwitchRow("Автообновление", "Обновление идёт в фоне, в том числе при закрытом приложении. Идентификатор устройства панели не передаётся.", ui.autoUpd) { model.setAutoUpd(it) }
            if (ui.autoUpd) {
                var txt by remember { mutableStateOf(ui.updMinutes.toString()) }
                OutlinedTextField(txt, { v -> txt = v.filter { it.isDigit() }.take(5); txt.toIntOrNull()?.let { n -> model.setUpdMinutes(n.coerceAtLeast(15)) } },
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), singleLine = true, label = { Text(I18n.tr("Каждые, минут (не меньше 15)")) })
            }
        }
        GroupTitle("Мониторинг серверов", "Приложение по расписанию быстро проверяет серверы и копит историю. По ней считается рейтинг стабильности, ею пользуются «Авто-выбор» и автопереключение.")
        Panel {
            SwitchRow("Фоновый мониторинг", "Приложение само проверяет все серверы и копит историю: из неё считается рейтинг стабильности, ею пользуются «Авто-выбор» и автопереключение. Примерно 300 КБ за круг.", ui.monitor) { model.setMonitor(it) }
            if (ui.monitor) {
                Divider()
                SwitchRow("Только по Wi-Fi", "Не тратить мобильный трафик на проверки.", ui.monitorWifi) { model.setMonitorWifi(it) }
                var mm by remember { mutableStateOf(ui.monitorMin.toString()) }
                OutlinedTextField(mm, { v -> mm = v.filter { it.isDigit() }.take(4); mm.toIntOrNull()?.let { n -> model.setMonitorMin(n.coerceAtLeast(15)) } },
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), singleLine = true, label = { Text(I18n.tr("Каждые, минут (не меньше 15)")) })
            }
            Divider()
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(I18n.tr("Записей в истории: ${ui.historyCount}"), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                var confirmClear by remember { mutableStateOf(false) }
                TextButton({ confirmClear = true }, modifier = Modifier.heightIn(min = 48.dp), enabled = ui.historyCount > 0) { Text(I18n.tr("Очистить"), color = Pal.Red) }
                if (confirmClear) RayConfirmDialog(title = I18n.tr("Очистить историю замеров?"),
                    message = I18n.tr("Рейтинг серверов будет рассчитываться заново. Серверы и подписки останутся."), confirmLabel = I18n.tr("Очистить"), destructive = true,
                    onConfirm = { confirmClear = false; model.clearHealth() }, onDismiss = { confirmClear = false })
            }
        }
}
