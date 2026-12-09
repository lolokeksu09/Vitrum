@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package app.rayclient

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
private fun GameMetric(modifier: Modifier, label: String, value: String, valueColor: Color) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(13.dp)
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Text(I18n.tr(label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                overflow = TextOverflow.Ellipsis)
            Text(I18n.tr(value), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold, color = valueColor)
        }
    }
}

@Composable
internal fun MainActivity.GameDialog() {
    if (!AppState.showGame) return
    val routing = routingViewModel
    val appsEditing by routing.appsEditing.collectAsStateWithLifecycle()
    var selectionBlocked by remember { mutableStateOf(false) }
    fun choose(result: GameRow) {
        when (chooseServerFromUi(result.id)) {
            ServerChoiceDecision.REQUIRE_DISCONNECT -> selectionBlocked = true
            ServerChoiceDecision.SELECT -> AppState.message = I18n.tr("Выбран: ${result.name}")
            else -> Unit
        }
    }
    val model = gameViewModel
    val ui by model.state.collectAsStateWithLifecycle()
    val probeTasks by model.probeTasks.collectAsStateWithLifecycle()
    val live = ui.live
    val res = ui.results
    var comparedIds by remember(ui.target, ui.busy) { mutableStateOf(emptyList<String>()) }
    val compared = remember(comparedIds, res) { GameAnalysisPolicy.comparison(comparedIds, res) }
    var targetDraft by remember(ui.target) { mutableStateOf(ui.target) }
    val targetValid = DiagnosticPresentation.validGameTarget(targetDraft)
    val targetChanged = targetDraft.trim() != ui.target
    fun col(ms: Int) = if (ms < 0) Pal.Red else if (ms < 80) Pal.Green else if (ms < 160) Pal.Amber else Pal.Red
    Dialog({ AppState.showGame = false }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            EdgeToEdgeDialog()
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                PageHeader(I18n.tr("Игровой режим"), { AppState.showGame = false })
                Text("Smart Gaming 2.0", Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Panel(Modifier.padding(top = 4.dp)) {
                    SwitchRow(I18n.tr("Включить"), I18n.tr("Живой пинг, джиттер и потери через туннель (идут и в уведомление). UDP разрешён даже при «Только TCP», на соединении с сервером включён TCP NoDelay (небольшой выигрыш)."), ui.mode) { on ->
                        model.setMode(on) }
                    if (ui.mode) {
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!ui.connected) Text(I18n.tr("Подключитесь к серверу: пинг считается по рабочему туннелю."), style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
                            else if (live == null) Text(I18n.tr("Замеряю…"), style = MaterialTheme.typography.bodySmall)
                            else {
                                Text(I18n.tr("HTTP через Xray"), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                val enoughJitter = DiagnosticPresentation.hasJitter(live.samples)
                                val metrics: @Composable (Modifier) -> Unit = { modifier ->
                                    GameMetric(modifier, "HTTP-задержка", if (live.last >= 0) "${live.last} мс" else "—", if (live.last >= 0) col(live.last) else Pal.Gray)
                                }
                                BoxWithConstraints(Modifier.fillMaxWidth()) {
                                if (VitrumAdaptiveLayout.stackTraffic(maxWidth.value, androidx.compose.ui.platform.LocalDensity.current.fontScale)) {
                                    metrics(Modifier.fillMaxWidth())
                                    GameMetric(Modifier.fillMaxWidth(), "Джиттер", if (enoughJitter) "${live.jitter} мс" else "—", MaterialTheme.colorScheme.onSurface)
                                    GameMetric(Modifier.fillMaxWidth(), "Без HTTP-ответа", if (live.samples.isNotEmpty()) "${live.loss}%" else "—", if (live.samples.isEmpty()) Pal.Gray else if (live.loss == 0) Pal.Green else Pal.Amber)
                                } else {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        metrics(Modifier.weight(1f))
                                        GameMetric(Modifier.weight(1f), "Джиттер", if (enoughJitter) "${live.jitter} мс" else "—", MaterialTheme.colorScheme.onSurface)
                                        GameMetric(Modifier.weight(1f), "Без HTTP-ответа", if (live.samples.isNotEmpty()) "${live.loss}%" else "—", if (live.samples.isEmpty()) Pal.Gray else if (live.loss == 0) Pal.Green else Pal.Amber)
                                    }
                                }
                                }
                                Text(
                                    I18n.tr(if (live.avg >= 0) "Среднее: ${live.avg} мс" else "Нет ответов"),
                                    Modifier.padding(top = 8.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val sm = live.samples
                                val top = GameAnalysisPolicy.chartScale(listOf(sm))
                                Text(I18n.tr("История HTTP-замеров") + " · " + I18n.tr("{0} мс".replace("{0}", top.toString())),
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                GameSeriesChart(sm, sm.size, top)
                                Text(I18n.tr("× — нет HTTP-ответа; пустые позиции не измерялись. Числа в мс."),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }

                        }
                    }
                }
                GroupTitle("Цель замера")
                Panel {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(targetDraft, { targetDraft = it }, Modifier.fillMaxWidth(), singleLine = true, enabled = !ui.busy,
                            isError = !targetValid, label = { Text(I18n.tr("Цель замера")) },
                            supportingText = { Text(I18n.tr(if (!targetValid) "Некорректный адрес или порт." else "http://адрес или хост[:порт] веб-сервера: замеряется задержка HTTP-запросов по открытому туннелю. Игровые UDP-порты так измерить нельзя.")) })
                        FilledTonalButton({ model.setTarget(targetDraft.trim()) }, enabled = targetChanged && targetValid && !ui.busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(I18n.tr("Сохранить")) }
                    }
                }
                GroupTitle("Smart Gaming")
                Panel {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(I18n.tr("Для каждого из 10 лучших серверов (сначала избранные) делает 12 замеров по уже открытому туннелю: задержка, джиттер, потери. Подключаться к VPN не нужно."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button({ model.test() }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !ui.busy && ui.hasServers && !targetChanged && targetValid, shape = RoundedCornerShape(14.dp)) {
                                if (ui.busy) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)) }
                                Text(I18n.tr(if (ui.busy) "Идёт тест…" else "Запустить тест")) }
                        ProbeTaskNotice(probeTasks, setOf(ProbeKind.GAME), model::cancelProbe)
                        val recommended = ui.recommendation.takeUnless { targetChanged || ui.busy }
                        recommended?.let { best ->
                            Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.primaryContainer) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(I18n.tr("Рекомендован для текущей HTTP-цели"), style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    Text(best.name, style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    Text(I18n.tr("${best.avg} мс") + " · " + I18n.tr("джиттер ${best.jitter} мс · потери ${best.loss}% · мин ${best.min}/макс ${best.max}"),
                                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    Text(I18n.tr("Успешные ответы: ${best.successCount}/${best.sampleCount}"),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                            }
                        }
                        if (res.isNotEmpty()) GameBatchOverviewPanel(GameAnalysisPolicy.overview(res))
                        if (targetChanged && res.isNotEmpty()) Text(I18n.tr("Результаты относятся к сохранённой цели."),
                            style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
                        if (!ui.busy && compared.isNotEmpty()) GameComparisonPanel(compared)
                        Text(I18n.tr("Оценка HTTP, а не UDP-пинг игры. Рекомендация действует до пяти минут."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        res.forEach { r ->
                            val isSelected = ui.selectedId == r.id
                            val isCompared = compared.any { it.id == r.id }
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .semantics { selected = isSelected }
                                    .clickable(enabled = !ui.busy, role = Role.Button) { choose(r) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (recommended === r) { Icon(RayIcons.StarFilled, null, Modifier.size(14.dp), tint = Pal.Amber); Spacer(Modifier.width(5.dp)) }
                                        Text(splitFlag(r.name).second, style = MaterialTheme.typography.titleSmall,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(when {
                                        r.sampleCount == 0 -> I18n.tr("Нет данных")
                                        r.avg >= 0 -> I18n.tr("джиттер ${r.jitter} мс · потери ${r.loss}% · мин ${r.min}/макс ${r.max}")
                                        else -> I18n.tr("нет ответа")
                                    }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(I18n.tr("Успешные ответы: ${r.successCount}/${r.sampleCount}") +
                                        " · " + I18n.tr("Выполнено замеров: ${r.sampleCount}/${SmartGamingPolicy.SERIES_SIZE}"),
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (r.sampleCount < SmartGamingPolicy.SERIES_SIZE && r.note.isNotBlank()) {
                                        Text(I18n.tr(r.note), style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                if (isSelected) {
                                    Icon(RayIcons.Check, null, Modifier.padding(end = 6.dp).size(18.dp),
                                        tint = MaterialTheme.colorScheme.primary)
                                }
                                Text(if (r.avg >= 0) I18n.tr("${r.avg} мс") else "—", color = col(r.avg), fontWeight = FontWeight.Bold)
                            }
                            FilterChip(
                                selected = isCompared,
                                onClick = { comparedIds = GameAnalysisPolicy.toggle(comparedIds, r.id, res) },
                                enabled = !ui.busy && (isCompared || compared.size < GameAnalysisPolicy.COMPARE_LIMIT),
                                label = { Text(I18n.tr(if (isCompared) "В сравнении" else "Сравнить")) }
                            )
                        }
                        recommended?.takeIf { it.id != ui.selectedId }?.let { best ->
                            TextButton({
                                if (model.canRecommend(best)) choose(best)
                                else AppState.message = I18n.tr("Рекомендация устарела, повторите тест")
                            }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Text(I18n.tr(if (ui.connected) "Переключиться на лучший сервер" else "Выбрать лучший сервер"))
                            }
                        }
                    }
                }
                GroupTitle(I18n.tr("Игры на телефоне"))
                Panel {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(I18n.tr("Выберите игры и пустите через VPN только их или, наоборот, мимо VPN. Выбрано программ: ${ui.apps.size}."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton({ model.addGames(installedGames()) }, Modifier.weight(1f).heightIn(min = 48.dp)) { Text(I18n.tr("Найти игры")) }
                            FilledTonalButton({ routing.openApps(AppsPickerEntry.GAME) }, Modifier.weight(1f).heightIn(min = 48.dp)) { Text(I18n.tr("Выбрать вручную")) }
                        }
                        Segmented(listOf("Все", "Только выбранные", "Кроме выбранных").map(I18n::tr), ui.appMode) { model.setAppMode(it) }
                        Text(I18n.tr("«Только выбранные» значит, что через VPN идут лишь отмеченные программы, остальное напрямую. Применяется при следующем подключении."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    if (selectionBlocked) ServerChoiceBlockedDialog { selectionBlocked = false }
    appsEditing?.takeIf { it.entry == AppsPickerEntry.GAME }?.let {
        AppPicker(it, routing::toggleApp, routing::saveApps, routing::closeApps)
    }
}

