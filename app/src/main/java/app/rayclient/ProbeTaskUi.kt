package app.rayclient

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun ProbeTaskNotice(state: ProbeTaskState, kinds: Set<ProbeKind>, cancel: (Long) -> Unit) {
    val p = state.active?.takeIf { it.kind in kinds } ?: state.recent.firstOrNull { it.kind in kinds } ?: return
    val method = when (p.kind) {
        ProbeKind.TCP -> "TCP"
        ProbeKind.ICMP -> "ICMP"
        ProbeKind.HEAD, ProbeKind.QUICK, ProbeKind.MONITOR -> "HEAD"
        ProbeKind.VPN -> "HEAD VPN"
        ProbeKind.GAME -> I18n.tr("Игровой режим")
        ProbeKind.SPEED -> I18n.tr("Тест скорости")
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(method + " · " + I18n.tr("Проверено {0} из {1} пунктов").replace("{0}", p.completed.toString()).replace("{1}", p.total.toString()),
                    style = MaterialTheme.typography.bodyMedium)
                val status = when {
                    p.running && p.cancelling -> I18n.tr("Останавливаю замер…")
                    p.running -> I18n.tr("Замеряю…")
                    p.cancelling -> I18n.tr("Замер отменён")
                    else -> I18n.tr("Замер завершён")
                }
                Text(status + " · " + p.success + " ✓ / " + p.failed + " ×",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                p.finishedAt?.let {
                    Text(java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(it)),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (p.running) TextButton({ cancel(p.id) }, enabled = !p.cancelling, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(I18n.tr("Отмена"))
            }
        }
        if (p.running) LinearProgressIndicator(progress = { p.completed.toFloat() / p.total.coerceAtLeast(1) }, modifier = Modifier.fillMaxWidth())
    }
}
