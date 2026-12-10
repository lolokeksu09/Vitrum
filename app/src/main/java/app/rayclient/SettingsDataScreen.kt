package app.rayclient

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun MainActivity.SettingsData() {
    val act = this
    BackupPanel()
    var wipe by remember { mutableStateOf(false) }
    Panel(Modifier.padding(top = 12.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(I18n.tr("Стереть все данные"), style = MaterialTheme.typography.titleMedium)
            Text(I18n.tr("Удаляет серверы, подписки, правила, историю, настройки и ключ шифрования. VPN отключится, приложение закроется и при следующем запуске будет как после установки. Отменить нельзя."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            OutlinedButton({ wipe = true }, modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text(I18n.tr("Стереть всё")) }
        }
    }
    if (wipe) RayConfirmDialog(
        title = I18n.tr("Стереть все данные?"),
        message = I18n.tr("Серверы, подписки, правила, история и настройки будут удалены без возможности восстановления. VPN отключится, приложение закроется."),
        confirmLabel = I18n.tr("Стереть"),
        destructive = true,
        onConfirm = { wipe = false; if (!DataWipe.run(act)) AppState.message = I18n.tr("Не удалось стереть данные") },
        onDismiss = { wipe = false }
    )
}
