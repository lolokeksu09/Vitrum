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
import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

@Composable
internal fun MainActivity.SettingsAppearance() {
    val model = settingsViewModel
    val ui by model.state.collectAsStateWithLifecycle()
    GroupTitle("Тема")
    Panel {
        Column(Modifier.padding(VitrumVisualTokens.CONTENT_PADDING.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(I18n.tr("Предпросмотр темы"), style = MaterialTheme.typography.labelLarge)
            AppearancePalettePreview()
            Segmented(listOf(I18n.tr("Система"), I18n.tr("Тёмная"), I18n.tr("Светлая")), ui.theme) { model.setTheme(it) }
        }
    }
    GroupTitle("Язык")
    Panel {
        Column(Modifier.padding(VitrumVisualTokens.CONTENT_PADDING.dp)) {
            Segmented(listOf(I18n.tr("Авто"), I18n.tr("Русский"), "English"), listOf("auto", "ru", "en").indexOf(ui.lang).coerceAtLeast(0)) { model.setLang(listOf("auto", "ru", "en")[it]) }
        }
    }
    GroupTitle("Отклик", "Короткий отклик при нажатии на кнопки, вкладки и переключатели и при успешном подключении. Если выключить, приложение не вибрирует само (системные настройки телефона не меняются).")
    Panel {
        SwitchRow("Вибрация", "Отклик при нажатиях и подключении.", ui.haptics) { model.setHaptics(it) }
    }
    GroupTitle("Уведомления", "В уведомлении VPN каждую секунду обновляются скорости загрузки и отдачи. Уведомление обновляется чаще, расход заряда чуть выше.")
    Panel {
        SwitchRow("Показывать скорость в уведомлении", "Скорость обновляется каждую секунду; расход заряда чуть выше.", ui.notifSpeed) { model.setNotifSpeed(it) }
    }
}

@Composable
private fun AppearancePalettePreview() {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(VitrumVisualTokens.ACTION_RADIUS.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(scheme.background)
        .border(1.dp, scheme.outlineVariant, shape).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(scheme.secondaryContainer),
            contentAlignment = Alignment.Center) {
            Icon(RayIcons.Palette, null, Modifier.size(24.dp), tint = scheme.onSecondaryContainer)
        }
        Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(scheme.surfaceContainerLow)
            .padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.fillMaxWidth(0.7f).height(5.dp).background(scheme.onSurface, RoundedCornerShape(3.dp)))
            Box(Modifier.fillMaxWidth(0.45f).height(4.dp).background(scheme.onSurfaceVariant, RoundedCornerShape(2.dp)))
            Box(Modifier.fillMaxWidth(0.55f).height(9.dp).background(scheme.primary, RoundedCornerShape(5.dp)))
        }
    }
}
