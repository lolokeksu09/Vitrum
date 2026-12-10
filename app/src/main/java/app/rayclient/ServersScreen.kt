@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package app.rayclient

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.rotate
import kotlin.math.roundToInt
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.net.Uri

@Composable
internal fun MainActivity.ServersTab() {
    val model = serverCatalogViewModel
    val ui by model.state.collectAsStateWithLifecycle()
    val internetAvailable = ui.internetAvailable
    var confirmDel by remember { mutableStateOf<Sub?>(null) }
    var infoSub by remember { mutableStateOf<String?>(null) }
    val comparison by model.comparison.collectAsStateWithLifecycle()
    var showComparison by remember { mutableStateOf(false) }
    var showAtlas by rememberSaveable { mutableStateOf(false) }
    val countries = ui.countries
    val countryNow = ui.effectiveCountry
    val favList = ui.favorites
    val manual = ui.manual
    val collapsed by model.collapsedGroups.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = LocalTabBottom.current)) {
        item {
            RayScreenHeader(I18n.tr("Серверы"), Modifier.padding(top = 16.dp)) {
                IconButton(
                    { model.refreshAll() },
                    modifier = Modifier.size(48.dp).then(if (ui.subBusy > 0) Modifier.semantics {
                        contentDescription = I18n.tr("Обновление подписок…")
                    } else Modifier),
                    enabled = ui.hasSubscriptions && internetAvailable && ui.subBusy == 0
                ) {
                    if (ui.subBusy > 0) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Icon(RayIcons.Refresh, I18n.tr("Обновить подписки"))
                }
                FilledIconButton({ model.requestAdd() }, modifier = Modifier.size(48.dp)) { Icon(RayIcons.Plus, I18n.tr("Добавить")) }
            }
            OutlinedTextField(ui.filters.query, model::search, Modifier.fillMaxWidth().padding(top = 6.dp), singleLine = true,
                label = { Text(I18n.tr("Поиск по названию")) }, leadingIcon = { Icon(RayIcons.Search, null) },
                trailingIcon = { if (ui.filters.query.isNotEmpty()) IconButton({ model.search("") }) { Icon(RayIcons.Close, I18n.tr("Очистить")) } },
                shape = RoundedCornerShape(10.dp))
            if (ui.hasServers) {
                ServerAtlasLauncher(ui.geography, countryNow) { showAtlas = true }
            }
            if (!internetAvailable) {
                RayInlineNotice(
                    I18n.tr("Нет подключения к интернету. Сохранённый список доступен; обновление и замер появятся после восстановления сети."),
                    Modifier.padding(top = 10.dp), announce = true
                )
            }
            if (ui.subBusy > 0) {
                RayInlineNotice(I18n.tr("Обновление подписок…"), Modifier.padding(top = 8.dp), announce = true)
            }
            CatalogProbeNotice(model)
            if (ui.connected && !ui.routeBusy) {
                RayInlineNotice(
                    I18n.tr("Нажмите на другой сервер для переключения без отключения VPN."),
                    Modifier.padding(top = 10.dp)
                )
            }
            if (ui.routeBusy) {
                RayInlineNotice(
                    I18n.tr("Дождитесь завершения переключения или подключения, прежде чем выбирать другой сервер."),
                    Modifier.padding(top = 10.dp), announce = true
                )
            }
            Segmented(listOf("Все", "Избранное").map(I18n::tr), if (ui.filters.favoritesOnly) 1 else 0,
                Modifier.padding(top = 10.dp)) { model.showFavorites(it == 1) }
            if (ui.hasAuto || ui.filters.type != CatalogType.ALL) {
                Segmented(listOf("Все", "Обычные серверы", "Авто-серверы").map(I18n::tr), ui.filters.type.ordinal,
                    Modifier.padding(top = 6.dp)) { model.selectType(CatalogType.entries[it]) }
            }
            if (comparison.isNotEmpty()) AdaptiveActionPair(
                modifier = Modifier.padding(top = 6.dp),
                first = { FilledTonalButton({ showComparison = true }, it.heightIn(min = 48.dp)) {
                    Text(I18n.tr("Сравнение серверов") + " · " + comparison.size + "/" + CatalogComparison.LIMIT)
                } },
                second = { TextButton({ model.clearComparison() }, it.heightIn(min = 48.dp)) { Text(I18n.tr("Очистить")) } }
            )
            FlowRow(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (countries.isNotEmpty()) {
                    var countryMenu by remember { mutableStateOf(false) }
                    Box {
                        FilledTonalButton(
                            onClick = { countryMenu = true },
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(I18n.tr(if (countryNow.isEmpty()) "Все страны" else Countries.title(countryNow, I18n.locale)))
                            Icon(RayIcons.Chevron, null, Modifier.padding(start = 4.dp).size(16.dp).rotate(90f))
                        }
                        DropdownMenu(countryMenu, { countryMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(I18n.tr("Все страны")) },
                                onClick = { model.selectCountry(""); countryMenu = false },
                                modifier = Modifier.semantics { selected = countryNow.isEmpty() },
                                trailingIcon = if (countryNow.isEmpty()) ({ Icon(RayIcons.Check, null) }) else null
                            )
                            countries.forEach { (code, count) ->
                                DropdownMenuItem(
                                    text = { Text(Countries.flag(code) + " " + Countries.title(code, I18n.locale) + " · " + count) },
                                    onClick = { model.selectCountry(code); countryMenu = false },
                                    modifier = Modifier.semantics { selected = countryNow == code },
                                    trailingIcon = if (countryNow == code) ({ Icon(RayIcons.Check, null) }) else null
                                )
                            }
                        }
                    }
                }
                var sortMenu by remember { mutableStateOf(false) }
                val sortLabels = listOf("По умолчанию", "Пинг ↑", "Рейтинг")
                val sortIndex = ui.sort.ordinal
                Box {
                    FilledTonalButton(
                        onClick = { sortMenu = true },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(I18n.tr(if (sortIndex == 0) "Сортировка" else sortLabels[sortIndex]))
                        Icon(RayIcons.Chevron, null, Modifier.padding(start = 4.dp).size(16.dp).rotate(90f))
                    }
                    DropdownMenu(sortMenu, { sortMenu = false }) {
                        sortLabels.forEachIndexed { index, title ->
                            DropdownMenuItem(
                                text = { Text(I18n.tr(title)) },
                                onClick = {
                                    model.sort(CatalogSort.entries[index])
                                    sortMenu = false
                                },
                                modifier = Modifier.semantics { selected = sortIndex == index },
                                trailingIcon = if (sortIndex == index) ({ Icon(RayIcons.Check, null) }) else null
                            )
                        }
                    }
                }
                FilledTonalButton(
                    onClick = { model.pingAll() },
                    enabled = ui.hasServers && !ui.pingBusy && internetAvailable,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    if (ui.pingBusy) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(I18n.tr("Замерить"))
                }
            }
        }
        if (ui.hasServers && CatalogGroupPolicy.filtered(ui.filters) && !ui.filteredEmpty) item {
            FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(I18n.tr("По фильтрам: ${ui.visibleCount} из ${ui.geography.total}"),
                    Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(model::resetFilters, Modifier.heightIn(min = 48.dp)) {
                    Text(I18n.tr("Сбросить фильтры"))
                }
            }
        }
        if (favList.isNotEmpty()) {
            item { GroupTitle(I18n.tr("Избранное")) }
            items(favList, key = { "fav-" + it.server.id }, contentType = { "server" }) { ServerRow(it, canDelete = it.server.subId == null, modifier = Modifier.animateItem()) }
        }
        if (manual.isNotEmpty()) {
            item { GroupTitle(I18n.tr("Свои серверы")) }
            items(manual, key = { it.server.id }, contentType = { "server" }) { ServerRow(it, canDelete = true, modifier = Modifier.animateItem()) }
        }
        // Show recovery for a filter with zero matches, distinct from having no servers.
        val filteredEmpty = ui.filteredEmpty
        if (filteredEmpty) item {
            Panel(Modifier.padding(top = 24.dp)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(I18n.tr("По выбранным фильтрам серверов нет"), style = MaterialTheme.typography.titleMedium)
                    Text(I18n.tr("Измените поиск или сбросьте фильтры."), Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FilledTonalButton(
                        onClick = model::resetFilters,
                        modifier = Modifier.padding(top = 12.dp).heightIn(min = 48.dp)
                    ) { Text(I18n.tr("Сбросить фильтры")) }
                }
            }
        }
        if (!ui.hasServers) item {
            if (!ui.hasSubscriptions) {
                RayEmptyState(
                    title = I18n.tr("Пока пусто"),
                    message = I18n.tr("Добавьте ссылку на подписку или сервер кнопкой «+»."),
                    modifier = Modifier.padding(top = 24.dp)
                )
            } else {
                RayEmptyState(
                    title = I18n.tr("Серверов пока нет"),
                    message = I18n.tr("Обновите подписки, чтобы загрузить серверы."),
                    modifier = Modifier.padding(top = 24.dp),
                    actionLabel = I18n.tr("Обновить подписки"),
                    actionEnabled = internetAvailable && ui.subBusy == 0,
                    loading = ui.subBusy > 0,
                    onAction = { model.refreshAll() }
                )
            }
        }
        ui.groups.forEach { group ->
            val sub = group.subscription
            val list = group.rows
            val expanded = CatalogGroupPolicy.expanded(sub.id, collapsed, ui.filters)
                item(key = "sub-${sub.id}", contentType = "subscription") {
                    var menu by remember { mutableStateOf(false) }
                    Column(Modifier.padding(top = 16.dp, bottom = 4.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerLow)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).heightIn(min = 56.dp).clickable(enabled = !CatalogGroupPolicy.filtered(ui.filters), role = Role.Button) { model.toggleGroup(sub.id, ui.filters) }
                                .semantics { stateDescription = I18n.tr(if (expanded) "Развёрнуто" else "Свёрнуто") }
                                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(RayIcons.Chevron, null, Modifier.size(16.dp).rotate(if (expanded) 90f else 0f), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(sub.name, style = MaterialTheme.typography.titleSmall)
                                val upd = if (sub.updated == 0L) I18n.tr("обновления ещё не было") else I18n.tr("обновлено " + java.text.SimpleDateFormat("d MMM, HH:mm", I18n.locale).format(java.util.Date(sub.updated)))
                                Text(I18n.tr("${group.count} серверов · $upd"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (group.autoCount > 0) Text(I18n.tr("Авто-серверы") + ": " + group.autoCount, style = MaterialTheme.typography.labelSmall)
                                group.refresh?.let { status ->
                                    Text(subscriptionRefreshLabel(status.phase),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (status.phase in setOf(SubscriptionRefreshPhase.FAILED, SubscriptionRefreshPhase.PARTIAL, SubscriptionRefreshPhase.PROTECTED, SubscriptionRefreshPhase.UNSUPPORTED)) Pal.Amber else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            }
                            Box {
                                IconButton({ menu = true }, modifier = Modifier.size(48.dp)) {
                                    Icon(RayIcons.More, I18n.tr("Меню подписки") + ": " + sub.name)
                                }
                                DropdownMenu(menu, { menu = false }) {
                                    DropdownMenuItem({ Text(I18n.tr("Обновить")) }, { menu = false; model.refresh(sub.id) }, enabled = internetAvailable && group.refresh?.phase?.inProgress != true)
                                    DropdownMenuItem({ Text(I18n.tr(if (sub.json) "Авто-серверы (JSON): выключить" else "Авто-серверы (JSON): включить")) }, { menu = false; model.setJson(sub.id, !sub.json) }, enabled = sub.json || internetAvailable)
                                    DropdownMenuItem({ Text(I18n.tr("Сведения и поддержка")) }, { menu = false; infoSub = sub.id })
                                    DropdownMenuItem({ Text(I18n.tr("Копировать адрес")) }, { menu = false; copy(sub.url) })
                                    DropdownMenuItem({ Text(I18n.tr("Удалить подписку"), color = Pal.Red) }, { menu = false; confirmDel = sub })
                                }
                            }
                        }
                        if (sub.total > 0) Column(Modifier.padding(horizontal = 6.dp, vertical = 6.dp)) {
                            val gb = 1024.0 * 1024 * 1024
                            UsageBar((sub.used.toDouble() / sub.total).toFloat())
                            Text(I18n.tr("%.1f из %.0f ГБ".format(sub.used / gb, sub.total / gb) +
                                (if (sub.expire > 0) " · до " + java.text.SimpleDateFormat("d MMM yyyy", I18n.locale).format(java.util.Date(sub.expire * 1000)) else "")),
                                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (expanded) items(list, key = { it.server.id }, contentType = { "server" }) { ServerRow(it, canDelete = false, modifier = Modifier.animateItem(), showSubscription = false) }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    if (showAtlas) ServerAtlasDialog(ui.geography, countryNow,
        onDismiss = { showAtlas = false }, onCountry = { code -> model.selectCountry(code); showAtlas = false })
    if (showComparison) {
        val period by model.comparisonPeriod.collectAsStateWithLifecycle()
        val history by model.comparisonHistory.collectAsStateWithLifecycle()
        val rows = history?.takeIf { it.period == period && it.rows.map { row -> row.id } == comparison }?.rows
        RayDialogFrame(title = I18n.tr("Сравнение серверов"), onDismiss = { showComparison = false },
            content = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Segmented(listOf("24 часа", "7 дней").map(I18n::tr), period.ordinal) {
                        model.setComparisonPeriod(CatalogHistoryPeriod.entries[it])
                    }
                    Text(I18n.tr("Сравнивайте одинаковые методы. Показаны только сохранённые замеры, а не непрерывное наблюдение."), style = MaterialTheme.typography.bodySmall)
                    if (comparison.isEmpty()) Text(I18n.tr("Нет данных"))
                    else if (rows == null) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    } else rows.forEachIndexed { index, row ->
                        if (index > 0) HorizontalDivider()
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(row.name, style = MaterialTheme.typography.titleSmall)
                            Text(I18n.tr("Последняя задержка") + ": " +
                                (row.ping?.takeIf { it >= 0 }?.let { "$it " + I18n.tr("мс") } ?: "—"),
                                style = MaterialTheme.typography.bodySmall)
                            if (row.isAuto) Text(I18n.tr("История авто-сервера может относиться к предыдущей конфигурации."),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (row.methods.isEmpty()) Text(I18n.tr("Нет данных"), style = MaterialTheme.typography.bodySmall)
                            row.methods.forEach { stat ->
                                val method = when (stat.method) {
                                    HealthMethod.HEAD -> "HEAD"
                                    HealthMethod.QUICK -> I18n.tr("Быстрый HEAD")
                                    HealthMethod.MONITOR -> I18n.tr("Мониторинг серверов")
                                    HealthMethod.GAME -> I18n.tr("Игровой HTTP-тест")
                                    HealthMethod.UNKNOWN -> I18n.tr("Метод неизвестен")
                                }
                                val success = (100.0 * stat.successes / stat.count).roundToInt()
                                Text(method, style = MaterialTheme.typography.labelLarge)
                                Text(I18n.tr("Успешные ответы: ${stat.successes}/${stat.count}") + " · $success%",
                                    style = MaterialTheme.typography.bodySmall)
                                if (stat.medianMs != null) Text(I18n.tr("Медиана") + ": ${stat.medianMs} " + I18n.tr("мс") +
                                    " · P90: " + (stat.p90Ms?.let { "$it " + I18n.tr("мс") } ?: "—"),
                                    style = MaterialTheme.typography.bodySmall)
                                val last = java.text.DateFormat.getDateTimeInstance(
                                    java.text.DateFormat.SHORT, java.text.DateFormat.SHORT, I18n.locale
                                ).format(java.util.Date(stat.lastAt))
                                Text(last, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Text(I18n.tr("P90 — задержка, в которую уложились 90% успешных замеров. Нужно не менее 10 успешных замеров."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }, confirmButton = { TextButton({ model.clearComparison(); showComparison = false }) { Text(I18n.tr("Очистить")) } },
            dismissButton = { TextButton({ showComparison = false }) { Text(I18n.tr("Закрыть")) } })
    }
    confirmDel?.let { s ->
        RayConfirmDialog(
            title = I18n.tr("Удалить подписку?"),
            message = I18n.tr("Серверы подписки (${ui.subscriptionCounts[s.id] ?: 0}) тоже пропадут из списка."),
            confirmLabel = I18n.tr("Удалить"),
            destructive = true,
            onConfirm = { model.deleteSubscription(s.id); confirmDel = null },
            onDismiss = { confirmDel = null }
        )
    }
    ui.subscriptions.firstOrNull { it.id == infoSub }?.let { s ->
        RayDialogFrame(
            title = s.name,
            onDismiss = { infoSub = null },
            content = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val current = ui.refreshStates[s.id]
                    if (current?.phase?.inProgress == true) {
                        Text(subscriptionRefreshLabel(current.phase), style = MaterialTheme.typography.titleSmall)
                        if (current.usedFallback) Text(I18n.tr("Использован запасной адрес"), style = MaterialTheme.typography.bodySmall)
                    }
                    FilledTonalButton({ model.refresh(s.id) }, Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        enabled = internetAvailable && current?.phase?.inProgress != true) {
                        Text(I18n.tr("Обновить"))
                    }
                    Text(I18n.tr("История обновлений"), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
                    Text(I18n.tr("До 8 последних попыток. История сбрасывается после перезапуска приложения."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val attempts = ui.refreshHistory[s.id].orEmpty()
                    if (attempts.isEmpty()) Text(I18n.tr("Нет данных"), style = MaterialTheme.typography.bodySmall)
                    attempts.forEach { attempt ->
                        val time = java.text.DateFormat.getDateTimeInstance(
                            java.text.DateFormat.SHORT, java.text.DateFormat.SHORT, I18n.locale
                        ).format(java.util.Date(attempt.at))
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        Text(subscriptionRefreshLabel(attempt.phase), style = MaterialTheme.typography.labelLarge)
                        Text(time, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (attempt.usedFallback) Text(I18n.tr("Использован запасной адрес"), style = MaterialTheme.typography.bodySmall)
                        attempt.reason?.let { reason ->
                            Text(I18n.tr(SubscriptionErrorText.reasonText(reason)), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    Text(I18n.tr(s.announce.trim().ifBlank { "Объявлений от сервиса нет." }), style = MaterialTheme.typography.bodyMedium)
                    val dateFmt = java.text.SimpleDateFormat("d MMM yyyy", I18n.locale)
                    if (s.refill > 0) Text(I18n.tr("Сброс трафика: {0}".replace("{0}", dateFmt.format(java.util.Date(s.refill * 1000)))), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (s.intervalH > 0) Text(I18n.tr("Сервис просит обновлять подписку раз в {0} ч.".replace("{0}", s.intervalH.toString())), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (s.fallback.isNotBlank()) Text(I18n.tr("Запасной адрес: {0}".replace("{0}", hostOf(s.fallback))), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { Row {
                if (s.page.isNotBlank()) TextButton({ runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(s.page))) } }, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Страница подписки")) }
                if (SubMetaParser.httpsUrl(s.support) != null) TextButton({ runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(s.support))) } }, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Поддержка")) }
            } },
            dismissButton = { TextButton({ infoSub = null }, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Закрыть")) } }
        )
    }
}

private val catalogProbeKinds = setOf(ProbeKind.TCP, ProbeKind.ICMP, ProbeKind.HEAD,
    ProbeKind.VPN, ProbeKind.QUICK, ProbeKind.MONITOR)

@Composable
private fun CatalogProbeNotice(model: ServerCatalogViewModel) {
    val tasks by model.probeTasks.collectAsStateWithLifecycle()
    ProbeTaskNotice(tasks, catalogProbeKinds, model::cancelProbe)
}

@Composable
internal fun MainActivity.ServerRow(row: CatalogRow, canDelete: Boolean, modifier: Modifier = Modifier, showSubscription: Boolean = true) {
    val model = serverCatalogViewModel
    val s = row.server
    var details by remember(s.id) { mutableStateOf(false) }
    if (details) {
        val summary = model.autoSummary(s.id)
        RayDialogFrame(title = s.name, onDismiss = { details = false }, content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (summary == null) Text(I18n.tr("Конфигурация авто-сервера недоступна"))
                else {
                    Text(I18n.tr("Серверов в конфигурации") + ": " + summary.outbounds)
                    Text(I18n.tr("Балансировщики") + ": " + summary.balancers)
                    Text(I18n.tr("Кандидаты основного балансировщика") + ": " + summary.candidates)
                    Text(I18n.tr("Стратегия панели") + ": " + (summary.strategy ?: "—"))
                    Text(I18n.tr("Наблюдатель") + ": " + I18n.tr(if (summary.observer) "Включён" else "Выключен"))
                }
            }
        }, confirmButton = { TextButton({ details = false }) { Text(I18n.tr("Закрыть")) } })
    }
    val selected = row.selected
    val fav = row.favorite
    val (flag, nm) = remember(s.name) { splitFlag(s.name) }
    val protocols = remember(s.link, I18n.locale) { chipsOf(s.link).joinToString(" · ") { I18n.tr(it.first) } }
    val subscriptionName = row.subscriptionName
    var menu by remember { mutableStateOf(false) }
    var selectionBlocked by remember(s.id) { mutableStateOf(false) }
    var qrAsk by remember { mutableStateOf(false) }; var qrShow by remember { mutableStateOf(false) }
    if (selectionBlocked) ServerChoiceBlockedDialog { selectionBlocked = false }
    if (qrAsk) RayConfirmDialog(
        title = I18n.tr("Показать QR-код сервера?"),
        message = I18n.tr("В QR-коде ключи этого сервера. Любой, кто его отсканирует или сфотографирует, сможет пользоваться сервером. Показывайте только тому, кому доверяете, и закройте окно сразу после сканирования."),
        confirmLabel = I18n.tr("Показать"),
        onConfirm = { qrAsk = false; qrShow = true },
        onDismiss = { qrAsk = false }
    )
    if (qrShow) QrDialog(s.name, s.link) { qrShow = false }
    val shape = MaterialTheme.shapes.medium
    val scheme = MaterialTheme.colorScheme
    val ping = row.ping
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val supportingColor = if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant
    Box(modifier) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(shape)
            .background(if (selected) scheme.secondaryContainer else Color.Transparent)
            .semantics { this.selected = selected }
            .combinedClickable(
                onClickLabel = I18n.tr("Выбрать сервер"),
                onLongClickLabel = I18n.tr("Действия с сервером"),
                role = Role.Button,
                onClick = {
                    if (chooseServerFromUi(s.id) == ServerChoiceDecision.REQUIRE_DISCONNECT) selectionBlocked = true
                },
                onLongClick = { menu = true }
            )
            .padding(start = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) {
                if (selected) Icon(RayIcons.Check, I18n.tr("Выбран"), Modifier.size(18.dp), tint = scheme.primary)
                else if (flag.isNotBlank()) Text(flag, fontSize = 18.sp)
                else Icon(RayIcons.Globe, null, Modifier.size(18.dp), tint = scheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(nm, style = MaterialTheme.typography.titleSmall,
                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = UiValuePolicy.detailLines(fontScale, 2), overflow = TextOverflow.Ellipsis)
                CatalogQualityMetrics(row, supportingColor)
                val desc = remember(s.link) { Links.serverDescription(s.link) }
                if (desc != null) Text(desc, style = MaterialTheme.typography.labelSmall, color = supportingColor,
                    maxLines = UiValuePolicy.detailLines(fontScale, 1), overflow = TextOverflow.Ellipsis)
                if (showSubscription && !subscriptionName.isNullOrBlank()) Text(
                    I18n.tr("Подписка") + ": " + subscriptionName,
                    Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = supportingColor,
                    maxLines = UiValuePolicy.detailLines(fontScale, 2),
                    overflow = TextOverflow.Ellipsis
                )
                Text(protocols, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelMedium,
                    color = if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant)
                val note = row.note
                if ((ping ?: 0) < 0 && ping != -2 && !note.isNullOrBlank()) {
                    Text(I18n.tr(note), Modifier.padding(top = 3.dp), style = MaterialTheme.typography.labelSmall,
                        color = scheme.error, maxLines = UiValuePolicy.detailLines(fontScale, 2), overflow = TextOverflow.Ellipsis)
                }
            }
            if (fav) Icon(RayIcons.StarFilled, I18n.tr("Избранное"), Modifier.padding(start = 6.dp).size(16.dp), tint = Pal.Amber)
            IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) {
                Icon(RayIcons.More, I18n.tr("Действия с сервером") + ": " + s.name)
            }
        }
        DropdownMenu(menu, { menu = false }) {
            // Observe comparison only while menu content is composed.
            val compared by model.comparison.collectAsStateWithLifecycle()
            if (s.isAuto) DropdownMenuItem({ Text(I18n.tr("Состав авто-сервера")) }, { menu = false; details = true })
            DropdownMenuItem({ Text(I18n.tr(if (s.id in compared) "Убрать из сравнения" else "Добавить к сравнению")) },
                { menu = false; model.toggleComparison(s.id) }, enabled = s.id in compared || compared.size < CatalogComparison.LIMIT)
            if (!s.isAuto) DropdownMenuItem({ Text(I18n.tr("Копировать адрес")) }, { menu = false; copy(s.link) })
            if (!s.isAuto) DropdownMenuItem({ Text(I18n.tr("Показать QR-код")) }, { menu = false; qrAsk = true })
            DropdownMenuItem({ Text(I18n.tr(if (fav) "Убрать из избранного" else "В избранное")) }, { menu = false; model.toggleFavorite(s.id) })
            if (canDelete) DropdownMenuItem({ Text(I18n.tr("Удалить"), color = Pal.Red) }, { menu = false; model.deleteServer(s.id) })
        }
    }
}

/** Prioritize observed measurements; never turn missing data into a good latency. */
@Composable
private fun CatalogQualityMetrics(row: CatalogRow, supportingColor: Color) {
    val scheme = MaterialTheme.colorScheme
    val kind = CatalogQualityPolicy.kind(row.ping)
    val color = when {
        kind == CatalogPingKind.FAILED -> scheme.error
        kind != CatalogPingKind.MEASURED -> scheme.onSurfaceVariant
        row.selected -> supportingColor
        else -> pingColor(row.ping!!)
    }
    FlowRow(Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(I18n.tr(CatalogQualityPolicy.label(row.ping)), style = MaterialTheme.typography.titleSmall
            .copy(fontFeatureSettings = "tnum"), color = color)
        if (row.sampleCount >= 3) Text(I18n.tr("${(row.uptime * 100).roundToInt()}% за сутки" +
            (if (row.medianMs > 0 && row.ping == null) " · ${row.medianMs} мс" else "")),
            style = MaterialTheme.typography.labelMedium, color = supportingColor)
    }
}

@Composable
internal fun MainActivity.AddDialog(onClose: () -> Unit) {
    // Import links may contain credentials; do not write drafts to saved instance state.
    var text by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    RayDialogFrame(
        title = I18n.tr("Добавить"),
        onDismiss = onClose,
        content = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(I18n.tr("Адрес подписки, выданный панелью или ботом, либо ссылки серверов: vless://, vmess://, trojan://, ss://, hy2://. Можно сразу несколько, по одной в строке."),
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(I18n.tr("Название, если нужно")) })
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 6, label = { Text(I18n.tr("Ссылка")) })
                TextButton({ text = clipboardText() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(I18n.tr("Взять из буфера")) }
                AdaptiveActionPair(
                    first = { FilledTonalButton({ onClose(); scanCamera() }, it.heightIn(min = 48.dp)) { Text(I18n.tr("QR камерой")) } },
                    second = { FilledTonalButton({ onClose(); scanImage() }, it.heightIn(min = 48.dp)) { Text(I18n.tr("QR из фото")) } }
                )
            }
        },
        confirmButton = { TextButton({ serverCatalogViewModel.addInput(text, name); onClose() }, modifier = Modifier.heightIn(min = 48.dp), enabled = text.isNotBlank()) { Text(I18n.tr("Добавить")) } },
        dismissButton = { TextButton(onClose, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Отмена")) } }
    )

}

// ================================================================ Маршруты

private fun subscriptionRefreshLabel(phase: SubscriptionRefreshPhase): String = I18n.tr(when (phase) {
    SubscriptionRefreshPhase.QUEUED -> "В очереди обновления"
    SubscriptionRefreshPhase.CANCELLED -> "Отменено"
    SubscriptionRefreshPhase.DOWNLOADING -> "Обновление подписок…"
    SubscriptionRefreshPhase.JSON -> "Загрузка авто-серверов"
    SubscriptionRefreshPhase.DONE -> "Обновление завершено"
    SubscriptionRefreshPhase.PARTIAL -> "Обычные серверы обновлены; JSON не обновлён"
    SubscriptionRefreshPhase.FAILED -> "Ошибка обновления подписки"
    SubscriptionRefreshPhase.PROTECTED -> "Обновление не применено: активный сервер"
    SubscriptionRefreshPhase.UNSUPPORTED -> "Нет поддерживаемых серверов"
})
