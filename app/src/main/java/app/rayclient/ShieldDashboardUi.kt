package app.rayclient

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
private fun dashboardColor(state: St): Color = when (state) {
    St.BAD -> MaterialTheme.colorScheme.error
    St.WARN -> Pal.Amber
    St.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    St.OK -> Pal.Green
    St.INFO -> MaterialTheme.colorScheme.outlineVariant
}

/** Compact counts of observations, not a probability of safety. All statuses retain text labels. */
@Composable
internal fun ShieldDistributionPanel(distribution: ShieldDistribution, selected: St?,
    onSelect: (St?) -> Unit, modifier: Modifier = Modifier) {
    val colors = ShieldDashboardPolicy.order.associateWith { dashboardColor(it) }
    val scheme = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AdaptiveLabelValue(
            label = { Text(I18n.tr("Всего пунктов"), it, style = MaterialTheme.typography.titleMedium) },
            value = { Text(distribution.total.toString(), style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold) })
        Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp))
            .background(scheme.surfaceContainerHighest)) {
            ShieldDashboardPolicy.order.forEach { state ->
                val count = distribution.count(state)
                if (count > 0) Box(Modifier.weight(count.toFloat()).fillMaxHeight()
                    .background(colors.getValue(state).copy(alpha = if (selected == null || selected == state) 1f else 0.35f)))
            }
        }
        Text(I18n.tr("Распределение результатов, не уровень защиты."),
            style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        ShieldDashboardPolicy.order.forEach { state ->
            val count = distribution.count(state)
            FilterChip(selected = selected == state, onClick = { onSelect(if (selected == state) null else state) },
                enabled = count > 0, modifier = Modifier.fillMaxWidth().heightIn(min = VitrumVisualTokens.TOUCH_MIN.dp),
                label = {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(colors.getValue(state)))
                        Spacer(Modifier.width(8.dp))
                        Text(I18n.tr(ShieldPresentation.statusLabel(state)), Modifier.weight(1f))
                        Text(count.toString(), fontWeight = FontWeight.SemiBold)
                    }
                })
        }
    }
}

@Composable
internal fun ShieldCategoryTiles(categories: List<ShieldCategorySummary>, onOpen: (ShieldCategory) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        categories.forEach { item ->
            val tint = dashboardColor(item.state)
            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .clickable(role = Role.Button) { onOpen(item.category) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(tint))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(I18n.tr(item.category.title), style = MaterialTheme.typography.titleSmall)
                        Text(I18n.tr(ShieldPresentation.statusLabel(item.state)),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Text(item.distribution.total.toString(), style = MaterialTheme.typography.labelLarge)
                    Icon(RayIcons.Chevron, null, Modifier.padding(start = 8.dp).size(18.dp))
                }
            }
        }
    }
}
