@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package app.rayclient

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.rounded.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun MainActivity.DiagDialog() {
    val diagnostic = diagnosticViewModel
    val diagnostics by diagnostic.state.collectAsStateWithLifecycle()
    val d = diagnostics.report ?: return
    RayDialogFrame(
        title = I18n.tr("Диагностика"),
        onDismiss = { diagnostic.dismissReport() },
        content = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    I18n.tr("Отчёт может содержать адреса серверов и диагностику соединения. Не публикуйте его без проверки."),
                    Modifier.padding(bottom = 12.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = Pal.Amber
                )
                Text(d, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton({ copy(d) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(I18n.tr("Скопировать"))
            }
        },
        dismissButton = {
            TextButton({ diagnostic.dismissReport() }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(I18n.tr("Закрыть"))
            }
        }
    )
}

@Composable
internal fun MainActivity.Divider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

private data class SettingsHubItem(
    val id: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    val searchTerms: String
)

private data class SettingsHubSection(
    val title: String,
    val items: List<SettingsHubItem>
)

@Composable
internal fun MainActivity.SettingsTab() {
    var page by rememberSaveable { mutableStateOf<String?>(Demo.settingsPage) }
    var settingsQuery by rememberSaveable { mutableStateOf("") }
    BackHandler(enabled = page != null) { page = null }
    AnimatedContent(page, transitionSpec = {
        fadeIn(tween(120)) togetherWith fadeOut(tween(100))
    }, label = "settingsPage") { p ->
        if (p == "routes") RoutesPage { page = null } else
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            if (p != null) {
                val titles = mapOf(
                    "protect" to "Защита",
                    "connect" to "Подключение",
                    "auto" to "Автоматизация",
                    "network" to "Сеть и DNS",
                    "look" to "Оформление",
                    "service" to "Сервис",
                    "traffic" to "Статистика трафика",
                    "diagnostics" to "Диагностика",
                    "help" to "Справка",
                    "about" to "О приложении"
                )
                PageHeader(titles[p].orEmpty(), { page = null })
            }
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                if (p == null) {
                    RayScreenHeader("Настройки", Modifier.padding(top = 12.dp, bottom = 8.dp))
                    val sections = listOf(
                        SettingsHubSection("Защита и маршруты", listOf(
                            SettingsHubItem("protect", "Защита", "Kill switch, щит приватности, журнал соединений", RayIcons.Shield,
                                SettingsSearchKeywords.forPage("protect")),
                            SettingsHubItem("routes", "Маршруты", "Правила, профили, режим для РФ, игры напрямую", RayIcons.Route,
                                SettingsSearchKeywords.forPage("routes"))
                        )),
                        SettingsHubSection("Подключение и сеть", listOf(
                            SettingsHubItem("connect", "Подключение", "Запуск, подписки, мониторинг серверов", RayIcons.Plug,
                                SettingsSearchKeywords.forPage("connect")),
                            SettingsHubItem("auto", "Автоматизация", "Сценарии по типу сети", RayIcons.Bolt,
                                SettingsSearchKeywords.forPage("auto")),
                            SettingsHubItem("network", "Сеть и DNS", "Трафик, замер задержки, DNS", RayIcons.Globe,
                                SettingsSearchKeywords.forPage("network"))
                        )),
                        SettingsHubSection("Внешний вид и сервис", listOf(
                            SettingsHubItem("look", "Оформление", "Тема", RayIcons.Palette,
                                SettingsSearchKeywords.forPage("look")),
                            SettingsHubItem("service", "Сервис", "Обновления, root и память Xray", RayIcons.Terminal,
                                SettingsSearchKeywords.forPage("service")),
                            SettingsHubItem("traffic", "Статистика трафика", "Расход данных, приложения и лимиты", RayIcons.Globe,
                                SettingsSearchKeywords.forPage("traffic")),
                            SettingsHubItem("diagnostics", "Диагностика", "Тест скорости, проверка сервера, журнал Xray", RayIcons.Help,
                                SettingsSearchKeywords.forPage("diagnostics"))
                        )),
                        SettingsHubSection("Справка и информация", listOf(
                            SettingsHubItem("help", "Справка", "Что означают термины: Reality, DoH, kill switch и другие", RayIcons.Help,
                                SettingsSearchKeywords.forPage("help")),
                            SettingsHubItem("about", "О приложении", "Версия, лицензии компонентов, внешние службы", RayIcons.Info,
                                SettingsSearchKeywords.forPage("about"))
                        ))
                    )
                    OutlinedTextField(
                        value = settingsQuery,
                        onValueChange = { settingsQuery = it },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                        singleLine = true,
                        leadingIcon = { Icon(RayIcons.Search, null) },
                        label = { Text(I18n.tr("Поиск настроек")) },
                        trailingIcon = {
                            if (settingsQuery.isNotEmpty()) {
                                IconButton(onClick = { settingsQuery = "" }, modifier = Modifier.size(48.dp)) {
                                    Icon(RayIcons.Close, I18n.tr("Очистить поиск"))
                                }
                            }
                        }
                    )
                    val filteredSections = sections.mapNotNull { section ->
                        val matches = section.items.filter { item ->
                            SettingsSearch.matches(settingsQuery, item.title + " " + I18n.tr(item.title), item.description + " " + I18n.tr(item.description) + " " + item.searchTerms)
                        }
                        if (matches.isEmpty()) null else section.copy(items = matches)
                    }
                    filteredSections.forEach { section ->
                        GroupTitle(section.title)
                        Panel {
                            section.items.forEachIndexed { index, item ->
                                SettingsHubRow(item) { page = item.id }
                                if (index < section.items.lastIndex) {
                                    HorizontalDivider(
                                        Modifier.padding(start = 68.dp, end = 12.dp),
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
                                    )
                                }
                            }
                        }
                    }
                    if (filteredSections.isEmpty()) {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(I18n.tr("Ничего не найдено"), style = MaterialTheme.typography.titleMedium)
                            Text(
                                I18n.tr("Попробуйте другое слово или сбросьте запрос."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            FilledTonalButton(onClick = { settingsQuery = "" }, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Сбросить поиск")) }
                        }
                    }
                } else {
                    when (p) {
                        "protect" -> SettingsProtection()
                        "connect" -> SettingsConnection()
                        "auto" -> SettingsAutomation()
                        "network" -> SettingsNetwork()
                        "look" -> SettingsAppearance()
                        "service" -> SettingsService(0)
                        "traffic" -> SettingsService(1)
                        "diagnostics" -> SettingsService(2)
                        "help" -> SettingsHelp()
                        "about" -> SettingsAbout()
                    }
                }
                if (p == null) {
                    Text(
                        "$BRAND ${remember { appVersion(this@SettingsTab) ?: "" }} · by Lolokeksu · " + I18n.tr("ядро Xray") + " $XRAY_VERSION",
                        Modifier.padding(top = 20.dp, bottom = 24.dp).fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(LocalTabBottom.current))
            }
        }
    }
}

@Composable
private fun SettingsHubRow(item: SettingsHubItem, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.size(32.dp),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainer
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(item.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(21.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(I18n.tr(item.title), style = MaterialTheme.typography.titleMedium)
            Text(I18n.tr(item.description), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Icon(RayIcons.Chevron, contentDescription = null, modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** «Маршруты» — страница настроек: у неё своя прокрутка, поэтому она не лежит внутри общей колонки подстраниц. */
@Composable
private fun MainActivity.RoutesPage(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(horizontal = 16.dp)) { PageHeader("Маршруты", onBack) }
        Box(Modifier.weight(1f)) { RoutingTab(embedded = true) }
    }
}
