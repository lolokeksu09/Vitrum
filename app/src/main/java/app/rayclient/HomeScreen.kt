@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package app.rayclient

import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.platform.LocalDensity

/** Each direction observes only its own samples. The graph reads them in the draw cache. */
@Composable
private fun SpeedCol(mod: Modifier, label: String, color: Color, screen: State<HomeUiState>, download: Boolean) {
    val history = remember(screen, download) {
        derivedStateOf(structuralEqualityPolicy()) {
            if (download) screen.value.source.down else screen.value.source.up
        }
    }
    Column(mod.padding(horizontal = VitrumVisualTokens.CONTENT_PADDING.dp, vertical = 10.dp)) {
        Text(I18n.tr(label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = UiValuePolicy.detailLines(androidx.compose.ui.platform.LocalDensity.current.fontScale, 1))
        HomeSpeedValue(history)
        HomeSpeedGraph(history, color)
    }
}

@Composable
private fun HomeSpeedValue(history: State<List<Long>>) {
    val latest by remember(history) {
        derivedStateOf(structuralEqualityPolicy()) { history.value.lastOrNull() ?: 0L }
    }
    Text(speed(latest), style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
        fontWeight = FontWeight.Bold)
}

@Composable
private fun HomeSpeedGraph(history: State<List<Long>>, color: Color) {
    val graph = remember(history, color) {
        Modifier.drawWithCache {
            val samples = history.value
            if (samples.size < 2) {
                onDrawBehind {}
            } else {
                val line = Path()
                HomeSpeedGeometry.points(samples, size.width, size.height) { index, x, y ->
                    if (index == 0) line.moveTo(x, y) else line.lineTo(x, y)
                }
                val area = Path().apply {
                    addPath(line)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                val fill = Brush.verticalGradient(listOf(color.copy(alpha = 0.24f), color.copy(alpha = 0.02f)))
                val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
                val baselineWidth = 1.dp.toPx()
                onDrawBehind {
                    drawLine(color.copy(alpha = 0.18f), Offset(0f, size.height - 1f),
                        Offset(size.width, size.height - 1f), baselineWidth)
                    drawPath(area, fill)
                    drawPath(line, color, style = stroke)
                }
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(38.dp).padding(top = 6.dp).then(graph))
}

@Composable
internal fun MainActivity.HomeTab(toggle: () -> Unit, quick: () -> Unit, still: Boolean = false, openServers: () -> Unit) {
    val model = homeViewModel
    val screen = model.state.collectAsStateWithLifecycle()
    val ui by remember(screen) { derivedStateOf(structuralEqualityPolicy()) { screen.value.chrome } }
    val source = ui
    val connection = source.connection
    val connected = connection.connected
    val switching = connection.switching
    val busy = connection.busy || connection.selecting
    val blocked = connection.blocked
    val err = ui.error
    val presentation = ui.presentation
    val power = ui.powerAction
    val buttonLabel = HomeActionPolicy.label(power, connection)
    val visualMode = HomeStatusPolicy.mode(connected, busy, blocked, err, connection.selecting, switching)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = VitrumAdaptiveLayout.HOME_MAX_WIDTH_DP.dp).fillMaxSize()
            .verticalScroll(rememberScrollState()).padding(start = VitrumVisualTokens.PAGE_GUTTER.dp,
                end = VitrumVisualTokens.PAGE_GUTTER.dp, bottom = LocalTabBottom.current + VitrumVisualTokens.PAGE_GUTTER.dp),
            verticalArrangement = Arrangement.spacedBy(VitrumVisualTokens.SECTION_GAP.dp)) {
            HomeDashboardHeader(onOpenShield = model::showShield)
            ConnectionHero(
                mode = visualMode,
                title = I18n.tr(presentation.title),
                subtitle = I18n.tr(if (err) source.status.removePrefix("Ошибка: ") else presentation.subtitle),
                actionLabel = I18n.tr(buttonLabel),
                enabled = power != HomePowerAction.IGNORE,
                primaryAction = power == HomePowerAction.START || power == HomePowerAction.ADD || power == HomePowerAction.CHOOSE,
                still = still,
                modifier = Modifier,
                elapsed = { HomeElapsed(screen) },
                hint = {
                    if (source.hint.isNotBlank()) Text(source.hint, Modifier.padding(top = 8.dp),
                        color = Pal.Amber, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                },
                onAction = {
                    when (model.powerAction()) {
                        HomePowerAction.START, HomePowerAction.STOP -> toggle()
                        HomePowerAction.ADD -> model.requestAdd()
                        HomePowerAction.CHOOSE -> openServers()
                        HomePowerAction.IGNORE -> Unit
                    }
                }
            )

            if (!source.hasServers) WelcomePanel()
            else HomeServerCard(source.selected, source.uptime, openServers)

            // Stable tunnel metrics first; tools remain above the longer evidence panel.
            val showSession = connected && !switching && !busy && !blocked
            if (showSession) HomeTrafficPanel(screen)
            HomeToolsPanel(source, onToggleKillSwitch = model::toggleKillSwitch,
                onSmartConnect = quick, onCheckIp = model::checkIp,
                onJournal = model::showJournal, onGame = model::showGame)
            if (showSession) HomeEvidencePanel(screen, model::checkAccess) {
                model.applyRecommendation(it, openServers)
            }
        }
    }
}

/** Only this restartable scope observes elapsed seconds. */
@Composable
private fun HomeElapsed(screen: State<HomeUiState>) {
    val elapsed by remember(screen) { derivedStateOf(structuralEqualityPolicy()) { screen.value.elapsedSeconds } }
    elapsed?.let { sec ->
        Text(
            "%02d:%02d:%02d".format(sec / 3600, sec % 3600 / 60, sec % 60),
            Modifier.padding(top = VitrumVisualTokens.INLINE_GAP.dp),
            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun MainActivity.HomeEvidencePanel(screen: State<HomeUiState>, onCheck: () -> Unit,
    onRecommendation: (SmartRecommendation) -> Unit) {
    val evidence by remember(screen) { derivedStateOf(structuralEqualityPolicy()) { screen.value.evidence } }
    val proof = evidence.proof
    val fresh = evidence.fresh
    val checking = fresh && proof?.outcome == ProbeOutcome.CHECKING
    val reachable = fresh && proof?.outcome == ProbeOutcome.REACHABLE
    val headline = when {
        !fresh -> "Доступ не проверен"
        checking -> "Проверка доступа…"
        reachable -> "HTTP-ответ получен"
        else -> "HTTP-ответ не получен"
    }
    val detail = when {
        !fresh -> "Xray запущен · проверка по запросу"
        checking -> "Запрос через Xray"
        reachable -> "${proof!!.elapsedMs} мс · ${evidence.ageSeconds} с назад"
        else -> "Не удалось получить HTTP-ответ через Xray"
    }
    Panel {
        Column(Modifier.fillMaxWidth().padding(VitrumVisualTokens.CONTENT_PADDING.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (reachable) Icons.Default.CheckCircle else Icons.Default.Info,
                    contentDescription = null,
                    tint = if (reachable) Pal.Green else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(I18n.tr(headline), style = MaterialTheme.typography.titleSmall)
                    Text(I18n.tr(detail), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                I18n.tr("Только HTTP через Xray. DNS, IPv6, другие приложения и утечки не проверены."),
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HomeConnectionIntelligence(screen, onRecommendation)
            FilledTonalButton(
                onClick = onCheck,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp),
                enabled = !checking
            ) {
                Text(I18n.tr(if (checking) "Проверяю…" else if (fresh) "Проверить снова" else "Проверить доступ"))
            }
        }
    }
}

@Composable
private fun MainActivity.HomeConnectionIntelligence(screen: State<HomeUiState>, onRecommendation: (SmartRecommendation) -> Unit) {
    val analysis by remember(screen) { derivedStateOf(structuralEqualityPolicy()) { screen.value.connectionAnalysis } }
    val observation by remember(screen) { derivedStateOf(structuralEqualityPolicy()) { screen.value.failoverAdvisory } }
    val recommendation by remember(screen) { derivedStateOf(structuralEqualityPolicy()) { screen.value.recommendation } }
    if (analysis.finding == ConnectionFinding.UNKNOWN ||
        (analysis.finding == ConnectionFinding.HTTP_RESPONSE && analysis.manual && !analysis.monitor)) return
    val description = when (analysis.finding) {
        ConnectionFinding.UNKNOWN -> "Доступ не проверен"
        ConnectionFinding.OBSERVING -> "Накопление наблюдений"
        ConnectionFinding.HTTP_RESPONSE -> "HTTP-ответ получен"
        ConnectionFinding.HTTP_NO_REPLY -> "HTTP-ответ не получен"
        ConnectionFinding.HTTP_TIMEOUT -> "Истекло время ожидания HTTP-ответа"
        ConnectionFinding.HTTP_CLOSED -> "Соединение закрыто до HTTP-ответа"
        ConnectionFinding.HTTP_ERROR -> "Получен ошибочный HTTP-ответ"
        ConnectionFinding.NETWORK_UNAVAILABLE -> "Сеть недоступна, состояние сервера неизвестно"
        ConnectionFinding.LOCAL_PROBE_UNAVAILABLE -> "Служебная проверка недоступна"
        ConnectionFinding.DEGRADED -> "Качество ответа ухудшилось"
        ConnectionFinding.MIXED -> "Наблюдения различаются, причина не установлена"
    }
    val evidenceSource = when {
        analysis.manual && analysis.monitor -> "Ручная проверка и Smart Failover"
        analysis.manual -> "Ручная проверка"
        else -> "Smart Failover"
    }
    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Tone.divider)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Connection Intelligence", style = MaterialTheme.typography.titleSmall)
            Text(I18n.tr(description), style = MaterialTheme.typography.bodyMedium)
            Text(I18n.tr(evidenceSource), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            observation?.latencyMs?.let {
                Text(I18n.tr("Последняя проверка: ${it} мс"), style = MaterialTheme.typography.bodySmall)
            }
            Text(I18n.tr("HTTP-наблюдения не определяют точную причину сбоя и не доказывают отсутствие утечек."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            recommendation?.let { current ->
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Tone.divider)
                SmartRecommendationContent(current) { onRecommendation(current) }
            }
    }
}

@Composable
private fun SmartRecommendationContent(recommendation: SmartRecommendation, onAction: () -> Unit) {
    val advice = when (recommendation.kind) {
        RecommendationKind.CHECK_DEVICE_NETWORK -> "Проверьте Wi-Fi или мобильные данные. Состояние сервера пока неизвестно."
        RecommendationKind.INSPECT_LOCAL_PROBE -> "Посмотрите журнал Xray. Недоступность служебной проверки не доказывает сбой сервера."
        RecommendationKind.RECHECK_HTTP -> "Повторите проверку HTTP. Одного сбоя недостаточно для вывода о состоянии сервера."
        RecommendationKind.RECHECK_MIXED -> "Повторите проверку: результаты различаются."
        RecommendationKind.COMPARE_SERVERS -> "Сравните доступные серверы. Перед переключением выполните свежий замер."
        RecommendationKind.RECHECK_DEGRADED -> "Повторите проверку качества. Другого сервера в списке нет."
    }
    val action = when (recommendation.action) {
        RecommendationAction.NONE -> null
        RecommendationAction.OPEN_JOURNAL -> "Открыть журнал"
        RecommendationAction.RECHECK -> null // Existing manual check button below serves this action.
        RecommendationAction.OPEN_SERVERS -> "Открыть список серверов"
    }
    Text("Smart Recommendations", style = MaterialTheme.typography.titleSmall)
    Text(I18n.tr(advice), style = MaterialTheme.typography.bodyMedium)
    if (action != null) {
        FilledTonalButton(onClick = onAction,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp)) {
            Text(I18n.tr(action))
        }
    }
}

@Composable
private fun MainActivity.HomeTrafficPanel(screen: State<HomeUiState>) {
    Panel {
        HomeSectionHeading("Трафик", Modifier.padding(start = VitrumVisualTokens.CONTENT_PADDING.dp,
            end = VitrumVisualTokens.CONTENT_PADDING.dp, top = 10.dp))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (VitrumAdaptiveLayout.stackTraffic(maxWidth.value, LocalDensity.current.fontScale)) {
            Column(Modifier.fillMaxWidth()) {
            SpeedCol(Modifier.fillMaxWidth(), "↓ Загрузка", Pal.Green, screen, download = true)
            HorizontalDivider(color = Tone.divider)
            SpeedCol(Modifier.fillMaxWidth(), "↑ Отдача", Pal.Blue, screen, download = false)
            }
        } else {
            Row(Modifier.height(IntrinsicSize.Min)) {
                SpeedCol(Modifier.weight(1f), "↓ Загрузка", Pal.Green, screen, download = true)
                Box(Modifier.padding(vertical = 14.dp).width(1.dp).fillMaxHeight().background(Tone.divider))
                SpeedCol(Modifier.weight(1f), "↑ Отдача", Pal.Blue, screen, download = false)
            }
        }
        }
        HorizontalDivider(color = Tone.divider)
        AdaptiveActionPair(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            first = { metric -> HomeTrafficMetric(metric, "За сессию", screen, today = false) },
            second = { metric -> HomeTrafficMetric(metric, "Сегодня", screen, today = true) })
    }
}

@Composable
private fun HomeTrafficMetric(modifier: Modifier, label: String, screen: State<HomeUiState>, today: Boolean) {
    val bytes by remember(screen, today) {
        derivedStateOf(structuralEqualityPolicy()) {
            if (today) screen.value.source.today else screen.value.source.total
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(I18n.tr(label), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(size(bytes), style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"))
    }
}

@Composable
internal fun MainActivity.WelcomePanel() = Panel {
    Column(Modifier.padding(VitrumVisualTokens.CONTENT_PADDING.dp)) {
        Text(I18n.tr("Добавьте сервер"), style = MaterialTheme.typography.titleLarge)
        Text(I18n.tr("Добавьте подписку или сервер. Скопируйте ссылку из бота или панели и вставьте её одним нажатием."), Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button({ val t = clipboardText(); if (t.isBlank()) AppState.message = I18n.tr("В буфере обмена пусто") else serverCatalogViewModel.addInput(t) },
            Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) { Text(I18n.tr("Вставить из буфера")) }
        AdaptiveActionPair(
            modifier = Modifier.padding(top = 8.dp),
            first = { FilledTonalButton({ scanCamera() }, it.heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) { Text(I18n.tr("QR камерой")) } },
            second = { FilledTonalButton({ scanImage() }, it.heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) { Text(I18n.tr("QR из фото")) } }
        )
        TextButton({ AppState.showAdd = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Ввести самому")) }
    }
}

// ================================================================ Серверы

