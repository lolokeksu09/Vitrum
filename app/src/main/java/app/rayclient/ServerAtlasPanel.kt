package app.rayclient

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun ServerAtlasPanel(geography: CatalogGeography, filter: String, expanded: Boolean,
    onExpand: () -> Unit, onCountry: (String) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    var cellKey by rememberSaveable { mutableStateOf("") }
    var license by rememberSaveable { mutableStateOf(false) }
    Panel(modifier.padding(top = 12.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(role = Role.Button, onClick = onExpand)
            .padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(RayIcons.Globe, null, Modifier.size(26.dp), tint = scheme.primary)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(I18n.tr("Карта серверов"), style = MaterialTheme.typography.titleMedium)
                Text(I18n.tr("Страны") + ": " + geography.countries.size + " · " +
                    I18n.tr("Серверы") + ": " + geography.total,
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            Text(I18n.tr(if (expanded) "Свернуть" else "Подробнее"), style = MaterialTheme.typography.labelMedium,
                color = scheme.primary)
        }
        if (expanded) {
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(I18n.tr("Схема по флагам в названиях. Маркеры не показывают реальные адреса или выходы VPN."),
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(scheme.surfaceContainerHighest)) {
                    val cols = AtlasLayout.columns(maxWidth.value)
                    val clusters = remember(geography.countries, cols) { AtlasLayout.clusters(geography.countries, cols) }
                    val cellWidth = maxWidth / cols
                    val cellHeight = 48.dp
                    Box(Modifier.fillMaxWidth().height(cellHeight * AtlasLayout.ROWS)) {
                        AtlasBackdrop(Modifier.matchParentSize())
                        for (cluster in clusters) {
                            val active = cluster.countries.any { it.code == filter }
                            val label = cluster.countries.joinToString(", ") { Countries.title(it.code, I18n.locale) } +
                                " · " + I18n.tr("Серверы") + ": " + cluster.count
                            Box(Modifier.offset(x = cellWidth * cluster.column, y = cellHeight * cluster.row)
                                .width(cellWidth).height(cellHeight)
                                .semantics { contentDescription = label; selected = active }
                                .clickable(role = Role.Button) {
                                    if (cluster.countries.size == 1) onCountry(cluster.countries.single().code)
                                    else cellKey = cluster.key
                                }, contentAlignment = Alignment.Center) {
                                Box(Modifier.size(36.dp).clip(CircleShape)
                                    .background(if (active || cluster.hasSelected) scheme.primaryContainer else scheme.surface)
                                    .border(1.dp, if (active || cluster.hasSelected) scheme.primary else scheme.outlineVariant, CircleShape),
                                    contentAlignment = Alignment.Center) {
                                    Text(if (cluster.count > 99) "99+" else cluster.count.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (active || cluster.hasSelected) scheme.onPrimaryContainer else scheme.onSurface,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                // Resolve cluster against current snapshot; never retain stale server or link data.
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val cols = AtlasLayout.columns(maxWidth.value)
                    val cluster = remember(geography.countries, cols, cellKey) {
                        AtlasLayout.clusters(geography.countries, cols).firstOrNull { it.key == cellKey }
                    }
                    Column {
                        if (cluster != null && cluster.countries.size > 1) {
                            Text(I18n.tr("Выберите страну"), style = MaterialTheme.typography.titleSmall)
                            // Bounded scroll container for dense clusters, independent of the catalog LazyColumn.
                            Column(Modifier.heightIn(max = 216.dp).verticalScroll(rememberScrollState())) {
                                cluster.countries.forEach { country ->
                                    AtlasCountryRow(country, filter == country.code) { onCountry(country.code) }
                                }
                            }
                        }
                    }
                }
                if (geography.unmapped > 0) Text(I18n.tr("Без маркера на карте") + ": " + geography.unmapped,
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                Text(I18n.tr("Последняя задержка: минимум среди имеющихся успешных замеров, не новый тест."),
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                // Complete accessible country list, including labels without a known atlas coordinate.
                var allCountries by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton({ allCountries = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = geography.countries.isNotEmpty()) {
                        Text(I18n.tr("Выберите страну"))
                    }
                    DropdownMenu(allCountries, { allCountries = false }) {
                        geography.countries.forEach { country ->
                            DropdownMenuItem(text = {
                                AtlasCountryText(country)
                            }, onClick = { allCountries = false; onCountry(country.code) },
                                modifier = Modifier.semantics { selected = filter == country.code })
                        }
                    }
                }
                TextButton({ onCountry("") }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(I18n.tr("Все страны"))
                }
                TextButton({ license = true }, Modifier.heightIn(min = 48.dp)) {
                    Text(I18n.tr("Источник координат"))
                }
            }
        }
    }
    if (license) AlertDialog(onDismissRequest = { license = false },
        title = { Text(I18n.tr("Источник координат")) },
        text = { Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
            Text("Google DSPL · canonical countries sample")
            Text(CountryAtlas.SOURCE, style = MaterialTheme.typography.bodySmall)
            Text(CountryAtlas.LICENSE, style = MaterialTheme.typography.bodySmall)
        } },
        confirmButton = { TextButton({ license = false }) { Text(I18n.tr("Закрыть")) } })
}

@Composable
private fun AtlasCountryText(country: CatalogCountry) {
    Column {
        Text(Countries.flag(country.code) + " " + Countries.title(country.code, I18n.locale))
        Text(I18n.tr("Серверы") + ": " + country.count + " · " +
            (country.bestLastPing?.let { I18n.tr("$it мс") + " · " + country.measured + "/" + country.count }
                ?: I18n.tr("Нет данных")),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AtlasCountryRow(country: CatalogCountry, active: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
        .semantics { selected = active }.clickable(role = Role.Button, onClick = onClick)
        .padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { AtlasCountryText(country) }
        if (active) Icon(RayIcons.Check, null, tint = MaterialTheme.colorScheme.primary)
    }
}

/** Hand-drawn schematic continents. No boundaries or assertion of territorial status. */
@Composable
private fun AtlasBackdrop(modifier: Modifier = Modifier) {
    val land = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f)
    val line = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    Canvas(modifier) {
        fun polygon(vararg points: Pair<Float, Float>) {
            val p = Path()
            points.forEachIndexed { index, (x, y) ->
                if (index == 0) p.moveTo(x * size.width, y * size.height)
                else p.lineTo(x * size.width, y * size.height)
            }
            p.close()
            drawPath(p, land)
        }
        for (i in 1..5) {
            val x = size.width * i / 6f
            drawLine(line, Offset(x, 0f), Offset(x, size.height))
        }
        for (i in 1..3) {
            val y = size.height * i / 4f
            drawLine(line, Offset(0f, y), Offset(size.width, y))
        }
        polygon(0.02f to 0.13f, 0.13f to 0.08f, 0.28f to 0.13f, 0.34f to 0.22f,
            0.30f to 0.37f, 0.24f to 0.43f, 0.25f to 0.54f, 0.18f to 0.45f,
            0.12f to 0.32f, 0.04f to 0.26f)
        polygon(0.25f to 0.48f, 0.33f to 0.49f, 0.40f to 0.60f, 0.36f to 0.73f,
            0.30f to 0.86f, 0.27f to 0.68f)
        polygon(0.30f to 0.08f, 0.39f to 0.05f, 0.42f to 0.12f, 0.35f to 0.23f)
        polygon(0.45f to 0.29f, 0.48f to 0.15f, 0.66f to 0.10f, 0.88f to 0.13f,
            0.98f to 0.23f, 0.92f to 0.37f, 0.82f to 0.43f, 0.78f to 0.57f,
            0.72f to 0.48f, 0.65f to 0.55f, 0.59f to 0.39f, 0.52f to 0.37f)
        polygon(0.44f to 0.39f, 0.58f to 0.38f, 0.64f to 0.49f, 0.57f to 0.72f,
            0.51f to 0.68f, 0.46f to 0.54f)
        polygon(0.78f to 0.64f, 0.89f to 0.61f, 0.94f to 0.74f, 0.84f to 0.78f)
        polygon(0.93f to 0.76f, 0.96f to 0.73f, 0.97f to 0.81f, 0.95f to 0.84f)
        polygon(0f to 0.91f, 0.25f to 0.88f, 0.55f to 0.93f, 0.75f to 0.90f, 1f to 0.92f,
            1f to 1f, 0f to 1f)
    }
}
