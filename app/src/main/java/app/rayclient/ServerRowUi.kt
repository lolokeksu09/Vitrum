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
        row.rating?.let { rating ->
            Text(I18n.tr("HTTP-рейтинг: {0}/100".replace("{0}", (rating.score() * 100).roundToInt().toString())),
                style = MaterialTheme.typography.labelMedium, color = supportingColor)
            Text(I18n.tr("Проверок за 6 ч: {0} из {1}".replace("{0}", rating.recentCount.toString())
                .replace("{1}", rating.count.toString())), style = MaterialTheme.typography.labelSmall, color = supportingColor)
        }
    }
}
