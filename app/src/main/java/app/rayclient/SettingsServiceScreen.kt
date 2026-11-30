@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package app.rayclient

import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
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
    GroupTitle("Root", "Необязательные функции, которым нужен root-доступ. Они помечены словом root. Пока переключатель выключен, приложение вообще не обращается к su. Сам переключатель root не запрашивает: запрос покажет менеджер root при первом нажатии на кнопку такой функции или на «Проверить root». Сейчас такая функция одна: «Щит → Чьи это порты». Переключатель не переносится через резервную копию: после восстановления он выключен.")
    Panel {
        SwitchRow("Root-функции", "Показывать и разрешать функции, которым нужен root.", ui.rootOn) { model.setRootOn(it) }
        if (ui.rootOn) {
            Divider()
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(when (ui.rootInfo) { true -> I18n.tr("Root доступен."); false -> I18n.tr("Root не выдан или su не найден. Выдайте доступ приложению в менеджере root."); null -> I18n.tr("Root не проверялся.") },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FilledTonalButton({ model.checkRoot() }, enabled = !ui.rootChecking, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (ui.rootChecking) I18n.tr("Проверяю…") else I18n.tr("Проверить root")) }
            }
        }
    }
    GroupTitle("Обновления")
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(ui.updateUrl, { model.setUpdateUrl(it.trim()) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(I18n.tr("Адрес файла update.json (необязательно)")) })
            Text(I18n.tr("Оставьте пустым: проверка идёт по релизам проекта на GitHub (lolokeksu09/Vitrum), берётся файл под подпись вашей сборки. Запрос уходит на api.github.com и показывает GitHub ваш IP и версию приложения; больше ничего не отправляется. Автоматически не проверяется, пока вы не включите это ниже."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (ui.updateUrl.isBlank()) SwitchRow("Проверять раз в сутки (GitHub)", "При открытии приложения, не чаще раза в сутки. По умолчанию выключено.", ui.updAutoDefault) { model.setUpdAutoDefault(it) }
            Text(I18n.tr("Файл на вашем сервере:") + " " + """{"version":"0.9.0","code":14,"url":"https://…/${BRAND}.apk","sha256":"…","notes":"…"}. """ + I18n.tr("Проверка раз в сутки при открытии."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FilledTonalButton({ model.checkUpdate() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Проверить сейчас")) }
        }
    }
    GroupTitle("Память Xray", "Мягкий предел памяти для ядра (переменная Go GOMEMLIMIT). Если приложение закрывает система из-за нехватки памяти, попробуйте 256 МиБ, затем 128 МиБ. Чем меньше предел, тем чаще ядро чистит память и тем больше расходует процессор. Применяется при следующем подключении. Эффект на телефоне не проверялся.")
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Segmented(listOf(I18n.tr("Выкл"), I18n.tr("128 МиБ"), I18n.tr("256 МиБ")), ui.memLimit) { model.setMemLimit(it) }
            Text(I18n.tr("Если VPN включён, переподключитесь, чтобы изменение вступило в силу."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
