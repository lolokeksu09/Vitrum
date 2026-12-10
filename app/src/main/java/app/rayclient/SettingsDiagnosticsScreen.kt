@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package app.rayclient

import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun MainActivity.SettingsDiagnostics() {
    val act = this
    val model = settingsViewModel
    val ui by model.state.collectAsStateWithLifecycle()
    val diagnostic = diagnosticViewModel
    val diagnostics by diagnostic.state.collectAsStateWithLifecycle()
    val probeTasks by diagnostic.probeTasks.collectAsStateWithLifecycle()
    val speedBusy by diagnostic.speedBusy.collectAsStateWithLifecycle()
    val speedCancelling by diagnostic.speedCancelling.collectAsStateWithLifecycle()
    val diagnosticCancelling by diagnostic.diagnosticCancelling.collectAsStateWithLifecycle()
    var directCheck by remember { mutableStateOf<DiagnosticKind?>(null) }
    var showLog by remember { mutableStateOf(false) }
    var confirmLogClear by remember { mutableStateOf(false) }
    var showChoiceBlocked by remember { mutableStateOf(false) }
    var speedSettings by rememberSaveable { mutableStateOf(false) }
    var logSettings by rememberSaveable { mutableStateOf(false) }
    GroupTitle("Проверка соединения")
    Panel {
        Column(Modifier.padding(16.dp)) {
            val selSv = diagnostics.selected
            Text(selSv?.let { I18n.tr("Выбран: ${it.name}") } ?: I18n.tr("Выберите сервер на главном экране"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FilledTonalButton({ diagnostic.diagnose(DiagnosticKind.WIZARD) },
                Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp), enabled = !diagnostics.diagnosticBusy) { Text(if (diagnostics.diagnosticBusy) I18n.tr("Проверка…") else I18n.tr("Почему не подключается")) }
            FilledTonalButton({ diagnostic.diagnose(DiagnosticKind.SERVER) },
                Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp), enabled = selSv != null && !diagnostics.diagnosticBusy) { Text(if (diagnostics.diagnosticBusy) I18n.tr("Проверка…") else I18n.tr("Проверить выбранный сервер")) }
            FilledTonalButton({ directCheck = DiagnosticKind.PORTS },
                Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp), enabled = !diagnostics.diagnosticBusy) { Text(I18n.tr("Проверка портов и IP")) }
            TextButton({ directCheck = DiagnosticKind.ALL_PORTS },
                enabled = !diagnostics.diagnosticBusy, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Полное сканирование портов (до минуты)")) }
            if (diagnostics.diagnosticBusy) TextButton(diagnostic::dismissReport, enabled = !diagnosticCancelling, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(I18n.tr(if (diagnosticCancelling) "Останавливаю замер…" else "Отмена"))
            }
        }
    }
    GroupTitle("Тест скорости", "Скачивает тестовый файл через VPN и показывает скорость загрузки в Мбит/с. Запускается только по кнопке, качает не больше 20 МБ и не дольше 8 секунд: на мобильной сети это тратит трафик. Работает только при подключении. Файл по умолчанию на стороннем сервере (speedtest.tele2.net), его доступность я не проверял; если не отвечает, укажите свой адрес файла по http. Скорость зависит от сервера, сети и времени суток, одно измерение это ориентир.")
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val can = diagnostics.session.ready && !speedBusy
            FilledTonalButton({ diagnostic.measureSpeed(ui.speedUrl) }, enabled = can, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(if (speedBusy) I18n.tr("Измеряю…") else I18n.tr("Измерить скорость через VPN")) }
            if (speedBusy) TextButton(diagnostic::cancelSpeed, enabled = !speedCancelling, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(I18n.tr(if (speedCancelling) "Останавливаю замер…" else "Отмена"))
            }
            if (!ui.connected) Text(I18n.tr("Подключитесь к серверу, чтобы измерить."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            diagnostics.speed?.let { r ->
                if (r.ok) {
                    Text(I18n.tr("↓ %.1f Мбит/с").format(r.mbps), style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), color = Pal.Green)
                    Text(I18n.tr("Получено ${size(r.bytes)} за ${"%.1f".format(r.ms / 1000.0)} с. Ответ сервера через ${r.ttfbMs} мс."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else Text(r.note.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodyMedium, color = Pal.Amber)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        DiagnosticSettingsDisclosure("Настройки теста скорости", speedSettings, { speedSettings = !speedSettings })
        if (speedSettings) Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(ui.speedUrl, { model.setSpeedUrl(it.trim()) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(I18n.tr("Адрес файла для теста (http)")) })
        }
    }
    GroupTitle("Сравнение серверов")
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            var askAll by remember { mutableStateOf(false) }
            val cands = diagnostics.candidates
            var confirmedCandidates by remember { mutableStateOf<List<Server>>(emptyList()) }
            FilledTonalButton({ confirmedCandidates = cands.toList(); askAll = true }, enabled = !diagnostics.speedAllBusy && cands.isNotEmpty(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(if (diagnostics.speedAllBusy) I18n.tr("Проверяю серверы…") else I18n.tr("Скорость всех серверов")) }
            Text(I18n.tr("Серверы проверяются по очереди без подключения к VPN: до ${cands.size} (избранные и лучшие по рейтингу), каждому не больше ${SpeedTest.ALL_MAX_BYTES / 1024 / 1024} МБ."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ProbeTaskNotice(probeTasks, setOf(ProbeKind.SPEED), diagnostic::cancelProbe)
            val ranked = SpeedTest.rank(diagnostics.speedResults)
            ranked.forEach { (id, r) ->
                val sv = ui.servers.firstOrNull { it.id == id }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(sv?.name ?: "—", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    Text(I18n.tr("%.1f Мбит/с").format(r.mbps), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = Pal.Green)
                }
            }
            val failed = diagnostics.speedResults.count { !it.value.ok }
            if (failed > 0) Text(I18n.tr("Без результата: $failed."), style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
            SpeedTest.fastestId(diagnostics.speedResults)?.let { best ->
                if (!diagnostics.speedAllBusy) TextButton({
                    when (act.chooseServerFromUi(best)) {
                        ServerChoiceDecision.SELECT, ServerChoiceDecision.NO_CHANGE -> AppState.message = I18n.tr("Самый быстрый сервер выбран")
                        ServerChoiceDecision.REQUEST_SWITCH -> AppState.message = I18n.tr("Переключение на самый быстрый сервер запрошено")
                        ServerChoiceDecision.REQUIRE_DISCONNECT -> showChoiceBlocked = true
                        null -> Unit
                    }
                }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Выбрать самый быстрый")) }
            }
            if (askAll) RayConfirmDialog(
                title = I18n.tr("Проверить скорость серверов?"),
                message = I18n.tr("Будет проверено серверов: ${confirmedCandidates.size}. С каждого скачивается до ${SpeedTest.ALL_MAX_BYTES / 1024 / 1024} МБ, всего не больше ${confirmedCandidates.size * (SpeedTest.ALL_MAX_BYTES / 1024 / 1024)} МБ. На мобильной сети это расходует трафик. Проверка идёт мимо VPN, в обход текущего подключения."),
                confirmLabel = I18n.tr("Проверить"),
                onConfirm = { askAll = false; diagnostic.speedAll(ui.speedUrl, confirmedCandidates) },
                onDismiss = { askAll = false }
            )
        }
    }
    GroupTitle("Журнал Xray", "Уровень записи в журнал ядра. error: только ошибки. warning: ошибки и предупреждения (по умолчанию). info: ещё и сведения о соединениях. debug: подробно, для поиска причины сбоя. На info и debug в журнал попадают адреса и домены, к которым вы обращаетесь; журнал лежит только в закрытой папке приложения и очищается при следующем подключении. Верните warning, когда разберётесь.")
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton({ confirmLogClear = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Очистить журнал Xray")) }
            if (ui.xrayLog == "info" || ui.xrayLog == "debug")
                Text(I18n.tr("В журнале будут адреса и домены ваших соединений. Включайте на время поиска сбоя. Журнал можно посмотреть ниже в «Диагностике»."), style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
            TextButton({ showLog = !showLog }, Modifier.padding(top = 4.dp).heightIn(min = 48.dp)) { Text(if (showLog) I18n.tr("Скрыть лог Xray") else I18n.tr("Показать лог Xray")) }
            if (showLog) Text(diagnostics.logTail.ifBlank { I18n.tr("Пока пусто") }, style = MaterialTheme.typography.bodySmall)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        DiagnosticSettingsDisclosure("Уровень журнала", logSettings, { logSettings = !logSettings },
            subtitle = ui.xrayLog)
        if (logSettings) Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Segmented(listOf("error", "warning", "info", "debug"), XrayLog.LEVELS.indexOf(ui.xrayLog).coerceAtLeast(1)) { model.setXrayLog(XrayLog.LEVELS[it]) }
            Text(I18n.tr("Если VPN включён, туннель перезапустится."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (confirmLogClear) RayConfirmDialog(
        title = I18n.tr("Очистить журнал Xray"), message = I18n.tr("Будет удалён текущий журнал Xray. Новые записи могут появиться снова."),
        confirmLabel = I18n.tr("Очистить"), destructive = true,
        onConfirm = { confirmLogClear = false; diagnostic.clearLog() }, onDismiss = { confirmLogClear = false })
    directCheck?.let { kind ->
        RayConfirmDialog(
            title = I18n.tr("Сравнить IP вне VPN?"),
            message = I18n.tr("VITRUM выполнит HTTPS-запрос к внешней службе из собственного процесса, исключённого из Android VPN. Служба увидит ваш прямой IP. Затем приложение сравнит его с IP через Xray. Равенство или различие адресов не доказывает отсутствие утечек других приложений."),
            confirmLabel = I18n.tr("Запросить прямой IP"),
            onConfirm = { directCheck = null; diagnostic.diagnose(kind, directConsent = true) },
            onDismiss = { directCheck = null }
        )
    }
    if (showChoiceBlocked) ServerChoiceBlockedDialog { showChoiceBlocked = false }
}

@Composable
private fun DiagnosticSettingsDisclosure(title: String, expanded: Boolean, onClick: () -> Unit,
                                         subtitle: String? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = VitrumVisualTokens.TOUCH_MIN.dp)
        .semantics { stateDescription = I18n.tr(if (expanded) "Развёрнуто" else "Свёрнуто") }
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(I18n.tr(title), style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(RayIcons.Chevron, null, Modifier.size(20.dp).rotate(if (expanded) 90f else 0f),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
