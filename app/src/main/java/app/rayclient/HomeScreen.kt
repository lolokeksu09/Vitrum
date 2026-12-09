@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package app.rayclient

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlin.math.roundToInt
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay

/** Large, native single-action control. The label always matches the real VPN action. */
@Composable
internal fun MainActivity.PowerButton(
    busy: Boolean,
    on: Boolean,
    desc: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val foreground = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary
    Button(
        onClick = { haptic.tap(HapticFeedbackType.LongPress); onClick() },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .semantics { contentDescription = I18n.tr(desc); role = Role.Button },
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (on) MaterialTheme.colorScheme.surfaceContainerHighest
                else MaterialTheme.colorScheme.primary,
            contentColor = foreground
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
    ) {
        if (busy) {
            CircularProgressIndicator(
                Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = foreground
            )
        } else {
            Icon(RayIcons.Plug, contentDescription = null, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(I18n.tr(desc), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center)
    }
}

/** Колонка панели скорости: крупное число и живой график за последние 40 секунд. */
@Composable
private fun SpeedCol(mod: Modifier, label: String, value: String, color: Color, history: List<Long>) {
    Column(mod.padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(I18n.tr(label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = UiValuePolicy.detailLines(androidx.compose.ui.platform.LocalDensity.current.fontScale, 1))
        Text(value, style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold)
        Canvas(Modifier.fillMaxWidth().height(28.dp).padding(top = 6.dp)) {
            if (history.size < 2) return@Canvas
            val mx = (history.maxOrNull() ?: 0L).coerceAtLeast(1L).toFloat()
            drawLine(color.copy(alpha = 0.18f), Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 1.dp.toPx())
            val dx = size.width / (history.size - 1)
            val line = Path()
            history.forEachIndexed { k, v ->
                val x = k * dx; val y = size.height - (v.coerceAtLeast(0L) / mx).coerceIn(0f, 1f) * size.height
                if (k == 0) line.moveTo(x, y) else line.lineTo(x, y)
            }
            drawPath(line, color, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

/** Secondary actions retain their callbacks and a 48dp native touch target. */
@Composable
private fun QuickAction(mod: Modifier, text: String, enabled: Boolean = true, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick, enabled = enabled, modifier = mod.heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 10.dp)
    ) {
        Text(I18n.tr(text), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelLarge)
    }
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
    val sel = source.selected
    val presentation = ui.presentation
    val buttonLabel = when {
        connected || blocked || switching || busy -> presentation.action
        !source.hasServers -> "Добавить сервер"
        sel == null -> "Выбрать сервер"
        else -> presentation.action
    }
    val statusTint = when {
        err || blocked -> Pal.Red
        busy || switching -> Pal.Amber
        connected -> Pal.Green
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(Modifier.widthIn(max = VitrumAdaptiveLayout.HOME_MAX_WIDTH_DP.dp).fillMaxSize()
        .verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = LocalTabBottom.current + 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_logo), null, Modifier.padding(end = 10.dp).size(34.dp))
            Text(BRAND, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp, modifier = Modifier.weight(1f))
            // A navigation shortcut, not a live verdict about leak protection.
            Pill(model::showShield, Tone.fill, Modifier.padding(end = 4.dp)) {
                Icon(painterResource(R.drawable.ic_shield), I18n.tr("Щит приватности"), Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text(I18n.tr("Щит"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
            }

        }
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = androidx.compose.foundation.BorderStroke(1.dp, statusTint.copy(alpha = 0.38f))
        ) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    Modifier.clip(RoundedCornerShape(24.dp))
                        .background(statusTint.copy(alpha = 0.10f))
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(statusTint))
                    Spacer(Modifier.width(8.dp))
                    Text(I18n.tr("Состояние соединения"), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
                }
                Text(
                    I18n.tr(presentation.title),
                    Modifier.padding(top = 14.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.headlineLarge,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    I18n.tr(if (err) source.status.removePrefix("Ошибка: ") else presentation.subtitle),
                    Modifier.padding(top = 5.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = if (err || blocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                HomeElapsed(screen)
                if (source.hint.isNotBlank()) {
                    Text(
                        source.hint,
                        Modifier.padding(top = 10.dp),
                        color = Pal.Amber,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Spacer(Modifier.height(17.dp))
                PowerButton(
                    busy = busy || switching,
                    on = connected || blocked || switching,
                    desc = buttonLabel,
                    enabled = !connection.selecting
                ) {
                    when (model.powerAction()) {
                        HomePowerAction.START, HomePowerAction.STOP -> toggle()
                        HomePowerAction.ADD -> model.requestAdd()
                        HomePowerAction.CHOOSE -> openServers()
                        HomePowerAction.IGNORE -> Unit
                    }
                }
            }
        }

        if (!source.hasServers) {
            WelcomePanel()
        } else {
            Panel(Modifier.padding(bottom = 10.dp)) {
                Column(
                    Modifier.fillMaxWidth()
                        .clickable(role = Role.Button) { openServers() }
                        .padding(horizontal = 16.dp, vertical = 15.dp)
                ) {
                    val detailLines = UiValuePolicy.detailLines(LocalDensity.current.fontScale, 2)
                    Text(
                        I18n.tr("Сервер"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(top = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val (flag, nm) = splitFlag(sel?.name ?: "")
                        Box(
                            Modifier.size(40.dp).clip(MaterialTheme.shapes.medium)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            if (sel == null || flag.isBlank()) Icon(if (sel == null) RayIcons.Plus else RayIcons.Globe, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            else Text(flag, fontSize = 22.sp)
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (sel == null) I18n.tr("Нужно выбрать сервер") else nm,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = detailLines,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                if (sel == null) I18n.tr("Откройте список серверов")
                                else chipsOf(sel.link).joinToString(" · ") { I18n.tr(it.first) },
                                Modifier.padding(top = 5.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = detailLines,
                                overflow = TextOverflow.Ellipsis
                            )
                            source.uptime?.let { uptime ->
                                    Text(
                                        I18n.tr("Стабильность за сутки: ${(uptime * 100).roundToInt()}%"),
                                        Modifier.padding(top = 4.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                        }
                        Icon(
                            RayIcons.Chevron, null,
                            Modifier.padding(start = 8.dp).size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Manual HTTP evidence only; never imply device-wide leak protection.
        if (connected && !busy && !blocked && !switching) {
            HomeEvidencePanel(screen, model::checkAccess) { model.applyRecommendation(it, openServers) }
        }
        if (connected && !switching && !busy && !blocked) {
            HomeTrafficPanel(screen)
        }
        // Secondary entry points stay below the connection action and server choice.
        GroupTitle("Инструменты")
        Panel(Modifier.padding(bottom = 10.dp)) {
            SwitchRow("Kill switch", "", source.killSwitch) { model.toggleKillSwitch() }
            HorizontalDivider(color = Tone.divider)
            AdaptiveActionPair(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                first = { actionModifier ->
                    if (connected) QuickAction(actionModifier, "Мой IP",
                        enabled = !busy && !switching && !ui.ipBusy, onClick = model::checkIp)
                    else QuickAction(actionModifier, "Smart Connect",
                        enabled = connection.idle && source.hasServers, onClick = quick)
                },
                second = { QuickAction(it, "Журнал", onClick = model::showJournal) }
            )
            if (connected && source.myIp.isNotBlank()) Text(source.myIp, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), textAlign = TextAlign.Center)
            HorizontalDivider(color = Tone.divider)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .clickable(role = Role.Button) { model.showGame() }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(painterResource(R.drawable.ic_gamepad), null, Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(I18n.tr("Игровой режим"), style = MaterialTheme.typography.titleSmall)
                    val gamePing = source.gamePing
                    Text(I18n.tr(if (!source.gameMode) "выкл"
                        else if (gamePing != null && gamePing >= 0) "$gamePing мс" else "вкл"),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (source.gameMode) Pal.Green else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(RayIcons.Chevron, null, Modifier.padding(start = 8.dp).size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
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
            Modifier.padding(top = 9.dp),
            style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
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
    Panel(Modifier.padding(bottom = 10.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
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
    val traffic by remember(screen) { derivedStateOf(structuralEqualityPolicy()) { screen.value.traffic } }
    val downHist = traffic.down
    val upHist = traffic.up
    val down = downHist.lastOrNull() ?: 0L
    val up = upHist.lastOrNull() ?: 0L
    val total = traffic.total
    GroupTitle("Трафик")
    Panel(Modifier.padding(bottom = 10.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (VitrumAdaptiveLayout.stackTraffic(maxWidth.value, LocalDensity.current.fontScale)) {
            Column(Modifier.fillMaxWidth()) {
            SpeedCol(Modifier.fillMaxWidth(), "↓ Загрузка", speed(down), Pal.Green, downHist)
            HorizontalDivider(color = Tone.divider)
            SpeedCol(Modifier.fillMaxWidth(), "↑ Отдача", speed(up), Pal.Blue, upHist)
            }
        } else {
            Row(Modifier.height(IntrinsicSize.Min)) {
                SpeedCol(Modifier.weight(1f), "↓ Загрузка", speed(down), Pal.Green, downHist)
                Box(Modifier.padding(vertical = 14.dp).width(1.dp).fillMaxHeight().background(Tone.divider))
                SpeedCol(Modifier.weight(1f), "↑ Отдача", speed(up), Pal.Blue, upHist)
            }
        }
        }
        HorizontalDivider(color = Tone.divider)
        AdaptiveActionPair(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            first = { metric ->
                Column(metric, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(I18n.tr("За сессию"), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(size(total), style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"))
                }
            },
            second = { metric ->
                Column(metric, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(I18n.tr("Сегодня"), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(size(traffic.today), style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"))
                }
            })
    }
}

@Composable
internal fun MainActivity.WelcomePanel() = Panel(Modifier.padding(bottom = 6.dp)) {
    Column(Modifier.padding(18.dp)) {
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

