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
internal fun MainActivity.SettingsAutomation() {
    val act = this
    val model = settingsViewModel
    val ui by model.state.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    fun toggle(id: String) {
        expanded = ArrayList(expanded).apply { if (!remove(id)) add(id) }
    }
        GroupTitle("Расписание VPN", "В заданное время (например, ночью) приложение выключает VPN, а утром включает снова. Включает только если выбран сервер и выдано разрешение VPN. Срабатывает с задержкой до нескольких минут: система экономит заряд. Если включены «Сценарии по типу сети», действует то, что сработало последним.")
        Panel {
            SwitchRow("Выключать VPN по расписанию", "Окно «VPN выключен» задаётся ниже, может переходить через полночь.", ui.schedOn) { model.setSchedOn(it) }
            if (ui.schedOn) {
                var from by remember { mutableStateOf(VpnSchedule.format(ui.schedFrom)) }
                var to by remember { mutableStateOf(VpnSchedule.format(ui.schedTo)) }
                val sameTime = ui.schedFrom == ui.schedTo
                Divider()
                AutomationDisclosure("Настройки расписания",
                    if (sameTime) I18n.tr("Окно отключения не задано") else VpnSchedule.format(ui.schedFrom) + " – " + VpnSchedule.format(ui.schedTo),
                    "schedule" in expanded, { toggle("schedule") }, warning = sameTime) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(from, { v -> from = v.take(5); VpnSchedule.parse(from)?.let { model.setSchedFrom(it) } }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(I18n.tr("Выключить в (ЧЧ:ММ)")) }, isError = VpnSchedule.parse(from) == null)
                    OutlinedTextField(to, { v -> to = v.take(5); VpnSchedule.parse(to)?.let { model.setSchedTo(it) } }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(I18n.tr("Включить в (ЧЧ:ММ)")) }, isError = VpnSchedule.parse(to) == null)
                    if (sameTime) Text(I18n.tr("Время начала и конца совпадает: окна нет, расписание ничего не делает."), style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
                }
                }
            }
        }
        GroupTitle("Сценарии", "Приложение следит за сетью (небольшое уведомление) и при смене Wi-Fi, мобильной сети или роуминга само включает или выключает VPN, меняет профиль маршрутизации и kill switch. Действует при смене типа сети, а не всё время.")
        Panel {
            SwitchRow("Сценарии по типу сети", "Меняет VPN и профиль при смене сети.", ui.scenariosOn) {
                model.setScenariosOn(it) }
            if (ui.scenariosOn) {
                Divider()
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(I18n.tr("Сейчас: ") + (Scenarios.current(act)?.let { I18n.tr(Scenarios.names[it]) } ?: I18n.tr("не определено")), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton({ model.template() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Шаблон «в дороге»")) }
                }
            }
        }
        if (ui.scenariosOn) {
            GroupTitle("Доверенные Wi-Fi сети", "В этих сетях (дом, работа) приложение само выключает VPN при подключении, остальное из сценария «Wi-Fi» остаётся. Название сети Android считает данными о местоположении, поэтому нужно разрешение «Местоположение». Приложение местоположение не определяет и не сохраняет: оно только читает название сети, к которой вы подключены. Список хранится зашифрованно. Без разрешения (или при выключенной геолокации в телефоне) название недоступно и VPN в таких сетях не выключается: безопасный вариант по умолчанию.")
            var perm by remember { mutableStateOf(Scenarios.hasLocationPermission(act)) }
            val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted -> perm = granted; if (granted) model.syncScenarios() }
            Panel {
                AutomationDisclosure("Настроенные сети", I18n.tr("Сетей: ${ui.trustedSsids.size}"),
                    "trusted" in expanded, { toggle("trusted") }) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!perm) {
                        Text(I18n.tr("Чтобы читать название сети, разрешите доступ к местоположению."), style = MaterialTheme.typography.bodyMedium)
                        FilledTonalButton({ ask.launch(android.Manifest.permission.ACCESS_FINE_LOCATION) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Разрешить чтение названия сети")) }
                    } else {
                        FilledTonalButton({
                            model.addTrustedWifi()
                        }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Добавить текущую сеть")) }
                    }
                    if (ui.trustedSsids.isEmpty()) Text(I18n.tr("Список пуст."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ui.trustedSsids.toList().forEach { name ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            IconButton({ model.removeTrustedWifi(name) }) { Icon(RayIcons.Trash, I18n.tr("Удалить"), Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
                }
            }
        }
        if (ui.scenariosOn) {
        GroupTitle("Параметры сценариев")
        Panel {
        for (i in 0..3) {
            val s = ui.scen[i]
            val id = "scenario-$i"
            val vpnSummary = listOf("Не менять", "Включить", "Выключить").getOrElse(s.vpn) { "—" }
            AutomationDisclosure(Scenarios.names[i], "VPN: " + I18n.tr(vpnSummary),
                id in expanded, { toggle(id) }) {
                if (i == Scenarios.OPEN) GroupTitle("Когда: ${Scenarios.names[i]}", "Wi-Fi без пароля. Тип защиты сети система сообщает на Android 12 и новее; на более старых это правило не сработает. Пока для открытой Wi-Fi настроен сценарий, «Доверенные сети» на неё не действуют: сеть с таким же названием может поднять кто угодно.")
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("VPN", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Segmented(listOf(I18n.tr("Не менять"), I18n.tr("Включить"), I18n.tr("Выключить")), s.vpn) { model.setScenarioVpn(i, it) }
                    Text(I18n.tr("Профиль маршрутизации"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(s.profile.isEmpty(), { model.setScenarioProfile(i, "") }, { Text(I18n.tr("Не менять")) })
                        ui.profiles.forEach { p -> FilterChip(s.profile == p.id, { model.setScenarioProfile(i, p.id) }, { Text(p.name, maxLines = 1) }) }
                        if (ui.hasSubProfile) FilterChip(s.profile == "sub", { model.setScenarioProfile(i, "sub") }, { Text(I18n.tr("Из подписки")) })
                    }
                    Text("Kill switch", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Segmented(listOf(I18n.tr("Как в настройках"), I18n.tr("Включить"), I18n.tr("Выключить")), s.ks) { model.setScenarioKillSwitch(i, it) }
                }
            }
            if (i < 3) Divider()
        }
        }
        }

        val networkPolicy = ui.networkPolicy
        GroupTitle("Выбор сервера по сети", "Назначьте отдельный сервер для Wi-Fi, мобильной сети, роуминга и конкретных Wi-Fi сетей. При смене сети используется существующий защищённый механизм переключения. Ручной выбор действует до следующей смены сети. Для открытой Wi-Fi используется только отдельное назначение." + "\n" + "При включении приложение следит за сетью и выбирает назначенный сервер. Если сервер удалён или недоступен, текущий выбор не подменяется.")
        Panel {
            SwitchRow(
                "Автовыбор сервера по сети",
                "Выбирает назначенный сервер при смене сети.",
                networkPolicy.enabled
            ) {
                model.setNetworkEnabled(it)
            }
            val assigned = listOf(networkPolicy.wifiServerId, networkPolicy.mobileServerId,
                networkPolicy.roamingServerId, networkPolicy.openWifiServerId).count { !it.isNullOrBlank() }
            Divider()
            AutomationDisclosure("Назначения серверов", I18n.tr("Назначено серверов: $assigned"),
                "assignments" in expanded, { toggle("assignments") }) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!networkPolicy.enabled) Text(I18n.tr("Включите автовыбор, чтобы изменить назначения."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                NetworkServerPicker("Wi-Fi по умолчанию", networkPolicy.wifiServerId, networkPolicy.enabled) { id ->
                    model.assignNetwork(NetworkAssignment.WIFI, id)
                }
                NetworkServerPicker("Мобильная сеть", networkPolicy.mobileServerId, networkPolicy.enabled) { id ->
                    model.assignNetwork(NetworkAssignment.MOBILE, id)
                }
                NetworkServerPicker("Роуминг", networkPolicy.roamingServerId, networkPolicy.enabled) { id ->
                    model.assignNetwork(NetworkAssignment.ROAMING, id)
                }
                NetworkServerPicker("Открытая Wi-Fi", networkPolicy.openWifiServerId, networkPolicy.enabled) { id ->
                    model.assignNetwork(NetworkAssignment.OPEN_WIFI, id)
                }
            }
            }
            Divider()
            var locationGranted by remember { mutableStateOf(Scenarios.hasLocationPermission(act)) }
            val askLocation = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
            ) { granted -> locationGranted = granted }
            AutomationDisclosure("Правила для отдельных Wi-Fi", I18n.tr("Правил: ${networkPolicy.ssidRules.size}"),
                "wifi-rules" in expanded, { toggle("wifi-rules") }) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(I18n.tr("Они имеют приоритет над Wi-Fi по умолчанию. Открытая сеть не использует эти правила, даже если имя совпадает."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!locationGranted) {
                    FilledTonalButton({ askLocation.launch(android.Manifest.permission.ACCESS_FINE_LOCATION) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(I18n.tr("Разрешить чтение названия Wi-Fi"))
                    }
                } else {
                    FilledTonalButton(
                        onClick = {
                            model.addCurrentWifiRule()
                        },
                        enabled = networkPolicy.enabled && ui.servers.isNotEmpty(), modifier = Modifier.heightIn(min = 48.dp)
                    ) { Text(I18n.tr("Добавить текущую Wi-Fi с выбранным сервером")) }
                }
                if (networkPolicy.ssidRules.isEmpty()) {
                    Text(I18n.tr("Отдельных Wi-Fi правил пока нет."), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    networkPolicy.ssidRules.forEach { rule ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(rule.ssid, style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                                    overflow = TextOverflow.Ellipsis)
                                Text(
                                    ui.servers.firstOrNull { it.id == rule.serverId }?.name ?: I18n.tr("Сервер недоступен"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            NetworkServerPicker("Сервер", rule.serverId, networkPolicy.enabled, Modifier.weight(0.46f)) { id ->
                                model.setWifiRule(rule.ssid, id)
                            }
                        }
                    }
                }
            }
            }
        }
}

/** A separate disclosure target: opening settings never changes automation or permissions. */
@Composable
private fun AutomationDisclosure(title: String, summary: String, expanded: Boolean, onToggle: () -> Unit,
                                 warning: Boolean = false, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = VitrumVisualTokens.TOUCH_MIN.dp)
        .semantics { stateDescription = I18n.tr(if (expanded) "Развёрнуто" else "Свёрнуто") }
        .clickable(role = Role.Button, onClick = onToggle)
        .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(I18n.tr(title), style = MaterialTheme.typography.titleSmall)
            Text(summary, style = MaterialTheme.typography.bodySmall,
                color = if (warning) Pal.Amber else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(RayIcons.Chevron, null, Modifier.size(20.dp).rotate(if (expanded) 90f else 0f),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (expanded) content()
}
