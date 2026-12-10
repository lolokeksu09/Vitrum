package app.rayclient

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Compact catalog entry. The map is a destination, not an expanding list header. */
@Composable
internal fun ServerAtlasLauncher(geography: CatalogGeography, filter: String, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Panel(Modifier.padding(top = 8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = VitrumVisualTokens.TOUCH_MIN.dp)
            .clickable(role = Role.Button, onClick = onOpen).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(VitrumVisualTokens.INLINE_GAP.dp)) {
            Icon(RayIcons.Globe, null, Modifier.size(22.dp), tint = scheme.primary)
            Column(Modifier.weight(1f)) {
                Text(I18n.tr("Карта серверов"), style = MaterialTheme.typography.titleSmall)
                Text(I18n.tr("Страны") + ": " + geography.countries.size + " · " +
                    I18n.tr("Серверы") + ": " + geography.total,
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                if (filter.isNotEmpty()) Text(Countries.flag(filter) + " " + Countries.title(filter, I18n.locale),
                    style = MaterialTheme.typography.labelMedium, color = scheme.primary)
            }
            Icon(RayIcons.Chevron, null, Modifier.size(20.dp), tint = scheme.onSurfaceVariant)
        }
    }
}

/** Fullscreen, offline atlas. All countries have accessible rows even without a map point. */
@Composable
internal fun ServerAtlasDialog(geography: CatalogGeography, filter: String,
                              onDismiss: () -> Unit, onCountry: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var membershipKey by rememberSaveable { mutableStateOf("") }
    var license by rememberSaveable { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = scheme.background) {
            EdgeToEdgeDialog()
            Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
                contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = VitrumAdaptiveLayout.HOME_MAX_WIDTH_DP.dp).fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = VitrumVisualTokens.PAGE_GUTTER.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(I18n.tr("Карта серверов"), Modifier.weight(1f).semantics { heading() },
                            style = MaterialTheme.typography.headlineSmall)
                        IconButton(onDismiss, Modifier.size(VitrumVisualTokens.TOUCH_MIN.dp)) {
                            Icon(RayIcons.Close, I18n.tr("Закрыть"))
                        }
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)
                        .padding(horizontal = VitrumVisualTokens.PAGE_GUTTER.dp)) {
                        val columns = AtlasLayout.columns(maxWidth.value)
                        val rows = AtlasLayout.rows(maxWidth.value)
                        val clusters = remember(geography.countries, columns, rows) {
                            AtlasLayout.clusters(geography.countries, columns, rows)
                        }
                        val activeCluster = atlasClusterSelection(clusters, membershipKey)
                        LaunchedEffect(membershipKey, activeCluster?.membershipKey) {
                            if (membershipKey.isNotEmpty() && activeCluster == null) membershipKey = ""
                        }
                        val visibleCountries = activeCluster?.countries ?: geography.countries
                        LazyColumn(Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                Text(I18n.tr("Схема по флагам в названиях. Маркеры не показывают реальные адреса или выходы VPN."),
                                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            }
                            item {
                                AtlasMap(clusters, columns, rows, filter, activeCluster?.membershipKey) { cluster ->
                                    if (cluster.countries.size == 1) onCountry(cluster.countries.single().code)
                                    else membershipKey = if (activeCluster?.membershipKey == cluster.membershipKey) "" else cluster.membershipKey
                                }
                            }
                            item {
                                Text(I18n.tr("Страны") + ": " + geography.countries.size + " · " +
                                    I18n.tr("Серверы") + ": " + geography.total,
                                    style = MaterialTheme.typography.titleMedium)
                                if (geography.unmapped > 0) Text(I18n.tr("Без маркера на карте") + ": " + geography.unmapped,
                                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                                Text(I18n.tr("Последняя задержка: минимум среди имеющихся успешных замеров, не новый тест."),
                                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            }
                            item {
                                if (activeCluster != null) {
                                    TextButton({ membershipKey = "" }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                        Text(I18n.tr("Показать все страны"))
                                    }
                                }
                                OutlinedButton({ onCountry("") }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                    Text(I18n.tr("Все страны"))
                                }
                                Text(I18n.tr("Выберите страну"), Modifier.padding(top = 8.dp).semantics { heading() },
                                    style = MaterialTheme.typography.titleMedium)
                                if (visibleCountries.isEmpty()) Text(I18n.tr("Нет данных"),
                                    style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                            }
                            items(visibleCountries, key = { it.code }, contentType = { "atlas-country" }) { country ->
                                AtlasCountryRow(country, filter == country.code) { onCountry(country.code) }
                            }
                            item {
                                TextButton({ license = true }, Modifier.heightIn(min = 48.dp)) {
                                    Text(I18n.tr("Источник координат"))
                                }
                            }
                        }
                    }
                }
            }
        }
        if (license) AlertDialog(onDismissRequest = { license = false },
            title = { Text(I18n.tr("Источник координат")) },
            text = { Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                Text("Natural Earth · 1:110m land · public domain")
                Text("https://www.naturalearthdata.com/about/terms-of-use/", style = MaterialTheme.typography.bodySmall)
                Text("Google DSPL · canonical countries sample", Modifier.padding(top = 8.dp))
                Text(CountryAtlas.SOURCE, style = MaterialTheme.typography.bodySmall)
                Text(CountryAtlas.LICENSE, style = MaterialTheme.typography.bodySmall)
            } },
            confirmButton = { TextButton({ license = false }) { Text(I18n.tr("Закрыть")) } })
    }
}

@Composable
private fun AtlasMap(clusters: List<AtlasCluster>, columns: Int, rows: Int, filter: String,
                     activeMembership: String?, onCluster: (AtlasCluster) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(VitrumVisualTokens.PANEL_RADIUS.dp))
        .background(scheme.surfaceContainerHighest)) {
        val cellWidth = maxWidth / columns
        val mapHeight = (maxWidth / 2).coerceAtLeast(48.dp)
        val cellHeight = mapHeight / rows
        val markerSize = minOf(cellWidth, cellHeight,
            if (LocalDensity.current.fontScale >= 1.3f) 48.dp else 36.dp)
        Box(Modifier.fillMaxWidth().height(mapHeight)) {
            // Real public-domain land geometry, same equirectangular projection as CountryAtlas.
            // No political borders or online tile requests.
            Image(painterResource(R.drawable.atlas_land_110m), null, Modifier.matchParentSize(),
                contentScale = ContentScale.FillBounds,
                colorFilter = ColorFilter.tint(scheme.onSurfaceVariant.copy(alpha = 0.30f)))
            for (cluster in clusters) {
                val filtered = cluster.countries.any { it.code == filter }
                val expanded = activeMembership == cluster.membershipKey
                val label = cluster.countries.joinToString(", ") { Countries.title(it.code, I18n.locale) } +
                    " · " + I18n.tr("Серверы") + ": " + cluster.count
                Box(Modifier.offset(x = cellWidth * cluster.column, y = cellHeight * cluster.row)
                    .width(cellWidth).height(cellHeight)
                    .semantics { contentDescription = label; selected = filtered || expanded }
                    .clickable(role = Role.Button) { onCluster(cluster) }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(markerSize).clip(CircleShape)
                        .background(if (filtered || expanded) scheme.primaryContainer else scheme.surface)
                        .border(if (filtered || expanded || cluster.hasSelected) 2.dp else 1.dp,
                            if (filtered || expanded || cluster.hasSelected) scheme.primary else scheme.outline,
                            CircleShape),
                        contentAlignment = Alignment.Center) {
                        Text(if (cluster.count > 99) "99+" else cluster.count.toString(),
                            Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.labelSmall,
                            color = if (filtered || expanded) scheme.onPrimaryContainer else scheme.onSurface,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun AtlasCountryRow(country: CatalogCountry, active: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Panel {
        Row(Modifier.fillMaxWidth().heightIn(min = VitrumVisualTokens.TOUCH_MIN.dp)
            .semantics { selected = active }.clickable(role = Role.Button, onClick = onClick)
            .background(if (active) scheme.primaryContainer else scheme.surfaceContainerLow)
            .padding(VitrumVisualTokens.CONTENT_PADDING.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(VitrumVisualTokens.INLINE_GAP.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(Countries.flag(country.code) + " " + Countries.title(country.code, I18n.locale),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (active) scheme.onPrimaryContainer else scheme.onSurface)
                Text(I18n.tr("Серверы") + ": " + country.count + " · " +
                    (country.bestLastPing?.let { I18n.tr("$it мс") + " · " + country.measured + "/" + country.count }
                        ?: I18n.tr("Нет данных")), style = MaterialTheme.typography.bodySmall,
                    color = if (active) scheme.onPrimaryContainer else scheme.onSurfaceVariant)
            }
            if (active) Icon(RayIcons.Check, null, tint = scheme.primary)
            else Icon(RayIcons.Chevron, null, tint = scheme.onSurfaceVariant)
        }
    }
}
