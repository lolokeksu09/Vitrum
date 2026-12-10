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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun NetworkServerPicker(
    label: String,
    selectedId: String?,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onSelect: (String?) -> Unit
) {
    var expanded by remember(label, selectedId) { mutableStateOf(false) }
    val selected = AppState.servers.firstOrNull { it.id == selectedId }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { expanded = true },
                enabled = enabled && AppState.servers.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(selected?.name ?: I18n.tr("Не назначен"), Modifier.weight(1f), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start)
                    Icon(RayIcons.Chevron, null, Modifier.size(18.dp).rotate(90f))
                }
            }
            DropdownMenu(expanded, { expanded = false }) {
                DropdownMenuItem(
                    text = { Text(I18n.tr("Не назначать")) },
                    onClick = { expanded = false; onSelect(null) }
                )
                AppState.servers.forEach { server ->
                    DropdownMenuItem(
                        text = { Text(server.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        onClick = { expanded = false; onSelect(server.id) }
                    )
                }
            }
        }
    }
}

@Composable
internal fun MainActivity.SettingsNetwork() {
    val model = settingsViewModel
    val ui by model.state.collectAsStateWithLifecycle()
    var expandedSections by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var mtuText by rememberSaveable { mutableStateOf(ui.mtu.toString()) }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(VitrumVisualTokens.SECTION_GAP.dp)) {
        GroupTitle("DNS", "DNS превращает имена сайтов в адреса. DoH через Xray шифрует выбранные запросы. Порт 53 и зашифрованный DNS на TCP/UDP 853 направляются через Xray по общему правилу, но пользовательские исключения и приложения вне VPN могут его обойти.")
        Panel {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DNS_PRESETS.forEachIndexed { i, (n, _) -> FilterChip(ui.dnsPreset == i, { model.setDnsPreset(i) }, { Text(n) }) }
                    FilterChip(ui.dnsPreset == 4, { model.setDnsPreset(4) }, { Text(I18n.tr("Свой")) })
                }
                if (ui.dnsPreset == 4) OutlinedTextField(ui.dnsCustom, { model.setDnsCustom(it) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(I18n.tr("IP-адреса DNS через запятую")) }, supportingText = { Text(I18n.tr("Например: 1.1.1.1, 9.9.9.9")) })
                if (ui.dnsPreset == 4) {
                    val parsed = DnsAddressPolicy.parse(ui.dnsCustom)
                    if (parsed.invalidCount > 0) Text(
                        I18n.tr("Некорректных DNS-адресов: ${parsed.invalidCount}. Эти значения не будут переданы Xray. Исходный текст сохранён для исправления."),
                        style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
                    if (parsed.fallbackRequired) Text(
                        I18n.tr("Нет корректных адресов собственного DNS: используется стандартный набор DNS."),
                        style = MaterialTheme.typography.bodySmall, color = Pal.Amber)
                }
                Text(I18n.tr("Сейчас: ") + ui.dnsIps.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Divider()
            SwitchRow("Шифрованный DNS (DoH)", "Запросы приложений разбирает сам Xray по HTTPS через сервер: провайдер видит только шифрованный трафик. Применяется при следующем подключении.", ui.dnsDoh) { model.setDnsDoh(it) }
        }
        GroupTitle("Трафик", "TCP и UDP: пускать оба вида трафика. «Только TCP» блокирует UDP (кроме DNS): иногда помогает при проблемах, но ломает игры и звонки.")
        Panel { Column(Modifier.padding(16.dp)) { Segmented(listOf("TCP + UDP", I18n.tr("Только TCP"), I18n.tr("Только UDP")), ui.transport) { model.setTransport(it) } } }
        HomeSectionHeading("Расширенные настройки сети")
        Panel {
            NetworkDisclosure("Дополнительные параметры DNS", I18n.tr(if (ui.fakeDns) "Поддельный DNS включён" else "Поддельный DNS выключен"), RayIcons.Sliders, "dns" in expandedSections, {
                expandedSections = NetworkDisclosurePolicy.toggle(expandedSections, "dns")
            }) {
                Panel {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(I18n.tr("Протокол обычного DNS"), style = MaterialTheme.typography.titleSmall)
                        Segmented(listOf("UDP", "TCP"), if (ui.dnsTcp) 1 else 0) { model.setDnsTcp(it == 1) }
                        Text(if (ui.dnsDoh) I18n.tr("Сейчас включён DoH: он важнее, этот выбор действует при выключенном DoH.") else I18n.tr("UDP: как обычно. TCP: помогает, когда UDP-запросы режут или теряют. Чуть медленнее."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(I18n.tr("Стратегия доменов DNS"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                        Segmented(listOf(I18n.tr("Оба"), I18n.tr("Только IPv4"), I18n.tr("Только IPv6")), ui.dnsQuery) { model.setDnsQuery(it) }
                        Text(when {
                            ui.blockV6 -> I18n.tr("Сейчас включено «Не использовать IPv6» (Маршруты): оно важнее, Xray просит только IPv4.")
                            ui.dnsQuery == 2 -> I18n.tr("Только IPv6: сайты без IPv6 не откроются. Нужно редко, обычно выбирают «Оба».")
                            else -> I18n.tr("Что просит Xray, когда сам разбирает домены (правила, серверы). Ответы приложениям он меняет только при DoH или «Не использовать IPv6».")
                        }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Divider()
                    SwitchRow("Поддельный DNS (экспериментально)", "Приложения получают временные адреса вида 198.18.x.x, а Xray по ним узнаёт сайт и применяет правила по доменам даже без определения по байтам соединения. Побочные эффекты: правила по IP-адресам и странам (в том числе «Все, кроме РФ» по адресам) для таких соединений не работают, работают только правила по доменам; определение адреса назначения включается само. Адреса живут секунды, но часть приложений может после отключения VPN или смены сети ненадолго зависать. Если что-то сломалось, выключите. Не проверено на телефоне. Если VPN включён, туннель перезапустится.", ui.fakeDns) { model.setFakeDns(it) }
                }
            }
            NetworkDisclosureDivider()
            NetworkDisclosure("Фрагментация TLS", I18n.tr(if (ui.fragment) "Включено" else "Выключено"), RayIcons.Shield, "fragment" in expandedSections, {
                expandedSections = NetworkDisclosurePolicy.toggle(expandedSections, "fragment")
            }) {
                GroupTitle("Обход блокировок", "Фрагментация TLS режет начало защищённого соединения с сервером на части: так провайдеру сложнее распознать и заблокировать VPN. Работает только для серверов с TLS или Reality по TCP (не для Hysteria2). Может немного замедлить подключение; если сервер перестал открываться, выключите.")
                Panel { SwitchRow("Фрагментация TLS", "Если VPN уже включён, туннель перезапустится.", ui.fragment) { on ->
                    model.setFragment(on) } }
                if (ui.fragment) {
                    Panel(Modifier.padding(top = 8.dp)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            // поля хранят введённое как есть; в конфиг идёт только проверенное значение, иначе стандартное
                            OutlinedTextField(ui.fragLength, { model.setFragLength(it.trim()) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(I18n.tr("Длина куска, байт")) },
                                isError = !FragmentParams.valid(ui.fragLength), supportingText = { Text(if (FragmentParams.valid(ui.fragLength)) I18n.tr("Число или диапазон, например 100-200.") else I18n.tr("Неверное значение: действует ${FragmentParams.DEFAULT_LENGTH}.")) })
                            OutlinedTextField(ui.fragInterval, { model.setFragInterval(it.trim()) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(I18n.tr("Пауза между кусками, мс")) },
                                isError = !FragmentParams.valid(ui.fragInterval), supportingText = { Text(if (FragmentParams.valid(ui.fragInterval)) I18n.tr("Число или диапазон, например 10-20.") else I18n.tr("Неверное значение: действует ${FragmentParams.DEFAULT_INTERVAL}.")) })
                            FilledTonalButton({ model.resetFragment() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Вернуть стандартные")) }
                            Text(I18n.tr("Изменения применятся при следующем подключении (или «Применить», если VPN включён)."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            FilledTonalButton({ model.reload() }, enabled = ui.connected, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Применить")) }
                        }
                    }
                }
            }
            NetworkDisclosureDivider()
            NetworkDisclosure("Отпечаток TLS", ui.fingerprint.ifBlank { I18n.tr("Как в ссылке") }, RayIcons.Lock, "fingerprint" in expandedSections, {
                expandedSections = NetworkDisclosurePolicy.toggle(expandedSections, "fingerprint")
            }) {
                GroupTitle("Отпечаток TLS", "Каким браузером притворяется клиент при TLS-рукопожатии. «Как в ссылке» оставляет значение из ссылки сервера (обычно chrome). Один отпечаток для всех серверов; для Hysteria2 и других QUIC не применяется.")
                Panel {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(ui.fingerprint.isEmpty(), { model.setFingerprint("") }, { Text(I18n.tr("Как в ссылке")) })
                            FragmentParams.FINGERPRINTS.forEach { f -> FilterChip(ui.fingerprint == f, { model.setFingerprint(f) }, { Text(f) }) }
                        }
                        Text(I18n.tr("Если VPN включён, туннель перезапустится. Нестандартный отпечаток может не подойти серверу: тогда вернитесь на «Как в ссылке»."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            NetworkDisclosureDivider()
            NetworkDisclosure("Размер пакета (MTU)", ui.mtu.toString(), RayIcons.Sliders, "tunnel" in expandedSections, {
                expandedSections = NetworkDisclosurePolicy.toggle(expandedSections, "tunnel")
            }) {
                GroupTitle("Туннель (входящие)", "MTU: наибольший размер пакета в туннеле. По умолчанию 1500. Если часть сайтов или видео зависает, а пинг есть, попробуйте 1400 или 1280. Адрес туннеля 172.19.0.1 и режим работы VPN-службы не настраиваются; локальных портов, режима «только прокси» и раздачи VPN по сети в ${BRAND} нет сознательно.")
                Panel {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val mtuOk = mtuText.toIntOrNull()?.let { TunParams.valid(it) } == true
                        OutlinedTextField(mtuText, { mtuText = it.filter { c -> c.isDigit() }.take(4); mtuText.toIntOrNull()?.takeIf { v -> TunParams.valid(v) }?.let { v -> model.setMtu(v) } },
                            Modifier.fillMaxWidth(), singleLine = true, label = { Text("MTU") }, isError = !mtuOk,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                            supportingText = { Text(if (mtuOk) I18n.tr("От ${TunParams.MIN_MTU} до ${TunParams.DEFAULT_MTU}. Применится при следующем подключении.") else I18n.tr("Неверное значение: действует ${ui.mtu}.")) })
                        FilledTonalButton({ model.setMtu(TunParams.DEFAULT_MTU); mtuText = TunParams.DEFAULT_MTU.toString() }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Вернуть 1500")) }
                    }
                }
            }
            NetworkDisclosureDivider()
            NetworkDisclosure("Замер задержки", listOf("TCP", "ICMP", I18n.tr("HEAD сервер"), "HEAD VPN").getOrElse(ui.pingMode) { "—" }, RayIcons.Gauge, "ping" in expandedSections, {
                expandedSections = NetworkDisclosurePolicy.toggle(expandedSections, "ping")
            }) {
                GroupTitle("Замер задержки", "TCP: проверяет, что порт сервера открыт. ICMP: обычный ping. HEAD через сервер: отправляет настоящий запрос через каждый сервер и показывает реальную задержку, это самый честный способ.")
                Panel {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Segmented(listOf("TCP", "ICMP", I18n.tr("HEAD сервер"), "HEAD VPN"), ui.pingMode) { model.setPingMode(it) }
                        Text(listOf(I18n.tr("Соединение с портом сервера. Быстро, но не доказывает, что прокси работает."), I18n.tr("Классический ICMP-ping: часть серверов на него молчит."),
                            I18n.tr("Реальный запрос через каждый сервер. Подключаться к VPN не нужно."), I18n.tr("Запрос через уже работающий туннель, только для подключённого сервера."))[ui.pingMode],
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (ui.pingMode in 0..1) Text(I18n.tr("Если в списке есть авто-серверы, для сопоставимости используется HEAD для всего списка."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (ui.pingMode >= 2) OutlinedTextField(ui.pingUrl, { model.setPingUrl(it.trim()) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(I18n.tr("Адрес проверки (только http://)")) })
                        if (ui.pingMode == 1) Text(I18n.tr("Время берётся из системной команды ping. Если она недоступна, используется проверка доступности адреса; это не гарантирует настоящий ICMP-ответ."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (ui.pingMode != 3) {
                            val steps = listOf(0, 1, 4, 8, 16)
                            Text(I18n.tr("Сколько серверов проверять одновременно"), style = MaterialTheme.typography.labelLarge)
                            Segmented(listOf(I18n.tr("Авто"), "1", "4", "8", "16"), steps.indexOf(ui.pingThreads).coerceAtLeast(0)) { model.setPingThreads(steps[it]) }
                            Text(I18n.tr("Один поток самый щадящий: провайдер с «белыми списками» может заметить пачку одновременных соединений. Авто: как прежде (16 потоков для TCP и ICMP, 6 для HEAD)."),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NetworkDisclosureDivider() {
    HorizontalDivider(Modifier.padding(horizontal = VitrumVisualTokens.CONTENT_PADDING.dp),
        color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun NetworkDisclosure(title: String, summary: String, icon: ImageVector, expanded: Boolean,
                              onToggle: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = VitrumVisualTokens.TOUCH_MIN.dp)
        .semantics { stateDescription = I18n.tr(if (expanded) "Развёрнуто" else "Свёрнуто") }
        .clickable(role = Role.Button, onClick = onToggle)
        .padding(horizontal = VitrumVisualTokens.CONTENT_PADDING.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(I18n.tr(title), style = MaterialTheme.typography.titleSmall)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(RayIcons.Chevron, null, Modifier.size(20.dp).rotate(if (expanded) 90f else 0f),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (expanded) Column(Modifier.fillMaxWidth().padding(horizontal = VitrumVisualTokens.CONTENT_PADDING.dp)
        .padding(bottom = VitrumVisualTokens.CONTENT_PADDING.dp),
        verticalArrangement = Arrangement.spacedBy(VitrumVisualTokens.INLINE_GAP.dp), content = content)
}
