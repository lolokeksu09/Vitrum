package app.rayclient

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
    Panel(Modifier.padding(top = 12.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(I18n.tr("Резервная копия"), style = MaterialTheme.typography.titleMedium)
            Text(I18n.tr("Серверы, подписки, правила и настройки в файле, зашифрованном вашим паролем. Пригодится при переустановке или смене телефона. Храните файл и пароль отдельно: в файле ключи ваших серверов. Не входят: история стабильности, журнал, базы."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            AdaptiveActionPair(
                first = { FilledTonalButton(model::beginExport, it.heightIn(min = 48.dp), enabled = ui.idle) {
                    Text(I18n.tr("Сохранить копию"))
                } },
                second = { FilledTonalButton({ chooseBackupImport() }, it.heightIn(min = 48.dp), enabled = ui.idle) {
                    Text(I18n.tr("Восстановить"))
                } }
            )
            if (ui.phase in setOf(BackupPhase.EXPORTING, BackupPhase.READING, BackupPhase.UNLOCKING, BackupPhase.RESTORING))
                CircularProgressIndicator(Modifier.padding(top = 12.dp))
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
