@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package app.rayclient

import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.alpha
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun MainActivity.RoutingTab(embedded: Boolean = false) {
    val model = routingViewModel
    val ui by model.state.collectAsStateWithLifecycle()
    val editing by model.editing.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableIntStateOf(0) }
    var advancedOpen by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    fun toggleAdvanced(id: String) {
        advancedOpen = ArrayList(advancedOpen).apply {
            if (!remove(id)) add(id)
        }
    }
    val sectionScroll = rememberLazyListState()
    val scrollScope = rememberCoroutineScope()
    val appsEditing by model.appsEditing.collectAsStateWithLifecycle()
    var routePreview by remember { mutableStateOf(false) }
    var routeQuery by remember { mutableStateOf("") }
    var routeCandidate by remember { mutableStateOf<String?>(null) }
    var routeTarget by remember { mutableStateOf("") }
    var routePort by remember { mutableStateOf("") }
    var routeProtocol by remember { mutableStateOf("tcp") }
    var routeResult by remember(ui) { mutableStateOf<RouteExplanation?>(null) }
    var routeApps by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var routeAppsFailed by remember { mutableStateOf(false) }
    var routeShowPackages by remember { mutableStateOf(false) }
    val routeIcons = remember(packageManager, routePreview) { RoutingAppIconCache(packageManager) }
    DisposableEffect(routeIcons) { onDispose { routeIcons.close() } }
    LaunchedEffect(routePreview) {
        if (routePreview) {
            try { routeApps = loadRoutingApps(packageManager) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { routeAppsFailed = true }
        }
    }
    val openRoutePreview: () -> Unit = {
        routeQuery = ""
        routeCandidate = null
        routeTarget = ""
        routePort = ""
        routeProtocol = "tcp"
        routeResult = null
        routeApps = null
        routeAppsFailed = false
        routeShowPackages = false
        routePreview = true
    }
    var askDefault by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var profDialog by remember { mutableStateOf<Pair<String, String>?>(null) }
    var confirmProfDel by remember { mutableStateOf<RoutingProfileLabel?>(null) }
    var deleteRule by remember { mutableStateOf<RuleTarget?>(null) }
    var bankPlan by remember { mutableStateOf<BankConfirmation?>(null) }
    val editable = ui.editable
    val ruleAuditState = remember(ui.rules, section, editable) { mutableStateOf(RuleConflictAudit.Result(emptyList(), false)) }
    LaunchedEffect(ui.rules, section, editable) {
        if (section == 0 && editable)
            ruleAuditState.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { RuleConflictAudit.inspect(ui.rules) }
    }
    val ruleAudit by ruleAuditState
    val overlaps = remember(ruleAudit) { ruleAudit.conflicts.associateBy { it.later } }
    DisposableEffect(model) { onDispose { model.closeRule() } }
    val kinds = listOf("Домены", "IP", "Порты"); val acts = listOf("Через VPN", "Напрямую", "Блокировать")
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        if (!embedded) RayScreenHeader("Маршрутизация", Modifier.padding(top = 12.dp))
        Segmented(listOf("Правила", "Программы", "Дополнительно").map(I18n::tr), section) { section = it }
        if (section == 0) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = sectionScroll) {
        item(key = "routing-profile-summary", contentType = "profile") {
        Column {
        GroupTitle("Профиль")
        Panel {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                var profileMenu by remember { mutableStateOf(false) }
                val subscriptionProfile = ui.hasSubscriptionProfile
                val profileTitle = if (ui.profile == "sub") "Из подписки" else
                    ui.profiles.firstOrNull { it.id == ui.profile }?.name ?: "Профиль"
                Box(Modifier.fillMaxWidth()) {
                    OutlinedButton({ profileMenu = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text(if (ui.profile == "sub") I18n.tr(profileTitle) else profileTitle, Modifier.weight(1f))
                        Icon(RayIcons.Chevron, null, Modifier.size(16.dp).rotate(90f))
                    }
                    DropdownMenu(profileMenu, { profileMenu = false }) {
                        ui.profiles.forEach { profile ->
                            DropdownMenuItem(
                                text = { Text(profile.name) },
                                onClick = { model.activate(profile.id); profileMenu = false },
                                trailingIcon = if (ui.profile == profile.id) ({ Icon(RayIcons.Check, null) }) else null
                            )
                        }
                        if (subscriptionProfile) DropdownMenuItem(
                            text = { Text(I18n.tr("Из подписки")) },
                            onClick = { model.activate("sub"); profileMenu = false },
                            trailingIcon = if (ui.profile == "sub") ({ Icon(RayIcons.Check, null) }) else null
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ profDialog = ui.profile to "new" }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Icon(RayIcons.Plus, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(I18n.tr("Новый профиль"))
                }
                if (editable) {
                    var actions by remember { mutableStateOf(false) }
                    Box {
                        IconButton({ actions = true }) { Icon(RayIcons.More, I18n.tr("Действия с профилем")) }
                        DropdownMenu(actions, { actions = false }) {
                            DropdownMenuItem({ Text(I18n.tr("Переименовать")) }, { actions = false; profDialog = ui.profile to "rename" })
                            DropdownMenuItem({ Text(I18n.tr("Копия")) }, { actions = false; profDialog = ui.profile to "copy" })
                            DropdownMenuItem({ Text(I18n.tr("Удалить"), color = Pal.Red) }, { actions = false; confirmProfDel = RoutingProfileLabel(ui.profile, ui.profileName) }, enabled = ui.profiles.size > 1)
                        }
                    }
                }
                }
                if (!editable) {
                    Text(I18n.tr("Правила (${ui.rules.size}) взяты из подписки и обновляются вместе с ней. Редактировать их нельзя: сделайте копию."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton({ profDialog = ui.profile to "copy" }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Сделать копию для редактирования")) }
                }
            }
        }
        val flow = remember(ui.rules, ui.presets, ui.exceptRu, ui.useWhitelist,
            ui.appMode, ui.apps, ui.defaultAction) { RoutingFlowPolicy.summarize(ui.rules, ui.presets,
            ui.exceptRu, ui.useWhitelist, ui.appMode, ui.apps, ui.defaultAction) }
        val direct = flow.direct + flow.otherDirect
        if (direct > 0 || ui.appMode != 0 || ui.defaultAction == 1) Panel(Modifier.padding(top = 10.dp)) {
            Column(Modifier.padding(14.dp)) {
                Text(I18n.tr("Часть соединений может идти мимо VPN"), color = Pal.Amber,
                    style = MaterialTheme.typography.titleSmall)
                Text(I18n.tr("Так работают выбранные исключения, профили и правила напрямую. Это настройка маршрута, не результат проверки трафика."),
                    Modifier.padding(top = 5.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        RoutingFlowPanel(flow, onApps = { section = 1 },
            onRules = { scrollScope.launch { sectionScroll.animateScrollToItem(1) } },
            onExtras = { section = 2 }, onPreview = openRoutePreview)
        }
        }
        item(key = "routing-rules-heading", contentType = "heading") {
        Column {
        if (editable) {
        GroupTitle("Правила", "Проверяются сверху вниз: первое подходящее включённое правило определяет маршрут. Перемещайте важные правила выше." + "\n\n" + "Правило открывается по нажатию. Выключенное правило не применяется, но остаётся в списке. Проверка идёт по порядку, сверху вниз, и действует первое подходящее; порядок меняется в меню правила. Примеры. Домены: example.com, geosite:xx. IP: адрес, подсеть, geoip:ru, geoip:private. Порты: 443, 6881-6889. Несколько значений разделяйте запятыми.")
        if (ruleAudit.conflicts.isNotEmpty()) Text(I18n.tr("Найдены пересечения правил с разными действиями. Более раннее правило имеет приоритет; это не проверка фактического трафика."),
            Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
        if (ruleAudit.limited) Text(I18n.tr("Анализ пересечений ограничен: до 256 правил, 64 значений на правило и 100 000 сравнений."),
            Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else GroupTitle("Правила")
        }
        }
        if (editable) {
        item(key = "routing-rule-add", contentType = "rule-add") {
            RoutingRuleSegment(first = true, last = ui.rules.isEmpty()) {
                TextButton({ model.openRule(RuleTarget(ui.profile, -1, null)) }, Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp)) { Icon(RayIcons.Plus, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(I18n.tr("Новое правило")) }
                if (ui.rules.isEmpty()) Text(I18n.tr("Правил нет"), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        itemsIndexed(ui.rules, key = { index, _ -> "routing-rule:${ui.profile}:$index" }, contentType = { _, _ -> "editable-rule" }) { i, r ->
            RoutingRuleSegment(first = false, last = i == ui.rules.lastIndex) {
                key(RoutingRuleIdentity(r)) {
                    var actions by remember { mutableStateOf(false) }
                    val target = RuleTarget(ui.profile, i, r)
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text((i + 1).toString(), Modifier.widthIn(min = 24.dp), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Button) { model.openRule(target) }.padding(vertical = 4.dp, horizontal = 4.dp)) {
                            Text(r.value, maxLines = if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f) Int.MAX_VALUE else 3,
                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(I18n.tr(kinds[r.kind]), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(I18n.tr(acts[r.action]), style = MaterialTheme.typography.bodySmall, color = when (r.action) { 0 -> MaterialTheme.colorScheme.primary; 1 -> Pal.Amber; else -> Pal.Red })
                                if (!r.enabled) Text(I18n.tr("выкл"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            overlaps[i]?.let { conflict ->
                                Text(I18n.tr("Пересечение с правилом №${conflict.earlier + 1}"), style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
                            }
                        }
                        Box {
                            IconButton({ actions = true }) { Icon(RayIcons.More, I18n.tr("Действия с правилом")) }
                            DropdownMenu(actions, { actions = false }) {
                                DropdownMenuItem({ Text(I18n.tr(if (r.enabled) "Выключить" else "Включить")) }, { actions = false; model.toggle(target, !r.enabled) })
                                DropdownMenuItem({ Text(I18n.tr("Переместить правило выше")) }, { actions = false; model.move(target, -1) }, enabled = i > 0)
                                DropdownMenuItem({ Text(I18n.tr("Переместить правило ниже")) }, { actions = false; model.move(target, 1) }, enabled = i < ui.rules.lastIndex)
                                DropdownMenuItem({ Text(I18n.tr("Удалить"), color = Pal.Red) }, { actions = false; deleteRule = target })
                            }
                        }
                    }
                    if (i < ui.rules.lastIndex) HorizontalDivider(Modifier.padding(start = 36.dp), color = Tone.divider)
                }
            }
        }
        item(key = "routing-rule-default", contentType = "default") {
        Column {
        GroupTitle("Прочий трафик", "Что делать с трафиком, который не подошёл ни под одно правило. По умолчанию он идёт через VPN. «Напрямую»: через VPN идёт только то, что вы выбрали правилами, остальное с вашим обычным IP. «Блокировать»: остальное не пройдёт совсем.")
        Panel { Column(Modifier.padding(16.dp)) { Segmented(acts, ui.defaultAction) { if (it == 0) model.defaultAction(ui.profile, 0) else if (it != ui.defaultAction) askDefault = ui.profile to it } } }
        }
        }
        } else {
            if (ui.rules.isEmpty()) item(key = "routing-rule-empty", contentType = "empty") {
                Panel { Text(I18n.tr("Правил нет"), Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            itemsIndexed(ui.rules, key = { index, _ -> "routing-rule:${ui.profile}:$index" }, contentType = { _, _ -> "readonly-rule" }) { index, rule ->
                RoutingRuleSegment(first = index == 0, last = index == ui.rules.lastIndex) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text((index + 1).toString(), Modifier.widthIn(min = 28.dp), style = MaterialTheme.typography.labelMedium)
                        Column(Modifier.weight(1f)) {
                            Text(rule.value, style = MaterialTheme.typography.bodyMedium)
                            Text(I18n.tr(kinds[rule.kind]) + " · " + I18n.tr(acts[rule.action]) + if (rule.enabled) "" else " · " + I18n.tr("выкл"),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (index < ui.rules.lastIndex) HorizontalDivider(color = Tone.divider)
                }
            }
        }
        item(key = "routing-rule-footer", contentType = "footer") {
            Column {
                Text(I18n.tr("Изменения применяются при следующем подключении."), Modifier.padding(start = 6.dp, top = 10.dp, bottom = 24.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(LocalTabBottom.current))
            }
        }
        }
        } else key(section) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
        when (section) {
        1 -> {
        GroupTitle("Режим маршрутизации")
        Panel {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Segmented(listOf("Все", "Только выбранные", "Кроме выбранных").map(I18n::tr), ui.appMode) { model.appMode(it) }
                Text(I18n.tr(listOf("Приложения не исключаются из Android VPN. Маршрут определяется правилами.", "В VPN попадают только выбранные приложения, остальные идут мимо него.", "Выбранные программы идут мимо VPN, всё остальное через него.")[ui.appMode]),
                    Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (ui.appMode != 0) Button({ model.openApps() }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(I18n.tr("Выбрать программы (${ui.apps.size})"), textAlign = TextAlign.Center)
                }
            }
        }
        GroupTitle("Инструменты")
        Panel {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(openRoutePreview, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Icon(RayIcons.Route, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(I18n.tr("Проверить маршрут приложения"), textAlign = TextAlign.Center)
                }
                FilledTonalButton({
                    // установленные программы определяем так же, как в списке «Выбрать программы»: по значкам запуска
                    val installed = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL)
                        .map { it.activityInfo.packageName }.toSet()
                    bankPlan = model.bankPlan(installed)
                }, Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 48.dp)) { Text(I18n.tr("Банки и госуслуги мимо VPN")) }
            }
        }
        }
        else -> {
        if (editable) {
        GroupTitle("Режим для РФ", "Российские сайты и сервисы открываются напрямую, без VPN: так они работают быстрее и не видят IP сервера. Всё остальное идёт через VPN. Правило работает по адресам и доменам (.ru, .su, .рф и известные российские сервисы).")
        Panel { SwitchRow("Все, кроме РФ", "Российские сайты и сервисы (.ru, Яндекс, VK, банки, госуслуги, российские IP) идут напрямую, всё остальное через VPN.", ui.exceptRu) { model.flag(RoutingFlag.EXCEPT_RU, it) } }
        }
        if (editable) {
        GroupTitle("Белый список", "Список адресов, которые на мобильном интернете в России открываются даже при ограничениях. Включённый список пускает эти адреса напрямую, а не через VPN. Список подтягивается с GitHub раз в сутки.")
        Panel { SwitchRow("Белый список мобильного интернета", "Эти домены идут напрямую. Список обновляется сам раз в сутки.", ui.useWhitelist) { model.flag(RoutingFlag.WHITELIST, it) } }
        }
        GroupTitle("Дополнительные параметры")
        RoutingAdvancedSection("Фильтры и сеть", I18n.tr("Включено: ${listOf(ui.blockAds, ui.bypassLan, ui.sniff, ui.blockV6).count { it }}/4") +
            " · " + I18n.tr("Обход локальной сети") + ": " + I18n.tr(if (ui.bypassLan) "Включено" else "Выключено"), "filters" in advancedOpen,
            onToggle = { toggleAdvanced("filters") }, help = "Это общие настройки для всех профилей маршрутизации.") {
            Column(Modifier.fillMaxWidth()) {
                SwitchRow("Блокировать рекламу", "Домены рекламы и трекеров из списка geosite:category-ads-all блокируются. Работает по доменам: рекламу в самом приложении, которое ходит на тот же домен, что и нужный сервис, не отличить. Если что-то сломалось, выключите. Свои правила выше этого фильтра сильнее.", ui.blockAds) { model.flag(RoutingFlag.ADS, it) }
                Divider()
                SwitchRow("Обход локальной сети", "Адреса домашней сети (192.168.x.x, 10.x.x.x и подобные) идут напрямую: принтер, телевизор, роутер доступны. Если выключить, такие адреса уйдут на сервер и локальные устройства перестанут открываться.", ui.bypassLan) { model.flag(RoutingFlag.LAN, it) }
                Divider()
                SwitchRow("Определять адрес назначения", "По первым байтам соединения (http, tls, quic) определяется сайт, чтобы работали правила по доменам, например «Все, кроме РФ». Если выключить, правила по доменам будут срабатывать только для запросов, которые приложение прислало по имени, и часть сайтов пойдёт не так, как задано.", ui.sniff) { model.flag(RoutingFlag.SNIFF, it) }
                Divider()
                SwitchRow("Не использовать IPv6", "Xray запрашивает IPv4 вместо IPv6 и блокирует прямые IPv6-адреса внутри своей маршрутизации. Android VPN по-прежнему содержит маршрут ::/0. Отсутствие утечек требует отдельной проверки устройства.", ui.blockV6) { model.flag(RoutingFlag.IPV6, it) }
            }
        }
        if (editable) Column {
        RoutingAdvancedSection("Игры мимо VPN", I18n.tr("Выбрано сервисов: ${PRESETS.count { it.id in ui.presets }}"), "games" in advancedOpen,
            onToggle = { toggleAdvanced("games") }, help = null) {
            Column(Modifier.fillMaxWidth()) {
                PRESETS.forEachIndexed { i, p ->
                    SwitchRow(p.title, p.desc, p.id in ui.presets) { on -> model.preset(p.id, on)
                        if (on && p.asns.isNotEmpty()) Thread { val e = AsnPrefixes.refresh(this@RoutingTab, AppState.presets.toSet(), force = false); if (e != null) AppState.message = I18n.tr("Не удалось скачать подсети: $e") }.start() }
                    if (i < PRESETS.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.fillMaxWidth()) {
                val ctx = this@RoutingTab
                val v = AsnUi.version
                val withAsn = PRESETS.filter { it.asns.isNotEmpty() }
                val enabled = withAsn.filter { it.id in ui.presets }
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(I18n.tr("Подсети игровых серверов"), style = MaterialTheme.typography.titleSmall)
                    Text(I18n.tr("У матчей нет доменов: они идут по UDP на IP-адреса. Для Steam, Riot и Battle.net приложение скачивает подсети компаний (RIPEstat, без вшитых данных) и пускает их напрямую. Обновляется раз в сутки."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (enabled.isEmpty()) Text(I18n.tr("Включите Steam, Riot или Battle.net выше."), style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
                    else {
                        val parts = remember(v, enabled.map { it.id }) { enabled.joinToString(" · ") { p -> "${p.title}: ${AsnPrefixes.count(ctx, p.id)}" } }
                        val at = remember(v) { AsnPrefixes.newest(ctx) }
                        Text(parts, style = MaterialTheme.typography.bodySmall)
                        Text(I18n.tr(if (at == 0L) "Подсети ещё не скачаны" else "Обновлено " + java.text.SimpleDateFormat("d MMM, HH:mm", I18n.locale).format(java.util.Date(at))), style = MaterialTheme.typography.labelSmall, color = if (at == 0L) Pal.Amber else MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton({
                            AppState.asnBusy = true
                            Thread { val e = AsnPrefixes.refresh(ctx, AppState.presets.toSet(), force = true); AppState.asnBusy = false
                                AppState.message = I18n.tr(if (e == null) "Подсети обновлены. Применятся при следующем подключении" else "Не удалось скачать подсети: $e") }.start()
                        }, enabled = !AppState.asnBusy, contentPadding = PaddingValues(0.dp), modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr(if (AppState.asnBusy) "Скачиваю…" else "Обновить подсети")) }
                    }
                }
            }
        }
        RoutingAdvancedSection("Базы для России", I18n.tr(when {
                AppState.ruGeoBusy -> "Скачиваю и проверяю…"
                GeoData.attempt?.reason != null -> "Кандидат не установлен. Рабочая база сохранена."
                AppState.ruGeo -> "Включено"
                else -> "Выключено"
            }), "geo" in advancedOpen,
            onToggle = { toggleAdvanced("geo") }, help = "Свежий geoip.dat проекта runetfreedom (≈18 МБ). В нём есть метка «белых» IP мобильных сетей и более точные российские адреса. Файл проверяется по контрольной сумме из релиза и пробным запуском Xray; если он не подойдёт, останется встроенная база.") {
            Column(Modifier.fillMaxWidth()) {
                val ctx = this@RoutingTab
                var askGeo by remember { mutableStateOf(false) }
                SwitchRow("Свежая база IP для России", if (AppState.ruGeoBusy) "Скачиваю и проверяю…" else if (AppState.ruGeo && AppState.ruGeoAt > 0) "Включена. Обновлено " + java.text.SimpleDateFormat("d MMM, HH:mm", I18n.locale).format(java.util.Date(AppState.ruGeoAt)) + ". Обновляется раз в сутки по Wi-Fi." else "Выключена: используется встроенная база Xray.", AppState.ruGeo) { on ->
                    if (on) askGeo = true else { AppState.ruGeo = false; AppState.save() } }
                if (AppState.ruGeo) {
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    Row(Modifier.padding(horizontal = 8.dp)) {
                        TextButton({ GeoData.update(ctx) }, enabled = !AppState.ruGeoBusy, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Обновить сейчас")) }
                        TextButton({ AppState.ruGeo = false; GeoData.delete(ctx); AppState.save() }, enabled = !AppState.ruGeoBusy, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Удалить файл")) }
                    }
                }
                GeoData.attempt?.let { attempt ->
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val stage = when (attempt.stage) {
                            GeoData.Stage.DOWNLOAD -> I18n.tr("Загрузка базы")
                            GeoData.Stage.CONTENT -> I18n.tr("Проверка содержимого")
                            GeoData.Stage.XRAY -> I18n.tr("Проверка Xray")
                            GeoData.Stage.PUBLISH -> I18n.tr("Установка базы")
                            GeoData.Stage.DONE -> I18n.tr("Базы для России обновлены")
                        }
                        Text(stage, style = MaterialTheme.typography.titleSmall)
                        attempt.reason?.let { reason ->
                            val title = reason.substringBefore(": ")
                            val detail = reason.substringAfter(": ", "")
                            Text(I18n.tr(title) + if (detail.isEmpty()) "" else ": " + detail,
                                color = Pal.Amber, style = MaterialTheme.typography.bodyMedium)
                            Text(I18n.tr("Кандидат не установлен. Рабочая база сохранена."),
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(attempt.at)), style = MaterialTheme.typography.labelSmall)
                        attempt.digest?.let { Text("SHA-256: " + it, style = MaterialTheme.typography.labelSmall) }
                    }
                }
                if (askGeo) RayConfirmDialog(
                    title = I18n.tr("Скачать базу IP для России?"),
                    message = I18n.tr("Будет скачано около 18 МБ с github.com. Если вы на мобильном интернете, это расходует трафик. Применится при следующем подключении."),
                    confirmLabel = I18n.tr("Скачать"),
                    onConfirm = { askGeo = false; GeoData.update(ctx, enableAfter = true) },
                    onDismiss = { askGeo = false }
                )
            }
        }
        if (ui.hasAuto) {
        RoutingAdvancedSection("Стратегия балансировщика", I18n.tr(listOf("Как в панели", "Случайный", "По очереди", "Быстрый").getOrElse(ui.balancerStrategy) { "—" }), "balancer" in advancedOpen,
            onToggle = { toggleAdvanced("balancer") }, help = "Только для авто-серверов (JSON-подписки): как Xray выбирает сервер из группы. «Как в панели» оставляет настройку панели. «Быстрый» выбирает по задержке и работает, только если панель передала проверку серверов; иначе остаётся настройка панели. Применится при следующем подключении.") {
            Column(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) { Segmented(listOf("Как в панели", "Случайный", "По очереди", "Быстрый").map(I18n::tr), ui.balancerStrategy) { model.balancerStrategy(it) } } }
        }
        }
        RoutingAdvancedSection("Стратегия доменов", listOf("AsIs", "IPIfNonMatch", "IPOnDemand").getOrElse(ui.domainStrategy) { "—" }, "domain" in advancedOpen,
            onToggle = { toggleAdvanced("domain") }, help = "Как Xray выбирает маршрут, когда адрес записан доменом. AsIs: по имени, без запроса IP (быстрее). IPIfNonMatch: если по имени правило не нашлось, узнаёт IP и сверяет с правилами по IP (рекомендуется). IPOnDemand: всегда узнаёт IP.") {
            Column(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) { Segmented(listOf("AsIs", "IPIfNonMatch", "IPOnDemand"), ui.domainStrategy) { model.domainStrategy(it) } } }
        }
        }
        }
        }
        Text(I18n.tr("Изменения применяются при следующем подключении."), Modifier.padding(start = 6.dp, top = 10.dp, bottom = 24.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(LocalTabBottom.current))
        }
        }
    }
    profDialog?.let { (profile, mode) ->
        var nm by remember { mutableStateOf(if (mode == "rename") ui.profileName else if (mode == "copy") ui.profileName + " (" + I18n.tr("Копия") + ")" else "") }
        RayDialogFrame(
            title = I18n.tr(when (mode) { "rename" -> "Переименовать профиль"; "copy" -> "Копия профиля"; else -> "Новый профиль" }),
            onDismiss = { profDialog = null },
            content = {
                OutlinedTextField(nm, { nm = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(I18n.tr("Название")) })
            },
            confirmButton = { TextButton({
                val n = nm.trim().ifBlank { I18n.tr("Профиль") }
                model.profileAction(profile, mode, n)
                profDialog = null
            }, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Готово")) } },
            dismissButton = { TextButton({ profDialog = null }, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Отмена")) } }
        )
    }
    deleteRule?.let { target ->
        RayConfirmDialog(
            title = I18n.tr("Удалить правило?"),
            message = I18n.tr("Правило:") + " " + target.original?.value.orEmpty() + ". " + I18n.tr("Это действие нельзя отменить."),
            confirmLabel = I18n.tr("Удалить"),
            destructive = true,
            onConfirm = { model.delete(target); deleteRule = null },
            onDismiss = { deleteRule = null }
        )
    }
    confirmProfDel?.let { profile ->
        RayConfirmDialog(
            title = I18n.tr("Удалить профиль?"),
            message = I18n.tr("«${profile.name}» будет удалён вместе с правилами."),
            confirmLabel = I18n.tr("Удалить"),
            destructive = true,
            onConfirm = { model.deleteProfile(profile.id); confirmProfDel = null },
            onDismiss = { confirmProfDel = null }
        )
    }
    if (routePreview) RoutingAppsFrame(
        title = "Маршрут приложения · по настройкам",
        onDismiss = { routePreview = false },
        actions = { TextButton({ routePreview = false }, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Закрыть")) } }
    ) {
        Text(I18n.tr("Прогноз по настройкам: Android TUN + порядок правил Xray. Не измерение реального трафика."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val pkg = routeCandidate
        if (pkg == null) {
            OutlinedTextField(routeQuery, { routeQuery = it }, Modifier.fillMaxWidth(), singleLine = true,
                leadingIcon = { Icon(RayIcons.Search, null) }, label = { Text(I18n.tr("Найти приложение")) })
            FilterChip(routeShowPackages, { routeShowPackages = !routeShowPackages },
                label = { Text(I18n.tr("Имена пакетов")) })
            val filtered = remember(routeApps, routeQuery) {
                RoutingAppListPolicy.visible(routeApps.orEmpty(), routeQuery)
            }
            val duplicateNames = remember(routeApps) { RoutingAppListPolicy.duplicateNames(routeApps.orEmpty()) }
            when {
                routeAppsFailed -> Text(I18n.tr("Не удалось загрузить список программ"), color = MaterialTheme.colorScheme.error)
                routeApps == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                filtered.isEmpty() -> Text(I18n.tr("Подходящие приложения не найдены."), style = MaterialTheme.typography.bodyMedium)
                else -> LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    items(filtered, key = { it.second }) { (label, packageId) ->
                        RoutingAppRow(label, packageId, routeIcons,
                            RoutingAppListPolicy.showPackage(label, packageId, duplicateNames, routeQuery, routeShowPackages),
                            onClick = {
                                routeCandidate = packageId
                                routeResult = null
                            })
                    }
                }
            }
        } else {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val label = routeApps?.firstOrNull { it.second == pkg }?.first ?: pkg
                RoutingAppRow(label, pkg, routeIcons, showPackage = true, onClick = {
                    routeCandidate = null
                    routeResult = null
                })
                TextButton({ routeCandidate = null; routeResult = null }, Modifier.heightIn(min = 48.dp)) {
                    Text(I18n.tr("Изменить приложение"))
                }
                OutlinedTextField(routeTarget, { routeTarget = it; routeResult = null },
                    Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(I18n.tr("Домен или IP-адрес")) },
                    placeholder = { Text(I18n.tr("example.org или 203.0.113.5")) })
                OutlinedTextField(routePort, { routePort = it.filter(Char::isDigit).take(5); routeResult = null },
                    Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(I18n.tr("Порт (необязательно)")) })
                Segmented(listOf("TCP", "UDP"), if (routeProtocol == "tcp") 0 else 1) {
                    routeProtocol = if (it == 0) "tcp" else "udp"
                    routeResult = null
                }
                val validPort = routePort.isBlank() || routePort.toIntOrNull()?.let { it in 1..65535 } == true
                if (!validPort) Text(I18n.tr("Порт вне диапазона 1–65535."), color = Pal.Red, style = MaterialTheme.typography.bodySmall)
                FilledTonalButton({
                    routeResult = model.explain(pkg, routeTarget, routePort.toIntOrNull(), routeProtocol)
                }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = routeTarget.isNotBlank() && validPort) {
                    Text(I18n.tr("Проверить маршрут"))
                }
                routeResult?.let { result -> RouteExplanationFlow(result) }
                Text(I18n.tr("DNS IPv4: UNKNOWN · DNS IPv6: UNKNOWN · реальный трафик: UNKNOWN"),
                    style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
                Text(I18n.tr("Геобазы, DNS-разрешение, sniffing, правила на сервере и фактическая сеть не проверены. Результат только по текущим сохранённым настройкам; при активном VPN изменения могут ещё не примениться."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)

            }
        }
    }
    appsEditing?.takeIf { it.entry == AppsPickerEntry.ROUTING }?.let { AppPicker(it, model::toggleApp, model::saveApps, model::closeApps) }
    bankPlan?.let { confirmation ->
        val plan = confirmation.plan
        RayDialogFrame(
            title = I18n.tr("Банки и госуслуги мимо VPN?"),
            onDismiss = { bankPlan = null },
            content = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(I18n.tr("Напрямую, без VPN пойдут: ${BankApps.names(plan.found).joinToString(", ") { I18n.tr(it) }}. Банк или сервис увидит ваш настоящий IP."), style = MaterialTheme.typography.bodyMedium)
                    Text(I18n.tr("Признаки VPN на самом телефоне (интерфейс tun, сеть VPN в списке сетей) могут остаться видны этим приложениям. «Щит → Что видят другие приложения» покажет, что именно видно."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (plan.flipsMeaning) Text(I18n.tr("Сейчас режим «Только выбранные»: ваши программы (${confirmation.apps.size}) идут через VPN. После переключения на «Кроме выбранных» они тоже пойдут мимо VPN."),
                        style = MaterialTheme.typography.bodyMedium, color = Pal.Amber)
                    Text(I18n.tr("Список составлен вручную и может устареть. Изменения применятся при следующем подключении."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton({
                model.applyBank(confirmation); bankPlan = null
            }, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Добавить")) } },
            dismissButton = { TextButton({ bankPlan = null }, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Отмена")) } }
        )
    }
    editing?.let { editor ->
        val cur = editor.target.original
        val close = model::closeRule
        var kind by remember(editor.target) { mutableIntStateOf(cur?.kind ?: 0) }
        var act by remember(editor.target) { mutableIntStateOf(cur?.action ?: 1) }
        var v by remember(editor.target) { mutableStateOf(cur?.value ?: "") }
        RayDialogFrame(
            title = I18n.tr("Правило"),
            onDismiss = close,
            content = {
                Segmented(kinds.map(I18n::tr), kind) { if (!editor.checking) { kind = it; model.clearError() } }
                Segmented(acts.map(I18n::tr), act) { if (!editor.checking) act = it }
                OutlinedTextField(v, { v = it; model.clearError() }, Modifier.fillMaxWidth(), minLines = 2,
                    enabled = !editor.checking, label = { Text(I18n.tr(kinds[kind])) }, isError = editor.error.isNotEmpty(),
                    supportingText = if (editor.error.isNotEmpty()) ({ Text(I18n.tr(editor.error)) }) else null)
            },
            confirmButton = { TextButton({ model.saveRule(kind, v, act) }, enabled = !editor.checking, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(I18n.tr(if (cur != null) "Сохранить" else "Добавить"))
            } },
            dismissButton = { TextButton(close, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Отмена")) } }
        )
    }
    askDefault?.let { (profile, pick) ->
        RayConfirmDialog(
            title = I18n.tr(if (pick == 1) "Остальной трафик напрямую?" else "Блокировать остальной трафик?"),
            message = I18n.tr(if (pick == 1) "Всё, что не подошло ни под одно правило, пойдёт без VPN, с вашим настоящим IP и через вашего провайдера. Проверьте, что нужные сайты и приложения есть в правилах с действием «Через VPN». Применится при следующем подключении."
                else "Всё, что не подошло ни под одно правило, перестанет работать. Проверьте, что нужное есть в правилах. Если интернет пропал, верните «Через VPN». Применится при следующем подключении."),
            confirmLabel = I18n.tr("Включить"),
            onConfirm = { model.defaultAction(profile, pick); askDefault = null },
            onDismiss = { askDefault = null }
        )
    }
}

// ================================================================ Настройки


/** Presentation-only disclosure. Opening a group never invokes a routing action. */
@Composable
private fun RoutingAdvancedSection(title: String, summary: String, expanded: Boolean,
                                   onToggle: () -> Unit, help: String? = null,
                                   content: @Composable () -> Unit) {
    var showHelp by remember { mutableStateOf(false) }
    Panel(Modifier.padding(bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = VitrumVisualTokens.TOUCH_MIN.dp)
                .semantics { stateDescription = I18n.tr(if (expanded) "Развёрнуто" else "Свёрнуто") }
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = VitrumVisualTokens.CONTENT_PADDING.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(I18n.tr(title), style = MaterialTheme.typography.titleSmall)
                    Text(summary, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(RayIcons.Chevron, null, Modifier.size(20.dp).rotate(if (expanded) 90f else 0f),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (help != null) IconButton({ showHelp = true }, Modifier.size(48.dp)) {
                Icon(RayIcons.Info, I18n.tr("Что это?"), Modifier.size(17.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (expanded) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            content()
        }
    }
    if (showHelp && help != null) RayInfoDialog(
        title = I18n.tr(title), message = I18n.tr(help), onDismiss = { showHelp = false })
}

/** Slot keys remain unique even for duplicate values. Menu state belongs to the actual Rule reference,
 * not another equal rule occupying the same list position after a reorder or refresh. */
internal class RoutingRuleIdentity(private val rule: Rule) {
    override fun equals(other: Any?): Boolean = other is RoutingRuleIdentity && other.rule === rule
    override fun hashCode(): Int = System.identityHashCode(rule)
}

/** A continuous panel assembled from independently lazy rows. Interior rows draw only side outlines;
 * the first and last segments retain the design-system corner radii. */
@Composable
private fun RoutingRuleSegment(first: Boolean, last: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val corner = CornerSize(0.dp)
    val large = MaterialTheme.shapes.large
    val shape = large.copy(
        topStart = if (first) large.topStart else corner,
        topEnd = if (first) large.topEnd else corner,
        bottomStart = if (last) large.bottomStart else corner,
        bottomEnd = if (last) large.bottomEnd else corner
    )
    val outline = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f)
    val edge = if (first || last) Modifier.border(1.dp, outline, shape) else Modifier.drawBehind {
        val width = 1.dp.toPx()
        drawLine(outline, androidx.compose.ui.geometry.Offset(width / 2, 0f),
            androidx.compose.ui.geometry.Offset(width / 2, size.height), strokeWidth = width)
        drawLine(outline, androidx.compose.ui.geometry.Offset(size.width - width / 2, 0f),
            androidx.compose.ui.geometry.Offset(size.width - width / 2, size.height), strokeWidth = width)
    }
    Column(Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerLow).then(edge),
        content = content)
}
