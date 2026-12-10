package app.rayclient

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.CircularProgressIndicator
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

/** Окно пароля: при сохранении пароль вводится дважды (опечатка сделала бы копию нечитаемой), при восстановлении один раз. */
@Composable
private fun PasswordDialog(title: String, hint: String, twice: Boolean, onOk: (String) -> Unit, onCancel: () -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    val short = a.length < Backup.MIN_PASSWORD
    val same = !twice || a == b
    val canContinue = a.isNotEmpty() && (!twice || (!short && same))
    RayDialogFrame(
        title = title,
        onDismiss = onCancel,
        content = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(I18n.tr(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    a, { a = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(I18n.tr("Пароль")) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = twice && a.isNotEmpty() && short,
                    supportingText = { if (twice) Text(I18n.tr("Не короче ${Backup.MIN_PASSWORD} символов.")) }
                )
                if (twice) OutlinedTextField(
                    b, { b = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(I18n.tr("Пароль ещё раз")) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = b.isNotEmpty() && !same
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onOk(a) },
                enabled = canContinue,
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text(I18n.tr("Дальше")) }
        },
        dismissButton = {
            TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(I18n.tr("Отмена"))
            }
        }
    )
}

/** System document picker and business state are owned by Activity and ViewModel respectively. */
@Composable
internal fun MainActivity.BackupPanel() {
    val model = backupViewModel
    val ui by model.state.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(false) }
    GroupTitle("Резервная копия")
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(RayIcons.Lock, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                Text(I18n.tr("Копия защищена паролем"), style = MaterialTheme.typography.titleMedium)
            }
            Text(I18n.tr("Сохраните данные для переустановки или смены телефона."),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            AdaptiveActionPair(
                first = { FilledTonalButton(model::beginExport, it.heightIn(min = 48.dp), enabled = ui.idle) {
                    Text(I18n.tr("Сохранить копию"))
                } },
                second = { FilledTonalButton({ chooseBackupImport() }, it.heightIn(min = 48.dp), enabled = ui.idle) {
                    Text(I18n.tr("Восстановить"))
                } }
            )
            Text(I18n.tr("Храните файл и пароль отдельно. Восстановление заменяет текущие данные."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val operation = when (ui.phase) {
                BackupPhase.EXPORTING -> "Сохранение копии…"
                BackupPhase.READING -> "Чтение копии…"
                BackupPhase.UNLOCKING -> "Расшифровка копии…"
                BackupPhase.RESTORING -> "Восстановление копии…"
                else -> null
            }
            if (operation != null) Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                Text(I18n.tr(operation), style = MaterialTheme.typography.bodyMedium)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth().heightIn(min = VitrumVisualTokens.TOUCH_MIN.dp)
            .semantics { stateDescription = I18n.tr(if (expanded) "Развёрнуто" else "Свёрнуто") }
            .clickable(role = Role.Button) { expanded = !expanded }
            .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(I18n.tr("Состав резервной копии"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Icon(RayIcons.Chevron, null, Modifier.size(20.dp).rotate(if (expanded) 90f else 0f),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (expanded) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(I18n.tr("Входит в копию"), style = MaterialTheme.typography.titleSmall)
            Text(I18n.tr("Серверы, подписки, правила и настройки."),
                style = MaterialTheme.typography.bodyMedium)
            Text(I18n.tr("Не входит в копию"), style = MaterialTheme.typography.titleSmall)
            Text(I18n.tr("История стабильности, журнал и базы."),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(I18n.tr("В файле хранятся ключи серверов. Без пароля копию открыть нельзя."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Dialogs live outside settings navigation so confirmation/restart cannot be lost by a tab change. */
@Composable
internal fun MainActivity.BackupDialogs() {
    val act = this
    val model = backupViewModel
    val ui by model.state.collectAsStateWithLifecycle()
    when (ui.phase) {
        BackupPhase.EXPORT_PASSWORD -> PasswordDialog("Пароль для копии",
            "Без этого пароля копию не открыть, восстановить его нельзя.", twice = true,
            onOk = { chooseBackupExport(it) }, onCancel = model::dismiss)
        BackupPhase.IMPORT_PASSWORD -> PasswordDialog("Пароль копии",
            "Введите пароль, которым копия была защищена.", twice = false,
            onCancel = model::dismiss, onOk = model::unlock)
        BackupPhase.CONFIRM_RESTORE -> RayConfirmDialog(
            title = "Заменить данные из копии?",
            message = "В копии серверов: ${ui.servers}, подписок: ${ui.subscriptions}. Текущие серверы, подписки, правила и настройки будут заменены. Восстанавливайте только копию, которую создали сами: чужой файл может подсунуть чужие серверы.",
            confirmLabel = "Заменить",
            destructive = true,
            onConfirm = model::confirmRestore,
            onDismiss = model::dismiss
        )
        BackupPhase.RESTART_REQUIRED -> RayDialogFrame(
            title = "Копия восстановлена",
            onDismiss = {},
            content = {
                Text(I18n.tr("Чтобы изменения вступили в силу, приложение нужно закрыть и открыть снова. VPN при этом отключится."))
            },
            confirmButton = {
                TextButton(
                    { act.finishAffinity(); android.os.Process.killProcess(android.os.Process.myPid()) },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text(I18n.tr("Закрыть приложение")) }
            }
        )
        else -> Unit
    }
}
