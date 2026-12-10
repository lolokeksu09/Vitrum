package app.rayclient

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp

@Composable
internal fun MainActivity.SettingsData() {
    val act = this
    BackupPanel()
    var wipe by remember { mutableStateOf(false) }
    GroupTitle("Сброс приложения")
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(RayIcons.Trash, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.error)
                Text(I18n.tr("Стереть все данные"), style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error)
            }
            Text(I18n.tr("Удаляет серверы, подписки, правила, историю, настройки и ключ шифрования."),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(I18n.tr("VPN отключится, приложение закроется. Отменить сброс нельзя."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            OutlinedButton({ wipe = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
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
