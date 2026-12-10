package app.rayclient

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
private fun routeTint(verdict: RouteVerdict?): Color = when (verdict) {
    RouteVerdict.VPN -> MaterialTheme.colorScheme.primary
    RouteVerdict.DIRECT, RouteVerdict.EXCLUDED -> Pal.Amber
    RouteVerdict.BLOCK -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun FlowConnector(modifier: Modifier = Modifier) {
    val tint = MaterialTheme.colorScheme.outline
    Canvas(modifier.width(18.dp).height(18.dp)) {
        drawLine(tint, Offset(center.x, 0f), Offset(center.x, size.height), strokeWidth = 1.5.dp.toPx())
    }
}

@Composable
private fun FlowNode(title: String, detail: String? = null,
                     tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
                     modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().then(if (onClick != null)
            Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick)
            else Modifier).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(tint, CircleShape))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(I18n.tr(title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                detail?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            if (onClick != null) Icon(RayIcons.Chevron, null, Modifier.size(18.dp), tint = tint)
        }
    }
}

@Composable
internal fun RoutingFlowPanel(summary: RoutingFlowSummary, onApps: () -> Unit,
    onRules: () -> Unit, onExtras: () -> Unit, onPreview: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Panel(Modifier.padding(top = 12.dp)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = VitrumVisualTokens.TOUCH_MIN.dp)
                .semantics { stateDescription = I18n.tr(if (expanded) "Развёрнуто" else "Свёрнуто") }
                .clickable(role = Role.Button) { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(I18n.tr("Схема маршрутизации"), style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f))
                Icon(RayIcons.Chevron, null, Modifier.size(20.dp).rotate(if (expanded) 90f else 0f),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(I18n.tr("Сохранённые настройки, не измерение трафика."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp))
            val appLabel = when (summary.appMode) {
                1 -> "Только выбранные"
                2 -> "Кроме выбранных"
                0 -> "Все"
                else -> "Нет данных"
            }
            val appSummary = I18n.tr(appLabel) + if (summary.appMode == 1 || summary.appMode == 2)
                " · " + summary.apps else ""
            if (!expanded) {
                Text(I18n.tr("Программы") + ": " + appSummary,
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth())
                Text(I18n.tr("Включённые правила") + ": " + (summary.vpn + summary.direct + summary.blocked) +
                    " · " + I18n.tr("Выключенные правила") + ": " + summary.disabled,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth())
                Text(I18n.tr("Прочий трафик") + ": " + I18n.tr(summary.fallback?.let(RoutingFlowPolicy::label) ?: "Нет данных"),
                    style = MaterialTheme.typography.bodyMedium, color = routeTint(summary.fallback),
                    modifier = Modifier.fillMaxWidth())
                Text(I18n.tr("Группы дополнительных исключений") + ": " + summary.otherDirect,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp))
            }
            if (expanded) {
            FlowNode("Программы", appSummary, onClick = onApps)
            FlowConnector()
            FlowNode("Android TUN", I18n.tr(when (summary.appMode) {
                1 -> "В VPN попадают только выбранные приложения, остальные идут мимо него."
                2 -> "Выбранные приложения идут напрямую; остальные подчиняются правилам и настройке прочего трафика."
                0 -> "Приложения не исключаются из Android VPN. Маршрут определяется правилами."
                else -> "Нет данных"
            }))
            FlowConnector()
            FlowNode("Правила Xray", I18n.tr("Включённые правила") + ": " +
                (summary.vpn + summary.direct + summary.blocked) + " · " + I18n.tr("Выключенные правила") + ": " +
                summary.disabled, onClick = onRules)
            FlowConnector()
            val counts = listOf(RouteVerdict.VPN to summary.vpn, RouteVerdict.DIRECT to summary.direct,
                RouteVerdict.BLOCK to summary.blocked)
            // Counts do not imply that these routes are active or reachable.
            counts.forEach { (verdict, count) ->
                FlowNode(RoutingFlowPolicy.label(verdict), I18n.tr("Включённые правила") + ": " + count,
                    routeTint(verdict))
            }
            FlowNode("Прочий трафик", I18n.tr(summary.fallback?.let(RoutingFlowPolicy::label) ?: "Нет данных"),
                routeTint(summary.fallback), onClick = onRules)
            FlowNode("Дополнительно", I18n.tr("Группы дополнительных исключений") + ": " + summary.otherDirect,
                Pal.Amber, onClick = onExtras)
            Text(I18n.tr("Порядок правил и исключения влияют на результат. Числа показывают настройки, не доли трафика."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
            }
            Button(onPreview, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp)) {
                Text(I18n.tr("Проверить маршрут приложения"), textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
internal fun RouteExplanationFlow(result: RouteExplanation) {
    Panel {
        Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(I18n.tr("Предполагаемый маршрут"), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth())
            val stages = RoutingFlowPolicy.stages(result.verdict)
            stages.forEachIndexed { index, stage ->
                if (index > 0) FlowConnector()
                FlowNode(stage.title, tint = if (index == stages.lastIndex) routeTint(result.verdict)
                    else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(I18n.tr(result.reason), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        }
    }
}
