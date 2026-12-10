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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

@Composable
internal fun MainActivity.SettingsProtection(onOpenData: () -> Unit) {
    val model = settingsViewModel
    val ui by model.state.collectAsStateWithLifecycle()
        Panel(Modifier.padding(top = 8.dp)) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { model.showShield() }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_shield), null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) { Text(I18n.tr("Щит приватности"), style = MaterialTheme.typography.titleMedium); Text(I18n.tr("Оценка защиты и советы, как её усилить"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Icon(RayIcons.Chevron, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Divider()
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { model.showJournal() }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(RayIcons.Journal, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) { Text(I18n.tr("Журнал соединений"), style = MaterialTheme.typography.titleMedium); Text(I18n.tr("Куда ходит трафик: через VPN, напрямую или заблокирован"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Icon(RayIcons.Chevron, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Divider()
            SwitchRow("Kill switch", "Если Xray упадёт или связь оборвётся, трафик блокируется, пока вы не нажмёте «Отключиться». Если приложение закроет система, защита пропадёт: для постоянной защиты включите «Постоянный VPN» и блокировку соединений без VPN в настройках Android.", ui.killSwitch) { model.setKillSwitch(it) }
            Divider()
            SwitchRow("Переподключаться при смене сети", "Wi-Fi ↔ мобильная сеть: Xray перезапускается сам.", ui.reconnectNet) { model.setReconnectNet(it) }
            Divider()
            SwitchRow("Перезапускать Xray для Hysteria2", "Помогает, когда соединение через Hysteria2 со временем перестаёт отвечать: Xray перезапускается по таймеру. Туннель остаётся включённым, обрываются только открытые сейчас соединения. Действует только для серверов Hysteria2.", ui.hyRestart) { model.setHyRestart(it) }
            if (ui.hyRestart) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    var restartDraft by remember(ui.hyRestartMin) { mutableIntStateOf(ui.hyRestartMin) }
                    Text(I18n.tr("Каждые ${restartDraft} мин"), style = MaterialTheme.typography.labelLarge)
                    Slider(restartDraft.toFloat(), { restartDraft = HyRestart.clamp(it.toInt()) }, valueRange = HyRestart.MIN.toFloat()..HyRestart.MAX.toFloat(), onValueChangeFinished = { model.setHyRestartMin(restartDraft) })
                }
            }
            Divider()
            SwitchRow("Автопереключение серверов", "Если сервер перестал отвечать, приложение само перейдёт на другой: сначала избранные, потом с лучшим пингом.", ui.autoSwitch) { model.setAutoSwitch(it) }
            Divider()
            SwitchRow("Проверять защиту после подключения", "Через несколько секунд после подключения приложение проверяет типичные локальные порты и IP через VPN. Прямой IP запрашивается только с отдельного согласия. Работает, пока приложение открыто. При проблеме покажет сообщение.", ui.shieldAuto) { model.setShieldAuto(it) }
            Divider()
            SwitchRow("Блокировка приложения", "При входе в приложение, если вы вышли из него больше чем на ${AppLock.GRACE_SEC} секунд, нужно подтвердить личность: отпечаток, PIN или рисунок телефона. Защищает ссылки, серверы и настройки от того, кто взял разблокированный телефон. VPN при этом работает как обычно. Пока включено, снимки экрана запрещены.", ui.appLock) { on ->
                model.setAppLock(on)
            }
            Divider()
            SwitchRow("Приватные уведомления", "На заблокированном экране уведомление VPN и сценариев не показывает название сервера: только «${BRAND}» и короткую фразу. На разблокированном экране всё как раньше. Применится при следующем обновлении уведомления (например, при следующем подключении).", ui.privateNotif) { model.setPrivateNotif(it) }
            Divider()
            SwitchRow("Скрывать экран от скриншотов", "Снимки и запись экрана запрещены, в списке недавних приложений окно пустое: ссылки и QR-коды серверов не попадут на скриншот. Выключите, если хотите сделать скриншот приложения.", ui.secureScreen) { model.setSecureScreen(it) }
            Divider()
            Column(Modifier.padding(16.dp)) {
                FilledTonalButton({ runCatching { startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) } }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Системный постоянный VPN")) }
                Text(I18n.tr("Выберите там ${BRAND} и включите «Блокировать соединения без VPN»: защита сработает, даже если приложение закроют."), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Panel(Modifier.padding(top = 12.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text(I18n.tr("Данные и резервные копии"), style = MaterialTheme.typography.titleMedium)
                FilledTonalButton(onOpenData, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Открыть управление данными")) }
            }
        }
}
