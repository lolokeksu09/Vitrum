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

/** The preview owns only transient input and icon resources; the ViewModel owns the route explanation. */
@Composable
internal fun RoutingPreviewDialog(packageManager: PackageManager, ui: RoutingUiState,
                                  explain: (String, String, Int?, String) -> RouteExplanation,
                                  onDismiss: () -> Unit) {
    var routeQuery by remember { mutableStateOf("") }
    var routeCandidate by remember { mutableStateOf<String?>(null) }
    var routeTarget by remember { mutableStateOf("") }
    var routePort by remember { mutableStateOf("") }
    var routeProtocol by remember { mutableStateOf("tcp") }
    var routeResult by remember(ui) { mutableStateOf<RouteExplanation?>(null) }
    var routeApps by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var routeAppsFailed by remember { mutableStateOf(false) }
    var routeShowPackages by remember { mutableStateOf(false) }
    val routeIcons = remember(packageManager) { RoutingAppIconCache(packageManager) }
    DisposableEffect(routeIcons) { onDispose { routeIcons.close() } }
    LaunchedEffect(packageManager) {
        try { routeApps = loadRoutingApps(packageManager) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { routeAppsFailed = true }
    }
    RoutingAppsFrame(
        title = "Маршрут приложения · по настройкам",
        onDismiss = onDismiss,
        actions = { TextButton(onDismiss, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Закрыть")) } }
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
                    routeResult = explain(pkg, routeTarget, routePort.toIntOrNull(), routeProtocol)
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
}
