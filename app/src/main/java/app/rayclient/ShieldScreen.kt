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
internal fun MainActivity.ShieldDialog() {
    if (!AppState.showShield) return
    val model = shieldViewModel
    val ui by model.state.collectAsStateWithLifecycle()
    val dns by model.dns.collectAsStateWithLifecycle()
    val dnsBusy by model.dnsBusy.collectAsStateWithLifecycle()
    val close = { model.reset(); AppState.showShield = false }
    DisposableEffect(model) { onDispose { model.reset() } }
    var section by rememberSaveable { mutableIntStateOf(0) }
    var expandedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<Act?>(null) }
    var strengthen by remember { mutableStateOf<List<Act>?>(null) }
    var confirmDirect by remember { mutableStateOf<ProbeSession?>(null) }
    var confirmHistoryClear by remember { mutableStateOf(false) }
    val familyProof = ui.family
    val dnsRouteSnapshot = dns?.plain
    val encryptedDnsSnapshot = dns?.encrypted
    val privateDnsSnapshot = dns?.privateDns
    val openCategory: (ShieldCategory) -> Unit = { category ->
        expandedCategory = category.name
        section = 1
    }
    val apply: (Act) -> Unit = { act ->
        when (act) {
            Act.DOH -> confirm = act
            Act.VPN_SETTINGS -> doAct(act)
            Act.KILL, Act.RECONNECT -> model.strengthen(listOf(act))
            Act.NONE -> Unit
        }
    }
    val batterySettings: () -> Unit = {
        runCatching { startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            .onFailure { runCatching { startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS)) } }
        Unit
    }

    Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            EdgeToEdgeDialog()
            Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = VitrumAdaptiveLayout.HOME_MAX_WIDTH_DP.dp).fillMaxSize().padding(horizontal = VitrumVisualTokens.PAGE_GUTTER.dp)) {
                PageHeader(I18n.tr("Щит приватности"), close)
                Segmented(listOf("Обзор", "Проверки", "История").map(I18n::tr), section) { section = it }
                key(section) {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        when (section) {
                            0 -> ShieldOverview(ui, dns, onRun = model::full, onOpen = openCategory,
                                onChecks = { section = 1 }, onApply = apply, onBattery = batterySettings,
                                onStrengthen = { strengthen = it })
                            1 -> {
                                ShieldRunButton(ui, model::full)
                                ShieldHint("Прямой IP без отдельного согласия не запрашивается.")
                                ShieldCategory.entries.forEach { category ->
                                    val rows = ui.checks.filter { ShieldPresentation.category(it.key) == category }
                                    val expanded = expandedCategory == category.name
                                    val dnsFinding = dns?.let(ShieldAuditPolicy::dnsFinding)
                                    val dnsWarning = dnsFinding == AuditFinding.DIRECT_ROUTE || dnsFinding == AuditFinding.MIXED_ROUTE
                                    val state = if (category == ShieldCategory.DNS) {
                                        if (dnsWarning) St.WARN else St.UNKNOWN
                                    } else ShieldPresentation.status(rows)
                                    val status = if (category == ShieldCategory.DNS) {
                                        if (dnsWarning) dnsFinding!!.label
                                        else if (dns != null && dnsFinding != AuditFinding.UNKNOWN) "Настройки изучены · утечки не проверены"
                                        else "Утечки не проверены"
                                    } else ShieldPresentation.statusLabel(state)
                                    key(category) { ShieldCategoryCard(category.title, status, state,
                                        expanded, { expandedCategory = if (expanded) null else category.name }) {
                                        rows.forEach { ch -> ShieldCheckRow(ch, apply, batterySettings) }
                                        when (category) {
                                            ShieldCategory.CONNECTION, ShieldCategory.BACKGROUND -> Unit
                                            ShieldCategory.IP -> {
                                                if (ui.ready) {
                                                    TextButton({ confirmDirect = ShieldProbePolicy.current() }, enabled = !ui.busy && familyProof?.running != true,
                                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                                        Text(I18n.tr("Отдельно сравнить IP вне VPN"))
                                                    }
                                                }
                                                Text(I18n.tr("Ответы через VPN"), style = MaterialTheme.typography.titleSmall)
                                                ShieldHint("Проверяет ответ внешнего узла, а не отсутствие утечек.")
                                                ShieldHint("Внешняя служба увидит IP выхода VPN.")
                        val ready = ui.ready
                        FilledTonalButton({ model.family() }, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            enabled = ready && !ui.busy && familyProof?.running != true) {
                            Text(I18n.tr(if (familyProof?.running == true) "Проверяю IPv4 и IPv6…"
                                else if (familyProof != null) "Повторить IPv4 / IPv6" else "Проверить IPv4 / IPv6"))
                        }
                        if (!ready) Text(I18n.tr("Подключите VPN для проверки через Xray."),
                            style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
                        val v4 = familyProof?.ipv4
                        val v6 = familyProof?.ipv6
                        ShieldFamilyStatus("IPv4", v4, familyProof?.running == true)
                        ShieldFamilyStatus("IPv6", v6, familyProof?.running == true)
                                                ShieldDetails {
                        Text(I18n.tr("IPv4: {0}".replace("{0}", when {
                            v4?.status == FamilyHttpStatus.REACHABLE -> I18n.tr("ответ через Xray · {0} мс".replace("{0}", v4.ms.toString()))
                            familyProof?.running == true -> "проверяется"
                            v4?.issue != null -> I18n.tr(v4.issue.label)
                            else -> "не проверено или результат устарел"
                        })), style = MaterialTheme.typography.bodyMedium)
                        Text(I18n.tr("IPv6: {0}".replace("{0}", when {
                            v6?.status == FamilyHttpStatus.REACHABLE -> I18n.tr("ответ через Xray · {0} мс".replace("{0}", v6.ms.toString()))
                            familyProof?.running == true -> "проверяется"
                            v6?.issue != null -> I18n.tr(v6.issue.label)
                            else -> "не проверено или результат устарел"
                        })), style = MaterialTheme.typography.bodyMedium)
                                                    ShieldHint("Только по нажатию: два запроса к api4.ipify.org и api6.ipify.org через приватный Unix-сокет Xray. HTTP без TLS после выхода с сервера. Публичный IP не сохраняется и не показывается.")
                        if (ui.blockV6) Text(
                            I18n.tr("Настройка «Не использовать IPv6» включена. Тест через служебный Xray-сокет не проверяет IPv6-трафик других приложений."),
                            style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
                                                }
                                            }
                                            ShieldCategory.DNS -> {
                                                ShieldHint("Проверяются настройки DNS, не реальные утечки.")
                        FilledTonalButton({
                            model.inspectDns()
                        }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !dnsBusy) {
                            if (dnsBusy) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)) }
                            Text(I18n.tr(if (dnsBusy) "Проверяю…" else "Проверить настройки DNS"))
                        }
                                                if (dns != null) {
                                                    ShieldHint("Результат относится к текущим настройкам.")
                                                    if (dnsWarning) Text(I18n.tr(dnsFinding!!.label), style = MaterialTheme.typography.bodyMedium, color = Pal.Amber)
                                                }
                                                ShieldDetails {
                                                    Text(I18n.tr(ui.routeDescription), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        dnsRouteSnapshot?.let { dns ->
                            Text(I18n.tr("DNS UDP/53: {0}".replace("{0}", I18n.tr(dns.udp.label))),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (dns.udp == DnsAuditKind.DIRECT) Pal.Amber else MaterialTheme.colorScheme.onSurface)
                            Text(I18n.tr("DNS TCP/53: {0}".replace("{0}", I18n.tr(dns.tcp.label))),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (dns.tcp == DnsAuditKind.DIRECT) Pal.Amber else MaterialTheme.colorScheme.onSurface)
                            Text(I18n.tr("Адресов DNS в расчёте: {0}. Возможные ограничения — пользовательские правила direct, геобазы и приложения вне VPN.".replace("{0}", dns.resolvers.toString())),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(I18n.tr("Это снимок текущих настроек, а не маршрутов уже запущенного VPN. Фактическая передача DNS и отсутствие утечек не проверяются."),
                                style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
                        }
                        encryptedDnsSnapshot?.let { secure ->
                            Text(I18n.tr("DNS-over-TLS TCP/853: {0}".replace("{0}", I18n.tr(secure.tcp.label))),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (secure.tcp == DnsAuditKind.DIRECT) Pal.Amber else MaterialTheme.colorScheme.onSurface)
                            Text(I18n.tr("DNS-over-QUIC UDP/853: {0}".replace("{0}", I18n.tr(secure.udp.label))),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (secure.udp == DnsAuditKind.DIRECT) Pal.Amber else MaterialTheme.colorScheme.onSurface)
                            Text(I18n.tr("Оценка только для {0} выбранных IP DNS. Системный Private DNS и приложения могут использовать другие адреса.".replace("{0}", secure.resolvers.toString())),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        privateDnsSnapshot?.let { privateDns ->
                            Text(I18n.tr("Android Private DNS: {0}".replace("{0}", I18n.tr(privateDns.label))),
                                style = MaterialTheme.typography.bodyMedium)
                            Text(I18n.tr("Показана активная сеть самого VITRUM — приложение может быть исключено из VPN. Домен Private DNS не считывается в отчёт. Это не проверка маршрута других приложений."),
                                style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
                        }
                        Text(I18n.tr("DNS A/AAAA и утечки: UNKNOWN"),
                            style = MaterialTheme.typography.bodyMedium, color = Pal.Amber)
                        Text(I18n.tr("Успех HTTP подтверждает ответ внешнего узла через служебный Xray-сокет, но не маршрут других приложений, DNS-запросов или отсутствие утечек. Ошибка или таймаут остаются UNKNOWN. Для проверки DNS запустите отдельный тест в браузере, который включён в Android VPN."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                            ShieldCategory.DEVICE -> {
                                                ShieldDetails(title = "Дополнительные проверки") {
                GroupTitle(I18n.tr("Что видят другие приложения"))
                Text(I18n.tr("Проверка средствами Android: что о VPN может узнать обычное приложение. Измеряется из процесса {0}, который сам идёт мимо туннеля, поэтому это вид приложения вне VPN, например банка, исключённого из туннеля. У конкретного приложения результат может отличаться. В оценку щита не входит.".replace("{0}", BRAND)),
                    Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FilledTonalButton({ model.traces() }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = ui.ready && !ui.traceBusy, shape = RoundedCornerShape(16.dp)) {
                    if (ui.traceBusy) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)) }
                    Text(I18n.tr(if (ui.traceBusy) "Проверяю…" else if (ui.trace == null) "Проверить, что видят другие приложения" else "Проверить снова"))
                }
                ui.trace?.let { tr ->
                    val (seen, measured) = VpnTraces.summary(tr.items)
                    Text(I18n.tr("Признак VPN виден в {0} из {1} измеренных проверок.".replace("{0}", seen.toString()).replace("{1}", measured.toString())), Modifier.padding(top = 10.dp, bottom = 6.dp), style = MaterialTheme.typography.titleSmall,
                        color = if (measured == 0) Pal.Gray else if (seen > 0) Pal.Amber else Pal.Green)
                    if (tr.session != ui.since || !ui.connected) Notice(I18n.tr("Результат относится к прошлому подключению. Проверьте снова."), Pal.Amber)
                    if (seen > 0) Text(I18n.tr("Это не ошибка: система показывает приложениям, что VPN есть. {0} эти признаки не скрывает. Исключение приложения из туннеля (например банка) направляет его трафик мимо VPN, но признаки VPN остаются.".replace("{0}", BRAND)),
                        Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    tr.items.forEach { t ->
                        TraceRow(t.title, t.detail, t.state, when (t.state) { TraceState.SEEN -> "Виден"; TraceState.CLEAN -> "Не виден"; TraceState.UNKNOWN -> "Не удалось измерить" })
                    }
                }
                                                }
                                            }
                                        }
                                    } }
                                }
                            }
                            else -> ShieldHistory(ui.history, onRun = { section = 1 },
                                onCopy = { copy(ShieldAuditPolicy.report(ui.history), sensitive = false) },
                                onClear = { confirmHistoryClear = true })
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
            }
        }
    }
    strengthen?.let { acts ->
        val names = acts.map { when (it) { Act.KILL -> "Kill switch"; Act.RECONNECT -> "Переподключение при смене сети"; else -> "Шифрованный DNS (DoH)" } }
        RayDialogFrame(
            title = I18n.tr("Усилить защиту?"),
            onDismiss = { strengthen = null },
            content = {
                Text(I18n.tr("Будут включены: {0}.".replace("{0}", names.joinToString(", ") { I18n.tr(it) })), style = MaterialTheme.typography.bodyMedium)
                if (Act.DOH in acts) Text(I18n.tr("Функция новая. Запросы приложений будут разбираться внутри Xray по HTTPS. Если после включения пропадёт интернет, выключите её в «Настройки → Сеть и DNS»."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            },
            confirmButton = { TextButton({ model.strengthen(acts); strengthen = null }, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Включить")) } },
            dismissButton = { TextButton({ strengthen = null }, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Отмена")) } }
        )
    }
    if (confirmHistoryClear) {
        RayConfirmDialog(
            title = I18n.tr("Очистить историю диагностик?"),
            message = I18n.tr("История будет очищена. Уже запущенные проверки не вернут удалённые записи. Настройки защиты и VPN не изменятся."),
            confirmLabel = I18n.tr("Очистить"),
            destructive = true,
            onConfirm = {
                model.clearHistory()
                confirmHistoryClear = false
            },
            onDismiss = { confirmHistoryClear = false }
        )
    }
    confirmDirect?.let { owner ->
        RayConfirmDialog(
            title = I18n.tr("Сравнить IP вне VPN?"),
            message = I18n.tr("VITRUM выполнит HTTPS-запрос к внешней службе из собственного процесса, исключённого из Android VPN. Служба увидит ваш прямой IP. Затем приложение сравнит его с IP через Xray. Равенство или различие адресов не доказывает отсутствие утечек других приложений."),
            confirmLabel = I18n.tr("Запросить прямой IP"),
            onConfirm = { model.compareDirect(owner); confirmDirect = null },
            onDismiss = { confirmDirect = null }
        )
    }
    confirm?.let { a ->
        RayConfirmDialog(
            title = I18n.tr("Включить шифрованный DNS?"),
            message = I18n.tr("Функция новая. Запросы приложений будут разбираться внутри Xray по HTTPS. Если после включения пропадёт интернет, выключите её в «Настройки → Сеть и DNS»."),
            confirmLabel = I18n.tr("Включить"),
            onConfirm = { model.strengthen(listOf(a)); confirm = null },
            onDismiss = { confirm = null }
        )
    }
}

/** Строка результата проверки: значок и цвет по состоянию, справа короткая пометка. */
@Composable
private fun TraceRow(title: String, detail: String, state: TraceState, word: String) {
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
private fun Notice(text: String, color: Color) = Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = 0.12f)).padding(12.dp),
    verticalAlignment = Alignment.Top) {
    Icon(RayIcons.Alert, null, Modifier.size(18.dp), tint = color); Spacer(Modifier.width(10.dp))
    Text(I18n.tr(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun ShieldHint(value: String) {
    Text(I18n.tr(value), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun shieldColor(state: St): Color = when (state) {
    St.OK -> Pal.Green
    St.BAD -> Pal.Red
    St.WARN -> Pal.Amber
    St.UNKNOWN, St.INFO -> Pal.Gray
}

@Composable
private fun ShieldMark(state: St, modifier: Modifier = Modifier) {
    Icon(when (state) {
        St.OK -> RayIcons.Check
        St.BAD -> RayIcons.Close
        St.WARN -> RayIcons.Alert
        St.UNKNOWN -> RayIcons.Help
        St.INFO -> RayIcons.Info
    }, null, modifier.size(20.dp), tint = shieldColor(state))
}

@Composable
private fun ShieldDetails(title: String = "Технические детали", content: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    TextButton({ expanded = !expanded }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(I18n.tr(if (expanded) "Скрыть подробности" else title))
    }
    if (expanded) Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
private fun ShieldRunButton(ui: ShieldUiState, run: () -> Unit) {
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
private fun ShieldCategoryCard(title: String, status: String, state: St, expanded: Boolean, toggle: () -> Unit,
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
                    Text(I18n.tr(status), style = MaterialTheme.typography.bodySmall, color = shieldColor(state))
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
private fun ShieldCheckRow(ch: Check, apply: (Act) -> Unit, battery: () -> Unit) {
    key(ch.key) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            ShieldMark(ch.st, Modifier.padding(top = 2.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(I18n.tr(ch.title), style = MaterialTheme.typography.titleSmall)
                Text(I18n.tr(ShieldPresentation.statusLabel(ch.st)), style = MaterialTheme.typography.labelMedium,
                    color = shieldColor(ch.st))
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
private fun ShieldOverview(ui: ShieldUiState, dns: DnsInspection?, onRun: () -> Unit, onOpen: (ShieldCategory) -> Unit,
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
                Text(I18n.tr(if (state == St.OK) "Проверенные пункты в порядке" else ShieldPresentation.statusLabel(state)), style = MaterialTheme.typography.headlineSmall, color = shieldColor(state))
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

@Composable
private fun ShieldHistory(history: List<ShieldAuditEntry>, onRun: () -> Unit, onCopy: () -> Unit, onClear: () -> Unit) {
    ShieldHint("Последние 12 результатов за текущий запуск приложения. Без IP и ссылок серверов.")
    if (history.isEmpty()) {
        RayEmptyState("История диагностик", "Запустите проверку, чтобы увидеть первый результат.", Modifier,
            actionLabel = "Проверки", onAction = onRun)
        return
    }
    var kind by rememberSaveable { mutableStateOf<ShieldAuditKind?>(null) }
    var menu by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ menu = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text(I18n.tr(kind?.label ?: "Все результаты"))
        }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text(I18n.tr("Все результаты")) }, onClick = { kind = null; menu = false })
            ShieldAuditKind.entries.forEach { value ->
                DropdownMenuItem(text = { Text(I18n.tr(value.label)) }, onClick = { kind = value; menu = false })
            }
        }
    }
    val fmt = remember { java.text.SimpleDateFormat("dd.MM HH:mm:ss", java.util.Locale.getDefault()) }
    val rows = ShieldDashboardPolicy.history(history, kind)
    if (rows.isEmpty()) ShieldHint("Нет результатов")
    rows.forEach { row ->
        val entry = row.entry
        key(entry.atMs, entry.kind, row.index) {
            val previous = row.previous
            Panel {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(I18n.tr(entry.kind.label), style = MaterialTheme.typography.titleMedium)
                    Text(fmt.format(java.util.Date(entry.atMs)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ShieldHint(ShieldAuditPolicy.summary(entry))
                    previous?.let { old ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(I18n.tr("Предыдущий результат") + " · " + fmt.format(java.util.Date(old.atMs)),
                            style = MaterialTheme.typography.labelMedium)
                        ShieldHint(ShieldAuditPolicy.summary(old))
                        Text(I18n.tr("Текущий результат"), style = MaterialTheme.typography.labelMedium)
                        ShieldHint(ShieldAuditPolicy.summary(entry))
                        val changes = ShieldAuditPolicy.diff(old, entry)
                        ShieldHint(if (changes.isEmpty()) "С прошлой проверки категории результатов не изменились."
                            else I18n.tr("Изменения с прошлой проверки: {0}").replace("{0}", changes.joinToString("; ") { I18n.tr(it) }))
                    }
                    ShieldDetails { ShieldHint(ShieldAuditPolicy.report(listOf(entry))) }
                }
            }
        }
    }
    if (kind != null) ShieldHint("Копирование и очистка относятся ко всей истории.")
    AdaptiveActionPair(
        first = { FilledTonalButton(onCopy, it.heightIn(min = 48.dp)) { Text(I18n.tr("Скопировать отчёт")) } },
        second = { TextButton(onClear, it.heightIn(min = 48.dp)) { Text(I18n.tr("Очистить"), color = MaterialTheme.colorScheme.error) } }
    )
}

@Composable
private fun ShieldFamilyStatus(label: String, result: FamilyHttpResult?, running: Boolean) {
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
        Text(I18n.tr(description), style = MaterialTheme.typography.bodySmall, color = shieldColor(state))
    }
}
