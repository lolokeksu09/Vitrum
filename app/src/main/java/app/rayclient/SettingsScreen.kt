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

@Composable
internal fun MainActivity.SettingsTab() {
    var pageId by rememberSaveable { mutableStateOf(if (Demo.active) SettingsCatalog.resolve(Demo.settingsPage)?.id else null) }
    var settingsQuery by rememberSaveable { mutableStateOf(if (Demo.active) Demo.settingsQuery else "") }
    var fromProtection by rememberSaveable { mutableStateOf(false) }
    val page = SettingsCatalog.resolve(pageId)
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val hubScroll = rememberScrollState()
    LaunchedEffect(settingsQuery) { hubScroll.scrollTo(0) }
    fun open(destination: SettingsDestination, nested: Boolean = false) {
        focus.clearFocus()
        fromProtection = nested
        pageId = destination.id
    }
    fun back() {
        focus.clearFocus()
        if (page == SettingsDestination.DATA && fromProtection) {
            fromProtection = false
            pageId = SettingsDestination.PROTECT.id
        } else if (page != null) {
            fromProtection = false
            pageId = null
        } else settingsQuery = ""
    }
    BackHandler(enabled = page != null || settingsQuery.isNotBlank()) { back() }
    AnimatedContent(page, transitionSpec = {
        fadeIn(tween(120)) togetherWith fadeOut(tween(100))
    }, label = "settingsPage") { p ->
        if (p == SettingsDestination.ROUTES) RoutesPage { back() }
        else Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = VitrumAdaptiveLayout.HOME_MAX_WIDTH_DP.dp).fillMaxSize()
                .padding(horizontal = VitrumVisualTokens.PAGE_GUTTER.dp)) {
                if (p != null) PageHeader(p.title, { back() })
                val scroll = if (p == null) hubScroll else rememberScrollState()
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll)) {
                    if (p == null) {
                        RayScreenHeader("Настройки", Modifier.padding(top = 12.dp, bottom = 8.dp))
                        OutlinedTextField(settingsQuery, { settingsQuery = it },
                            Modifier.fillMaxWidth().padding(bottom = 4.dp), singleLine = true,
                            leadingIcon = { Icon(RayIcons.Search, null) },
                            label = { Text(I18n.tr("Поиск настроек")) },
                            trailingIcon = {
                                if (settingsQuery.isNotEmpty()) IconButton({ settingsQuery = "" }, Modifier.size(48.dp)) {
                                    Icon(RayIcons.Close, I18n.tr("Очистить поиск"))
                                }
                            })
                        val results = SettingsCatalog.search(settingsQuery, I18n::translate)
                        if (settingsQuery.isBlank()) {
                            SettingsGroup.entries.forEach { group ->
                                HomeSectionHeading(group.title, Modifier.padding(top = 16.dp, bottom = 6.dp, start = 4.dp))
                                SettingsRows(results.filter { it.group == group }, false) { open(it) }
                            }
                        } else if (results.isNotEmpty()) {
                            HomeSectionHeading("Результаты поиска", Modifier.padding(top = 12.dp, bottom = 4.dp))
                            Text(I18n.tr("Найдено разделов: ${results.size}"), Modifier.padding(bottom = 8.dp),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            SettingsRows(results, true) { open(it) }
                        } else {
                            Column(Modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(I18n.tr("Ничего не найдено"), style = MaterialTheme.typography.titleMedium)
                                Text(I18n.tr("Попробуйте другое слово или сбросьте запрос."),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center)
                                FilledTonalButton({ settingsQuery = "" }, Modifier.heightIn(min = 48.dp)) {
                                    Text(I18n.tr("Сбросить поиск"))
                                }
                            }
                        }
                        if (settingsQuery.isBlank()) Text(
                            "$BRAND ${remember { appVersion(this@SettingsTab) ?: "" }} · by Lolokeksu · " + I18n.tr("ядро Xray") + " $XRAY_VERSION",
                            Modifier.padding(top = 20.dp, bottom = 24.dp).fillMaxWidth(),
                            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else when (p) {
                        SettingsDestination.PROTECT -> SettingsProtection { open(SettingsDestination.DATA, true) }
                        SettingsDestination.CONNECT -> SettingsConnection()
                        SettingsDestination.AUTO -> SettingsAutomation()
                        SettingsDestination.NETWORK -> SettingsNetwork()
                        SettingsDestination.LOOK -> SettingsAppearance()
                        SettingsDestination.DATA -> SettingsData()
                        SettingsDestination.SERVICE -> SettingsService(0)
                        SettingsDestination.TRAFFIC -> SettingsService(1)
                        SettingsDestination.DIAGNOSTICS -> SettingsService(2)
                        SettingsDestination.HELP -> SettingsHelp()
                        SettingsDestination.ABOUT -> SettingsAbout()
                        SettingsDestination.ROUTES -> Unit
                    }
                    Spacer(Modifier.height(LocalTabBottom.current + VitrumVisualTokens.SECTION_GAP.dp))
                }
            }
        }
    }
}

@Composable
private fun SettingsRows(items: List<SettingsDestination>, showGroup: Boolean, onOpen: (SettingsDestination) -> Unit) {
    Panel {
        items.forEachIndexed { index, item ->
            SettingsHubRow(item, showGroup) { onOpen(item) }
            if (index < items.lastIndex) HorizontalDivider(
                Modifier.padding(start = 56.dp, end = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

private fun settingsIcon(item: SettingsDestination): ImageVector = when (item) {
    SettingsDestination.CONNECT -> RayIcons.Plug
    SettingsDestination.AUTO -> RayIcons.Bolt
    SettingsDestination.NETWORK, SettingsDestination.TRAFFIC -> RayIcons.Globe
    SettingsDestination.PROTECT -> RayIcons.Shield
    SettingsDestination.ROUTES -> RayIcons.Route
    SettingsDestination.LOOK -> RayIcons.Palette
    SettingsDestination.DATA, SettingsDestination.SERVICE -> RayIcons.Terminal
    SettingsDestination.DIAGNOSTICS, SettingsDestination.HELP -> RayIcons.Help
    SettingsDestination.ABOUT -> RayIcons.Info
}

@Composable
private fun SettingsHubRow(item: SettingsDestination, showGroup: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 60.dp)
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
                Icon(settingsIcon(item), contentDescription = null, tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(21.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(I18n.tr(item.title), style = MaterialTheme.typography.titleSmall)
            if (showGroup) Text(I18n.tr(item.group.title), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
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
