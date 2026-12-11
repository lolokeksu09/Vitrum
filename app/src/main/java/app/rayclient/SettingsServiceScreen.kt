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
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

@Composable
internal fun MainActivity.SettingsService(section: Int = 0) {
    when (section) {
        0 -> SettingsMaintenance()
        1 -> SettingsTraffic()
        else -> SettingsDiagnostics()
    }
}

@Composable
private fun MainActivity.SettingsMaintenance() {
    val model = settingsViewModel
    val ui by model.state.collectAsStateWithLifecycle()
    var customExpanded by rememberSaveable { mutableStateOf(ui.updateUrl.isNotBlank()) }
    var formatExpanded by rememberSaveable { mutableStateOf(false) }
    var memoryExpanded by rememberSaveable { mutableStateOf(false) }
    GroupTitle("Обновления", "Оставьте пустым: проверка идёт по релизам проекта на GitHub (lolokeksu09/Vitrum), берётся файл под подпись вашей сборки. Запрос уходит на api.github.com и показывает GitHub ваш IP и версию приложения; больше ничего не отправляется. Автоматически не проверяется, пока вы не включите это ниже.")
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(I18n.tr(if (ui.updateUrl.isBlank()) "Источник: GitHub" else "Источник: пользовательский сервер"),
                style = MaterialTheme.typography.titleSmall)
            if (ui.updateUrl.isBlank()) SwitchRow("Проверять раз в сутки (GitHub)", "При открытии приложения, не чаще раза в сутки. По умолчанию выключено.", ui.updAutoDefault) { model.setUpdAutoDefault(it) }
            if (ui.updateUrl.isBlank()) Text(I18n.tr("При проверке GitHub получает ваш IP и версию приложения."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Text(I18n.tr("Проверка отправит запрос на указанный сервер."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FilledTonalButton({ model.checkUpdate() }, enabled = !ui.updateChecking,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(I18n.tr(if (ui.updateChecking) "Проверка…" else "Проверить сейчас"))
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        ServiceDisclosure("Свой источник обновлений", customExpanded, { customExpanded = !customExpanded },
            subtitle = I18n.tr(if (ui.updateUrl.isBlank()) "Не задан" else "Настроен"))
        if (customExpanded) Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(ui.updateUrl, { model.setUpdateUrl(it.trim()) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(I18n.tr("Адрес файла update.json (необязательно)")) })
            ServiceDisclosure("Формат файла обновлений", formatExpanded, { formatExpanded = !formatExpanded })
            if (formatExpanded) {
                Text(I18n.tr("Файл на вашем сервере:") + " " + """{"version":"0.9.0","code":14,"url":"https://…/${BRAND}.apk","sha256":"…","notes":"…"}. """ + I18n.tr("Проверка раз в сутки при открытии."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    GroupTitle("Память Xray", "Мягкий предел памяти для ядра (переменная Go GOMEMLIMIT). Если приложение закрывает система из-за нехватки памяти, попробуйте 256 МиБ, затем 128 МиБ. Чем меньше предел, тем чаще ядро чистит память и тем больше расходует процессор. Применяется при следующем подключении. Эффект на телефоне не проверялся.")
    Panel {
        val memoryLabels = listOf("Выкл", "128 МиБ", "256 МиБ")
        ServiceDisclosure("Ограничение памяти", memoryExpanded, { memoryExpanded = !memoryExpanded },
            subtitle = I18n.tr(memoryLabels.getOrElse(ui.memLimit) { "—" }))
        if (memoryExpanded) Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Segmented(listOf(I18n.tr("Выкл"), I18n.tr("128 МиБ"), I18n.tr("256 МиБ")), ui.memLimit) { model.setMemLimit(it) }
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            Text(I18n.tr("Если VPN включён, переподключитесь, чтобы изменение вступило в силу."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ServiceDisclosure(title: String, expanded: Boolean, onClick: () -> Unit, subtitle: String? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = VitrumVisualTokens.TOUCH_MIN.dp)
        .semantics { stateDescription = I18n.tr(if (expanded) "Развёрнуто" else "Свёрнуто") }
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(I18n.tr(title), style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(RayIcons.Chevron, null, Modifier.size(20.dp).rotate(if (expanded) 90f else 0f),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
