package app.rayclient

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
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

/** The ring represents counts of observations, not a probability of safety. */
@Composable
internal fun ShieldDistributionPanel(distribution: ShieldDistribution, selected: St?,
    onSelect: (St?) -> Unit, modifier: Modifier = Modifier) {
    val colors = ShieldDashboardPolicy.order.associateWith { dashboardColor(it) }
    val emptyColor = MaterialTheme.colorScheme.outlineVariant
    val largeText = LocalDensity.current.fontScale >= 1.3f
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(176.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize().padding(10.dp)) {
                val stroke = Stroke(width = 13.dp.toPx())
                drawCircle(emptyColor, radius = (size.minDimension - stroke.width) / 2f, style = stroke)
                val total = distribution.total
                if (total > 0) {
                    var start = -90f
                    val inset = stroke.width / 2f
                    ShieldDashboardPolicy.order.forEach { state ->
                        val sweep = 360f * distribution.count(state) / total
                        if (sweep > 0f) {
                            drawArc(colors.getValue(state).copy(alpha = if (selected == null || selected == state) 1f else 0.28f),
                                startAngle = start, sweepAngle = sweep, useCenter = false,
                                topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                                size = androidx.compose.ui.geometry.Size(size.width - 2 * inset, size.height - 2 * inset),
                                style = stroke)
                        }
                        start += sweep
                    }
                }
            }
            if (!largeText) Column(horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.widthIn(max = 112.dp)) {
                Text(distribution.total.toString(), style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(I18n.tr("Всего пунктов"), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        if (largeText) {
            Text(distribution.total.toString(), style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(I18n.tr("Всего пунктов"), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        Text(I18n.tr("Распределение результатов, не уровень защиты."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ShieldDashboardPolicy.order.forEach { state ->
            FilterChip(selected = selected == state, onClick = { onSelect(if (selected == state) null else state) },
                enabled = distribution.count(state) > 0 || selected == state,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                label = {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(colors.getValue(state)))
                        Spacer(Modifier.width(10.dp))
                        Text(I18n.tr(ShieldPresentation.statusLabel(state)), Modifier.weight(1f))
                        Text(distribution.count(state).toString(), fontWeight = FontWeight.SemiBold)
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
