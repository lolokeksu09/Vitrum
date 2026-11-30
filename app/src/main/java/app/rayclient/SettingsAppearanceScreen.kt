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
internal fun MainActivity.SettingsAppearance() {
    val act = this
    val model = settingsViewModel
    val ui by model.state.collectAsStateWithLifecycle()
        GroupTitle("Язык")
        Panel { Column(Modifier.padding(16.dp)) { Segmented(listOf(I18n.tr("Авто"), I18n.tr("Русский"), "English"), listOf("auto", "ru", "en").indexOf(ui.lang).coerceAtLeast(0)) { model.setLang(listOf("auto", "ru", "en")[it]) } } }
        GroupTitle("Оформление")
        Panel { Column(Modifier.padding(16.dp)) { Segmented(listOf(I18n.tr("Система"), I18n.tr("Тёмная"), I18n.tr("Светлая")), ui.theme) { model.setTheme(it) } } }
        GroupTitle("Отклик")
        Panel {
            SwitchRow("Вибрация", "Короткий отклик при нажатии на кнопки, вкладки и переключатели и при успешном подключении. Если выключить, приложение не вибрирует само (системные настройки телефона не меняются).", ui.haptics) { model.setHaptics(it) }
            Divider()
            SwitchRow("Показывать скорость в уведомлении", "В уведомлении VPN каждую секунду обновляются скорости загрузки и отдачи. Уведомление обновляется чаще, расход заряда чуть выше.", ui.notifSpeed) { model.setNotifSpeed(it) }
        }
}


@Composable
internal fun MainActivity.SettingsHelp() {
    Panel(Modifier.padding(top = 8.dp)) {
        GLOSSARY.forEachIndexed { i, (term, text) ->
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(I18n.tr(term), style = MaterialTheme.typography.titleSmall)
                Text(I18n.tr(text), Modifier.padding(top = 3.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (i < GLOSSARY.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        }
    }
}
