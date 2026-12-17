@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package app.rayclient

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
private fun GameMetric(modifier: Modifier, label: String, value: String, valueColor: Color) {
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(VitrumVisualTokens.ACTION_RADIUS.dp)) {
        Column(Modifier.padding(10.dp)) {
            Text(I18n.tr(label), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(I18n.tr(value), Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold, color = valueColor)
        }
    }
}

private fun gameLatencyColor(ms: Int): Color =
    if (ms < 80) Pal.Green else if (ms < 160) Pal.Amber else Pal.Red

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
    val res = ui.results
    var comparedIds by remember(ui.target, ui.busy) { mutableStateOf(emptyList<String>()) }
    val compared = remember(comparedIds, res) { GameAnalysisPolicy.comparison(comparedIds, res) }
    // A target may contain private URL data: do not persist a draft in saved-instance state.
    var targetDraft by remember(ui.target) { mutableStateOf(ui.target) }
    var targetExpanded by rememberSaveable { mutableStateOf(false) }
    val targetValid = DiagnosticPresentation.validGameTarget(targetDraft)
    val targetChanged = targetDraft.trim() != ui.target
    val block = GameDashboardPolicy.testBlock(ui.busy, ui.hasServers, targetValid, targetChanged)
    val recommended = GameDashboardPolicy.recommendation(ui, targetValid, targetChanged)
    Dialog({ AppState.showGame = false }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            EdgeToEdgeDialog()
            Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding(),
                contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = VitrumAdaptiveLayout.HOME_MAX_WIDTH_DP.dp).fillMaxSize()
                    .padding(horizontal = VitrumVisualTokens.PAGE_GUTTER.dp)) {
                    PageHeader("Smart Gaming 2.0", { AppState.showGame = false })
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(VitrumVisualTokens.SECTION_GAP.dp)) {
                        Panel {
                            Column(Modifier.padding(VitrumVisualTokens.CONTENT_PADDING.dp),
                                verticalArrangement = Arrangement.spacedBy(VitrumVisualTokens.INLINE_GAP.dp)) {
                                Text(I18n.tr("Цель замера") + ": " + ui.target,
                                    style = MaterialTheme.typography.bodyMedium)
                                Button({ model.test() }, Modifier.fillMaxWidth().heightIn(min = VitrumVisualTokens.TOUCH_MIN.dp),
                                    enabled = block == GameTestBlock.READY,
                                    shape = RoundedCornerShape(VitrumVisualTokens.ACTION_RADIUS.dp)) {
                                    if (ui.busy) {
                                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text(I18n.tr(if (ui.busy) "Идёт тест…" else "Запустить тест"))
                                }
                                val reason = when (block) {
                                    GameTestBlock.NO_SERVERS -> "Добавьте сервер, чтобы запустить тест."
                                    GameTestBlock.INVALID_TARGET -> "Некорректный адрес или порт."
                                    GameTestBlock.UNSAVED_TARGET -> "Сохраните или отмените изменения цели."
                                    else -> null
                                }
                                reason?.let { Text(I18n.tr(it), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error) }
                                ProbeTaskNotice(probeTasks, setOf(ProbeKind.GAME), model::cancelProbe)
                                Text(I18n.tr("Оценка HTTP, а не UDP-пинг игры. Рекомендация действует до пяти минут."),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (res.isNotEmpty()) Text(I18n.tr("Меньшая оценка HTTP-серии лучше. Учитываются задержка, её скачки и неответы подряд."),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton({ targetExpanded = !targetExpanded },
                                    enabled = !targetChanged, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                    Text(I18n.tr(if (targetExpanded || targetChanged) "Свернуть" else "Настройки замера"))
                                }
                                if (targetExpanded || targetChanged) {
                                    GameTargetEditor(targetDraft, targetValid, targetChanged, ui.busy,
                                        onChange = { targetDraft = it },
                                        onSave = { model.setTarget(targetDraft.trim()) },
                                        onDiscard = { targetDraft = ui.target })
                                }
                            }
                        }

                        HomeSectionHeading("Результаты теста")
                        if (res.isEmpty()) {
                            Panel {
                                Text(I18n.tr(if (ui.busy) "Идёт тест…" else "Пока нет результатов"),
                                    Modifier.padding(VitrumVisualTokens.CONTENT_PADDING.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            if (targetChanged) Text(I18n.tr("Результаты относятся к сохранённой цели."),
                                style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
                            if (recommended != null) {
                                GameRecommendationCard(recommended, ui.connected, recommended.id == ui.selectedId) {
                                    // Revalidate the actual row against the current repository on click.
                                    if (model.canRecommend(recommended)) choose(recommended)
                                    else AppState.message = I18n.tr("Рекомендация устарела, повторите тест")
                                }
                            } else if (!ui.busy && !targetChanged) {
                                Text(I18n.tr("Нет актуальной рекомендации"), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            res.forEach { row ->
                                val isCompared = compared.any { it.id == row.id }
                                GameResultCard(row, ui.selectedId == row.id, recommended === row,
                                    isCompared, canChoose = !ui.busy,
                                    canCompare = !ui.busy && (isCompared || compared.size < GameAnalysisPolicy.COMPARE_LIMIT),
                                    onChoose = { choose(row) },
                                    onCompare = { comparedIds = GameAnalysisPolicy.toggle(comparedIds, row.id, res) })
                            }
                            GameBatchOverviewPanel(GameAnalysisPolicy.overview(res))
                            if (!ui.busy && compared.isNotEmpty()) GameComparisonPanel(compared)
                        }

                        HomeSectionHeading("Игровой режим")
                        GameLivePanel(ui, model::setMode)
                        HomeSectionHeading("Игры на телефоне")
                        Panel {
                            Column(Modifier.padding(VitrumVisualTokens.CONTENT_PADDING.dp),
                                verticalArrangement = Arrangement.spacedBy(VitrumVisualTokens.INLINE_GAP.dp)) {
                                Text(I18n.tr("Выберите игры и пустите через VPN только их или, наоборот, мимо VPN. Выбрано программ: ${ui.apps.size}."),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                AdaptiveActionPair(
                                    first = { FilledTonalButton({ model.addGames(installedGames()) }, it.heightIn(min = 48.dp)) {
                                        Text(I18n.tr("Найти игры"))
                                    } },
                                    second = { FilledTonalButton({ routing.openApps(AppsPickerEntry.GAME) }, it.heightIn(min = 48.dp)) {
                                        Text(I18n.tr("Выбрать вручную"))
                                    } })
                                Segmented(listOf("Все", "Только выбранные", "Кроме выбранных").map(I18n::tr), ui.appMode) {
                                    model.setAppMode(it)
                                }
                                Text(I18n.tr("«Только выбранные» значит, что через VPN идут лишь отмеченные программы, остальное напрямую. Применяется при следующем подключении."),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
        }
    }
    if (selectionBlocked) ServerChoiceBlockedDialog { selectionBlocked = false }
    appsEditing?.takeIf { it.entry == AppsPickerEntry.GAME }?.let {
        AppPicker(it, routing::toggleApp, routing::saveApps, routing::closeApps)
    }
}

@Composable
private fun GameTargetEditor(draft: String, valid: Boolean, changed: Boolean, busy: Boolean,
                             onChange: (String) -> Unit, onSave: () -> Unit, onDiscard: () -> Unit) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    OutlinedTextField(draft, onChange, Modifier.fillMaxWidth(), singleLine = true, enabled = !busy,
        isError = !valid, label = { Text(I18n.tr("Цель замера")) },
        supportingText = { Text(I18n.tr(if (!valid) "Некорректный адрес или порт." else
            "http://адрес или хост[:порт] веб-сервера: замеряется задержка HTTP-запросов по открытому туннелю. Игровые UDP-порты так измерить нельзя.")) })
    AdaptiveActionPair(
        first = { FilledTonalButton(onSave, it.heightIn(min = 48.dp), enabled = changed && valid && !busy) {
            Text(I18n.tr("Сохранить"))
        } },
        second = { TextButton(onDiscard, it.heightIn(min = 48.dp), enabled = changed && !busy) {
            Text(I18n.tr("Отменить изменения"))
        } })
    Text(I18n.tr("До 10 серверов (сначала избранные), по 12 HTTP-замеров: время ответа, разброс времени и доля запросов без ответа. Это не задержка и не потери UDP-пакетов игры. Подключаться к VPN не нужно."),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun GameResultMetricsText(row: GameRow, color: Color) {
    val metric = GameDashboardPolicy.metrics(row)
    fun duration(value: Int?): String = value?.let { I18n.tr("$it мс") } ?: "—"
    Text(I18n.tr("Разброс HTTP") + ": " + duration(metric.jitter) + " · " +
        I18n.tr("Без HTTP-ответа") + ": " + (metric.noResponse?.let { "$it%" } ?: "—"),
        style = MaterialTheme.typography.bodySmall, color = color)
    if (metric.minimum != null && metric.maximum != null) {
        Text(I18n.tr("Минимум / максимум") + ": " + duration(metric.minimum) + " / " + duration(metric.maximum),
            style = MaterialTheme.typography.bodySmall, color = color)
    }
    Text(I18n.tr("Успешные ответы: ${row.successCount}/${row.sampleCount}") +
        " · " + I18n.tr("Выполнено замеров: ${row.sampleCount}/${SmartGamingPolicy.SERIES_SIZE}"),
        style = MaterialTheme.typography.labelSmall, color = color)
    GameQualityDetails(row, color)
}

@Composable
private fun GameRecommendationCard(row: GameRow, connected: Boolean, selected: Boolean, onChoose: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(VitrumVisualTokens.PANEL_RADIUS.dp),
        color = scheme.primaryContainer) {
        Column(Modifier.padding(VitrumVisualTokens.CONTENT_PADDING.dp),
            verticalArrangement = Arrangement.spacedBy(VitrumVisualTokens.INLINE_GAP.dp)) {
            Text(I18n.tr("Рекомендован для текущей HTTP-цели"),
                style = MaterialTheme.typography.labelMedium, color = scheme.onPrimaryContainer)
            Text(row.name, style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold, color = scheme.onPrimaryContainer)
            Text(I18n.tr("${row.avg} мс"), style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                color = scheme.onPrimaryContainer)
            GameResultMetricsText(row, scheme.onPrimaryContainer)
            if (selected) Text(I18n.tr("Выбран"), style = MaterialTheme.typography.labelLarge,
                color = scheme.onPrimaryContainer)
            else Button(onChoose, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(I18n.tr(if (connected) "Переключиться на лучший сервер" else "Выбрать лучший сервер"))
            }
        }
    }
}

@Composable
private fun GameResultCard(row: GameRow, selected: Boolean, recommended: Boolean, compared: Boolean,
                           canChoose: Boolean, canCompare: Boolean, onChoose: () -> Unit, onCompare: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val metrics = GameDashboardPolicy.metrics(row)
    Panel {
        Column(Modifier.fillMaxWidth().semantics { this.selected = selected }
            .clickable(enabled = canChoose, role = Role.Button, onClickLabel = I18n.tr("Выбрать сервер"), onClick = onChoose)
            .padding(VitrumVisualTokens.CONTENT_PADDING.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(splitFlag(row.name).second, Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    color = if (selected) scheme.primary else scheme.onSurface,
                    maxLines = UiValuePolicy.detailLines(LocalDensity.current.fontScale, 2), overflow = TextOverflow.Ellipsis)
                if (recommended) Icon(RayIcons.StarFilled, null, Modifier.size(18.dp), tint = Pal.Amber)
                if (selected) Icon(RayIcons.Check, null, Modifier.size(18.dp), tint = scheme.primary)
            }
            Text(I18n.tr("HTTP-задержка") + ": " + (metrics.average?.let { I18n.tr("$it мс") } ?: "—"),
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = metrics.average?.let(::gameLatencyColor) ?: scheme.onSurfaceVariant)
            val status = when {
                row.sampleCount == 0 -> "Нет данных"
                row.successCount == 0 -> "Нет ответа"
                !SmartGamingPolicy.recordable(row) -> "Неполная серия"
                else -> "Полная серия"
            }
            Text(I18n.tr(status), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            GameResultMetricsText(row, scheme.onSurfaceVariant)
            if (row.sampleCount < SmartGamingPolicy.SERIES_SIZE && row.note.isNotBlank()) {
                Text(I18n.tr(row.note), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
        HorizontalDivider(color = scheme.outlineVariant)
        FilterChip(selected = compared, onClick = onCompare, enabled = canCompare,
            modifier = Modifier.padding(horizontal = VitrumVisualTokens.CONTENT_PADDING.dp).heightIn(min = 48.dp),
            label = { Text(I18n.tr(if (compared) "В сравнении" else "Сравнить")) })
    }
}

@Composable
private fun GameLivePanel(ui: GameUiState, onMode: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val live = ui.live
    Panel {
        SwitchRow(I18n.tr("Включить"),
            I18n.tr("HTTP-замеры через рабочий Xray: время ответа, разброс и запросы без ответа (также в уведомлении). UDP-пинг и потери игровых пакетов не измеряются. UDP разрешён даже при «Только TCP»; включён TCP NoDelay."),
            ui.mode, onMode)
        if (ui.mode) {
            HorizontalDivider(color = scheme.outlineVariant)
            Column(Modifier.padding(VitrumVisualTokens.CONTENT_PADDING.dp),
                verticalArrangement = Arrangement.spacedBy(VitrumVisualTokens.INLINE_GAP.dp)) {
                if (!ui.connected) Text(I18n.tr("Подключитесь к серверу: HTTP-замеры выполняются через рабочий Xray."),
                    style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
                else if (live == null) Text(I18n.tr("Замеряю…"), style = MaterialTheme.typography.bodySmall)
                else {
                    Text(I18n.tr("HTTP через Xray"), style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurfaceVariant)
                    val jitter = DiagnosticPresentation.hasJitter(live.samples)
                    val metric: @Composable (Modifier) -> Unit = { modifier ->
                        GameMetric(modifier, "HTTP-задержка", if (live.last >= 0) "${live.last} мс" else "—",
                            if (live.last >= 0) gameLatencyColor(live.last) else scheme.onSurfaceVariant)
                    }
                    val jitterMetric: @Composable (Modifier) -> Unit = { modifier ->
                        GameMetric(modifier, "Разброс HTTP", if (jitter) "${live.jitter} мс" else "—", scheme.onSurface)
                    }
                    val lossMetric: @Composable (Modifier) -> Unit = { modifier ->
                        GameMetric(modifier, "Без HTTP-ответа", if (live.samples.isNotEmpty()) "${live.loss}%" else "—",
                            if (live.samples.isEmpty()) scheme.onSurfaceVariant else if (live.loss == 0) Pal.Green else Pal.Amber)
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        if (VitrumAdaptiveLayout.stackTraffic(maxWidth.value, LocalDensity.current.fontScale)) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                metric(Modifier.fillMaxWidth()); jitterMetric(Modifier.fillMaxWidth()); lossMetric(Modifier.fillMaxWidth())
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                metric(Modifier.weight(1f)); jitterMetric(Modifier.weight(1f)); lossMetric(Modifier.weight(1f))
                            }
                        }
                    }
                    Text(I18n.tr(if (live.avg >= 0) "Среднее: ${live.avg} мс" else "Нет ответов"),
                        style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    val samples = live.samples
                    val top = GameAnalysisPolicy.chartScale(listOf(samples))
                    Text(I18n.tr("История HTTP-замеров") + " · " + I18n.tr("$top мс"),
                        style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                    GameSeriesChart(samples, samples.size, top)
                    Text(I18n.tr("× — нет HTTP-ответа; пустые позиции не измерялись. Числа в мс."),
                        style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
        }
    }
}
