@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package app.rayclient

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
internal fun ShieldHistory(history: List<ShieldAuditEntry>, onRun: () -> Unit, onCopy: () -> Unit, onClear: () -> Unit) {
    ShieldHint("Последние 12 результатов за текущий запуск приложения. Без IP и ссылок серверов.")
    if (history.isEmpty()) {
        RayEmptyState("История диагностик", "Запустите проверку, чтобы увидеть первый результат.", Modifier,
            actionLabel = "Проверки", onAction = onRun)
        return
    }
    var kind by rememberSaveable { mutableStateOf<ShieldAuditKind?>(null) }
    var menu by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ menu = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(I18n.tr(kind?.label ?: "Все результаты"))
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text(I18n.tr("Все результаты")) }, onClick = { kind = null; menu = false })
            ShieldAuditKind.entries.forEach { value ->
                DropdownMenuItem(text = { Text(I18n.tr(value.label)) }, onClick = { kind = value; menu = false })
            }
        }
    }
    val fmt = remember { java.text.SimpleDateFormat("dd.MM HH:mm:ss", java.util.Locale.getDefault()) }
    val rows = ShieldDashboardPolicy.history(history, kind)
    if (rows.isEmpty()) ShieldHint("Нет результатов")
    rows.forEach { row ->
        val entry = row.entry
        key(entry.atMs, entry.kind, row.index) {
            val previous = row.previous
            Panel {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(I18n.tr(entry.kind.label), style = MaterialTheme.typography.titleMedium)
                    Text(fmt.format(java.util.Date(entry.atMs)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ShieldHint(ShieldAuditPolicy.summary(entry))
                    previous?.let { old ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(I18n.tr("Предыдущий результат") + " · " + fmt.format(java.util.Date(old.atMs)),
                            style = MaterialTheme.typography.labelMedium)
                        ShieldHint(ShieldAuditPolicy.summary(old))
                        Text(I18n.tr("Текущий результат"), style = MaterialTheme.typography.labelMedium)
                        ShieldHint(ShieldAuditPolicy.summary(entry))
                        val changes = ShieldAuditPolicy.diff(old, entry)
                        ShieldHint(if (changes.isEmpty()) "С прошлой проверки категории результатов не изменились."
                            else I18n.tr("Изменения с прошлой проверки: {0}").replace("{0}", changes.joinToString("; ") { I18n.tr(it) }))
                    }
                    ShieldDetails { ShieldHint(ShieldAuditPolicy.report(listOf(entry))) }
                }
            }
        }
    }
    if (kind != null) ShieldHint("Копирование и очистка относятся ко всей истории.")
    AdaptiveActionPair(
        first = { FilledTonalButton(onCopy, it.heightIn(min = 48.dp)) { Text(I18n.tr("Скопировать отчёт")) } },
        second = { TextButton(onClear, it.heightIn(min = 48.dp)) { Text(I18n.tr("Очистить"), color = MaterialTheme.colorScheme.error) } }
    )
}

