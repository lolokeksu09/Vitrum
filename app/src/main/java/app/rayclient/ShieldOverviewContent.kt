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
internal fun ShieldOverview(ui: ShieldUiState, dns: DnsInspection?, onRun: () -> Unit, onOpen: (ShieldCategory) -> Unit,
                           onChecks: () -> Unit, onApply: (Act) -> Unit, onBattery: () -> Unit,
                           onStrengthen: (List<Act>) -> Unit) {
    val checks = ShieldPresentation.overviewChecks(ui.checks, dns)
    val warnings = ShieldPresentation.attention(checks)
    val unverified = ShieldPresentation.unverified(checks)
    var showAllWarnings by rememberSaveable { mutableStateOf(false) }
    val state = ShieldPresentation.status(checks)
    var resultFilter by rememberSaveable { mutableStateOf<St?>(null) }
    val distribution = ShieldDashboardPolicy.distribution(checks)
    val effectiveFilter = ShieldDashboardPolicy.availableFilter(distribution, resultFilter)
    LaunchedEffect(resultFilter, effectiveFilter) { if (resultFilter != effectiveFilter) resultFilter = effectiveFilter }
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShieldMark(state, Modifier.padding(end = 4.dp))
                Spacer(Modifier.width(8.dp))
                Text(I18n.tr(if (state == St.OK) "Проверенные пункты в порядке" else ShieldPresentation.statusLabel(state)), style = MaterialTheme.typography.headlineSmall, color = shieldScreenColor(state))
            }
            ShieldHint("Состояние настроек и локальных проверок. Отсутствие утечек не подтверждено.")
            ShieldRunButton(ui, onRun)
            ShieldHint("Прямой IP без отдельного согласия не запрашивается.")
            ShieldDistributionPanel(distribution, effectiveFilter, { resultFilter = it })
            effectiveFilter?.let { filter ->
                Text(I18n.tr(ShieldPresentation.statusLabel(filter)), style = MaterialTheme.typography.titleSmall)
                val filtered = ShieldDashboardPolicy.filtered(checks, filter)
                if (filtered.isEmpty()) ShieldHint("Нет результатов")
                filtered.forEach { check ->
                    TextButton({ onOpen(ShieldPresentation.category(check.key)) },
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(I18n.tr(check.title))
                    }
                }
            }
            ShieldDetails {
                Text(I18n.tr("Оценка настроек и проверок"), style = MaterialTheme.typography.titleSmall)
                Text(I18n.tr("{0} / 10".replace("{0}", ui.score.value.toString())), style = MaterialTheme.typography.titleLarge)
                ShieldHint("{0} из {1} учтено".replace("{0}", ui.score.verified.toString()).replace("{1}", ui.score.scored.toString()))
                if (ui.score.preliminary) ShieldHint("Оценка предварительная: часть пунктов не проверена или устарела.")
                ui.score.capReason?.let { ShieldHint(it) }
                ShieldHint("Оценка настроек и ограниченных локальных проверок. Она не подтверждает безопасность DNS, IPv4/IPv6 других приложений или отсутствие утечек.")
            }
        }
    }
    if (warnings.isNotEmpty()) {
        GroupTitle("Рекомендации")
        (if (showAllWarnings) warnings else warnings.take(3)).forEach { ch ->
            Panel {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ShieldMark(ch.st)
                        Spacer(Modifier.width(8.dp))
                        Text(I18n.tr(ch.title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    }
                    ShieldHint(ShieldPresentation.statusLabel(ch.st))
                    ShieldHint(ShieldPresentation.evidenceLabel(ch))
                    ShieldHint(ShieldPresentation.advice(ch))
                    if (ch.act != Act.NONE) TextButton({ onApply(ch.act) }, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr(ch.actLabel)) }
                    else if (ch.key == "battery") TextButton(onBattery, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Настройки батареи")) }
                    else TextButton({ onOpen(ShieldPresentation.category(ch.key)) }, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Подробнее")) }
                }
            }
        }
    }
    if (warnings.size > 3) TextButton({ showAllWarnings = !showAllWarnings },
        Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(I18n.tr(if (showAllWarnings) "Свернуть рекомендации" else "Показать все рекомендации"))
    }
    val fixes = Shield.fixable(checks)
    if (fixes.isNotEmpty()) FilledTonalButton({ onStrengthen(fixes) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(I18n.tr("Усилить защиту")) }
    GroupTitle("Категории проверок")
    ShieldCategoryTiles(ShieldDashboardPolicy.categories(checks), onOpen)
    if (unverified.isNotEmpty()) {
        GroupTitle("Не проверено")
        Panel {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ShieldHint("Эти пункты не подтверждают ни наличие, ни отсутствие утечки.")
                ShieldDetails(title = "Показать непроверенные пункты") {
                    unverified.forEach { ch ->
                        Text(I18n.tr(ch.title), style = MaterialTheme.typography.titleSmall)
                        ShieldHint(ShieldPresentation.advice(ch))
                        TextButton({ onOpen(ShieldPresentation.category(ch.key)) }, Modifier.heightIn(min = 48.dp)) {
                            Text(I18n.tr("Подробнее"))
                        }
                    }
                }
            }
        }
    }
    FilledTonalButton(onChecks, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(I18n.tr("Все проверки")) }
}

