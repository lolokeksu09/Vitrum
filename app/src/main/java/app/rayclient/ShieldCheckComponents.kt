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

/** Строка результата проверки: значок и цвет по состоянию, справа короткая пометка. */
@Composable
internal fun ShieldTraceRow(title: String, detail: String, state: TraceState, word: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.Top) {
        val (sym, c) = when (state) { TraceState.SEEN -> RayIcons.Alert to Pal.Amber; TraceState.CLEAN -> RayIcons.Check to Pal.Green; TraceState.UNKNOWN -> RayIcons.Help to Pal.Gray }
        Icon(sym, null, Modifier.size(20.dp), tint = c)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            AdaptiveLabelValue(
                label = { Text(I18n.tr(title), style = MaterialTheme.typography.titleSmall, modifier = it) },
                value = { Text(I18n.tr(word), style = MaterialTheme.typography.labelMedium, color = c) }
            )
            Text(I18n.tr(detail), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Плашка с предупреждением в окне щита: значок и текст слева, мягкая заливка цвета предупреждения. */
@Composable
internal fun ShieldNotice(text: String, color: Color) = Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = 0.12f)).padding(12.dp),
    verticalAlignment = Alignment.Top) {
    Icon(RayIcons.Alert, null, Modifier.size(18.dp), tint = color); Spacer(Modifier.width(10.dp))
    Text(I18n.tr(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
internal fun ShieldHint(value: String) {
    Text(I18n.tr(value), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

internal fun shieldScreenColor(state: St): Color = when (state) {
    St.OK -> Pal.Green
    St.BAD -> Pal.Red
    St.WARN -> Pal.Amber
    St.UNKNOWN, St.INFO -> Pal.Gray
}

@Composable
internal fun ShieldMark(state: St, modifier: Modifier = Modifier) {
    Icon(when (state) {
        St.OK -> RayIcons.Check
        St.BAD -> RayIcons.Close
        St.WARN -> RayIcons.Alert
        St.UNKNOWN -> RayIcons.Help
        St.INFO -> RayIcons.Info
    }, null, modifier.size(20.dp), tint = shieldScreenColor(state))
}

@Composable
internal fun ShieldDetails(title: String = "Технические детали", content: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    TextButton({ expanded = !expanded }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(I18n.tr(if (expanded) "Скрыть подробности" else title))
    }
    if (expanded) Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
internal fun ShieldRunButton(ui: ShieldUiState, run: () -> Unit) {
    val busy = ui.busy || ui.family?.running == true
    Button(run, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !busy, shape = RoundedCornerShape(16.dp)) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(I18n.tr(if (busy) "Проверяю…" else "Проверить подключение и порты"))
    }
}

@Composable
internal fun ShieldCategoryCard(title: String, status: String, state: St, expanded: Boolean, toggle: () -> Unit,
                               content: @Composable ColumnScope.() -> Unit) {
    Panel {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .semantics { stateDescription = I18n.tr(if (expanded) "Развёрнуто" else "Свёрнуто") }
                .clickable(role = Role.Button, onClick = toggle),
                verticalAlignment = Alignment.CenterVertically) {
                ShieldMark(state)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(I18n.tr(title), style = MaterialTheme.typography.titleMedium)
                    Text(I18n.tr(status), style = MaterialTheme.typography.bodySmall, color = shieldScreenColor(state))
                }
                Text(if (expanded) "−" else "+", style = MaterialTheme.typography.titleLarge)
            }
            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                content()
            }
        }
    }
}

@Composable
internal fun ShieldCheckRow(ch: Check, apply: (Act) -> Unit, battery: () -> Unit) {
    key(ch.key) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            ShieldMark(ch.st, Modifier.padding(top = 2.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(I18n.tr(ch.title), style = MaterialTheme.typography.titleSmall)
                Text(I18n.tr(ShieldPresentation.statusLabel(ch.st)), style = MaterialTheme.typography.labelMedium,
                    color = shieldScreenColor(ch.st))
                ShieldHint(ShieldPresentation.evidenceLabel(ch))
                if (ch.st == St.BAD || ch.st == St.WARN || ch.st == St.UNKNOWN) ShieldHint(ShieldPresentation.advice(ch))
                if (ch.act != Act.NONE) TextButton({ apply(ch.act) }, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr(ch.actLabel)) }
                if (ch.key == "battery" && ch.st == St.WARN) TextButton(battery, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Настройки батареи")) }
                ShieldDetails { ShieldHint(ch.detail) }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
internal fun ShieldFamilyStatus(label: String, result: FamilyHttpResult?, running: Boolean) {
    val state = if (!running && result?.status == FamilyHttpStatus.REACHABLE) St.OK else St.UNKNOWN
    val description = when {
        running -> "проверяется"
        state == St.OK -> "получен ответ"
        else -> "не подтверждено"
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ShieldMark(state)
        Spacer(Modifier.width(8.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(I18n.tr(description), style = MaterialTheme.typography.bodySmall, color = shieldScreenColor(state))
    }
}
