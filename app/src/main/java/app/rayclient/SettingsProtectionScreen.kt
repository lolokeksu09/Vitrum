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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

@Composable
internal fun MainActivity.SettingsProtection(onOpenData: () -> Unit) {
    val model = settingsViewModel
    val ui by model.state.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(false) }
    var privacyHelp by rememberSaveable { mutableStateOf(false) }

    GroupTitle("Защита соединения", "Если Xray упадёт или связь оборвётся, трафик блокируется, пока вы не нажмёте «Отключиться». Если приложение закроет система, защита пропадёт: для постоянной защиты включите «Постоянный VPN» и блокировку соединений без VPN в настройках Android.")
    Panel {
        SwitchRow("Kill switch", "Блокирует трафик при сбое VPN, пока туннель активен.", ui.killSwitch) { model.setKillSwitch(it) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(I18n.tr("Если система закроет Vitrum, встроенная защита может перестать работать."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FilledTonalButton({ runCatching { startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) } },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(I18n.tr("Системный постоянный VPN"))
            }
            Text(I18n.tr("Для постоянной защиты включите в Android постоянный VPN и блокировку соединений без VPN."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    GroupTitle("Проверки и журнал", "Через несколько секунд после подключения приложение проверяет типичные локальные порты и IP через VPN. Прямой IP запрашивается только с отдельного согласия. Работает, пока приложение открыто. При проблеме покажет сообщение.")
    Panel {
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
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow("Проверять защиту после подключения", "Проверяет IP через VPN и локальные порты. Прямой IP — только с отдельного согласия.", ui.shieldAuto) { model.setShieldAuto(it) }
    }

    GroupTitle("Конфиденциальность")
    Panel {
        SwitchRow("Блокировка приложения", "Требует подтверждения личности. Снимки экрана запрещены.", ui.appLock) { on ->
            model.setAppLock(on)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow("Приватные уведомления", "Скрывает имя сервера на экране блокировки.", ui.privateNotif) { model.setPrivateNotif(it) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SwitchRow("Скрывать экран от скриншотов", "Запрещает снимки и запись экрана.", ui.secureScreen) { model.setSecureScreen(it) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        ProtectionDisclosure("Подробнее о конфиденциальности", privacyHelp, { privacyHelp = !privacyHelp })
        if (privacyHelp) Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(I18n.tr("Блокировка приложения"), style = MaterialTheme.typography.titleSmall)
            Text(I18n.tr("При входе в приложение, если вы вышли из него больше чем на ${AppLock.GRACE_SEC} секунд, нужно подтвердить личность: отпечаток, PIN или рисунок телефона. Защищает ссылки, серверы и настройки от того, кто взял разблокированный телефон. VPN при этом работает как обычно. Пока включено, снимки экрана запрещены."), style = MaterialTheme.typography.bodySmall)
            Text(I18n.tr("Приватные уведомления"), style = MaterialTheme.typography.titleSmall)
            Text(I18n.tr("На заблокированном экране уведомление VPN и сценариев не показывает название сервера: только «${BRAND}» и короткую фразу. На разблокированном экране всё как раньше. Применится при следующем обновлении уведомления (например, при следующем подключении)."), style = MaterialTheme.typography.bodySmall)
            Text(I18n.tr("Скрывать экран от скриншотов"), style = MaterialTheme.typography.titleSmall)
            Text(I18n.tr("Снимки и запись экрана запрещены, в списке недавних приложений окно пустое: ссылки и QR-коды серверов не попадут на скриншот. Выключите, если хотите сделать скриншот приложения."), style = MaterialTheme.typography.bodySmall)
        }
    }

    GroupTitle("Стабильность соединения")
    Panel {
        val enabled = listOf(ui.reconnectNet, ui.hyRestart, ui.autoSwitch).count { it }
        ProtectionDisclosure("Дополнительные параметры соединения", expanded, { expanded = !expanded },
            subtitle = I18n.tr("Включено: $enabled/3"))
        if (expanded) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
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
        }
    }
        Panel(Modifier.padding(top = 12.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text(I18n.tr("Данные и резервные копии"), style = MaterialTheme.typography.titleMedium)
                FilledTonalButton(onOpenData, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Открыть управление данными")) }
            }
        }
}

@Composable
private fun ProtectionDisclosure(title: String, expanded: Boolean, onClick: () -> Unit, subtitle: String? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = VitrumVisualTokens.TOUCH_MIN.dp)
        .semantics { stateDescription = I18n.tr(if (expanded) "Развёрнуто" else "Свёрнуто") }
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(I18n.tr(title), style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(RayIcons.Chevron, null, Modifier.size(20.dp).rotate(if (expanded) 90f else 0f),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
