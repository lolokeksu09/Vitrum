package app.rayclient

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

/** Stateless presentation of a bounded, privacy-safe observation interval. */
@Composable
internal fun VpnRecoveryCard(interval: VpnRecoveryInterval, showDate: Boolean = false) {
    Panel(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(I18n.tr(interval.reason.title), style = MaterialTheme.typography.titleSmall)
            Text(I18n.tr(interval.outcome.title), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface)
            val duration = interval.durationMs?.let { I18n.tr("${it} мс") }
                ?: I18n.tr("Длительность неизвестна")
            val format = if (showDate) DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM, I18n.locale)
                else DateFormat.getTimeInstance(DateFormat.MEDIUM, I18n.locale)
            Text(format.format(Date(interval.startedAtMs)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(duration, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(I18n.tr(interval.guidance), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
