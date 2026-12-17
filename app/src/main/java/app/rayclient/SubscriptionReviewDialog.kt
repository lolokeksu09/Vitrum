package app.rayclient

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun SubscriptionReviewDialog(value: SubscriptionReviewUi, routeProtected: Boolean, onApply: () -> Unit, onDismiss: () -> Unit) {
    val diff = value.diff
    RayDialogFrame(
        title = I18n.tr("Изменения подписки"),
        onDismiss = onDismiss,
        content = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(value.title, style = MaterialTheme.typography.titleSmall)
                if (diff == null) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Text(I18n.tr("Обновление подписок…"))
                } else {
                    Text(I18n.tr("Список не изменится до подтверждения."))
                    if (value.json) Text(I18n.tr("Только обычные серверы и метаданные. Авто-серверы JSON не изменятся."),
                        style = MaterialTheme.typography.bodySmall)
                    ReviewNames("Будет добавлено", diff.added, diff.addedNames)
                    ReviewNames("Будет удалено", diff.removed, diff.removedNames)
                    Text(I18n.tr("Останется") + ": " + diff.retained)
                    Text(I18n.tr("Изменены названия") + ": " + diff.renamed)
                    Text(I18n.tr(if (diff.metadataChanged) "Метаданные изменятся" else "Метаданные без изменений"))
                    if (diff.selectedRemoved) Text(I18n.tr("Выбранный сервер исчезнет. При активном VPN обновление запрещено."),
                        color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onApply, enabled = value.canApply(routeProtected), modifier = Modifier.heightIn(min = 48.dp)) {
                Text(I18n.tr("Применить"))
            }
        },
        dismissButton = {
            TextButton(onDismiss, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Отмена")) }
        }
    )
}

@Composable
private fun ReviewNames(label: String, count: Int, names: List<String>) {
    Text(I18n.tr(label) + ": " + count, style = MaterialTheme.typography.titleSmall)
    names.forEach { Text(it.ifBlank { I18n.tr("Сервер") }, style = MaterialTheme.typography.bodySmall) }
    if (count > names.size) Text(I18n.tr("Ещё") + ": " + (count - names.size), style = MaterialTheme.typography.bodySmall)
}
