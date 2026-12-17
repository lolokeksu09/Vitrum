@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package app.rayclient

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Detached draft UI; the repository alone validates ownership and persists. */
@Composable
internal fun RoutingRuleDraftDialog(initial: RoutingRuleDraft, model: RoutingViewModel, onDismiss: () -> Unit) {
    var draft by remember(initial) { mutableStateOf(initial) }
    var editing by remember(initial) { mutableStateOf<Int?>(null) }
    var kind by remember { mutableIntStateOf(0) }
    var action by remember { mutableIntStateOf(0) }
    var value by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var protocol by remember { mutableStateOf("tcp") }
    var comparison by remember { mutableStateOf<RoutingDraftComparison?>(null) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var stale by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val kinds = listOf("Домены", "IP", "Порты")
    val actions = listOf("Через VPN", "Напрямую", "Блокировать")
    val controls = !busy && !stale
    val canEdit = controls && editing == null
    fun update(next: RoutingRuleDraft) {
        draft = next
        comparison = null
        error = ""
    }
    fun beginEdit(index: Int) {
        val row = draft.rules.getOrNull(index)
        kind = row?.kind ?: 0
        action = row?.action ?: 0
        value = row?.value.orEmpty()
        editing = index
        error = ""
    }
    fun staleDraft() {
        stale = true
        comparison = null
        error = "Профиль или правила изменились. Откройте черновик заново."
    }
    val close = { if (!saving) onDismiss() }
    RoutingAppsFrame(
        title = "Черновик маршрутизации",
        onDismiss = close,
        actions = {
            TextButton(close, enabled = !saving, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(I18n.tr("Отмена"))
            }
            Button(onClick = {
                val submitted = draft
                busy = true
                saving = true
                error = ""
                scope.launch {
                    try {
                        when (model.commitRuleDraft(submitted)) {
                            RoutingDraftCommit.APPLIED -> onDismiss()
                            RoutingDraftCommit.STALE -> staleDraft()
                            RoutingDraftCommit.INVALID -> error = "Проверьте формат правил и метки геобаз."
                            RoutingDraftCommit.SAVE_FAILED -> error = "Не удалось сохранить профиль: изменения отменены"
                        }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = "Не удалось сохранить профиль: изменения отменены" }
                    finally { busy = false; saving = false }
                }
            }, enabled = canEdit && draft.changed, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(I18n.tr("Применить"))
            }
        }
    ) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text(I18n.tr("Изменения остаются в черновике до применения. Отмена не меняет профиль и не перезапускает VPN."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                if (error.isNotEmpty()) Text(I18n.tr(error), color = MaterialTheme.colorScheme.error)
                Text(I18n.tr("Правила"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                TextButton({ beginEdit(-1) }, enabled = canEdit && draft.rules.size < RoutingRuleDraft.MAX_RULES,
                    modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Новое правило")) }
            }
            if (editing != null) item {
                Panel {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(I18n.tr("Правило"), style = MaterialTheme.typography.titleSmall)
                        Segmented(kinds.map(I18n::tr), kind) { if (controls) kind = it }
                        Segmented(actions.map(I18n::tr), action) { if (controls) action = it }
                        OutlinedTextField(value, { value = it.take(RoutingRuleDraft.MAX_VALUE); error = "" },
                            Modifier.fillMaxWidth(), minLines = 2, enabled = controls,
                            label = { Text(I18n.tr(kinds[kind])) })
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton({
                                val index = editing ?: return@FilledTonalButton
                                val rule = Rule(kind, value.trim(), action, draft.rules.getOrNull(index)?.enabled ?: true)
                                if (RoutingRuleDraft.valid(rule)) {
                                    update(draft.put(index, rule))
                                    editing = null
                                } else error = "Проверьте формат правил и метки геобаз."
                            }, enabled = controls, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("В черновик")) }
                            TextButton({ editing = null; error = "" }, enabled = controls,
                                modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Отмена")) }
                        }
                    }
                }
            }
            itemsIndexed(draft.rules) { index, rule ->
                Panel {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${index + 1}. ${rule.value}", style = MaterialTheme.typography.bodyMedium)
                        Text(I18n.tr(kinds.getOrElse(rule.kind) { "?" }) + " · " +
                            I18n.tr(actions.getOrElse(rule.action) { "?" }) +
                            if (rule.enabled) "" else " · " + I18n.tr("выкл"),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton({ beginEdit(index) }, enabled = canEdit, modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Изменить")) }
                            TextButton({ update(draft.toggle(index)) }, enabled = canEdit, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(I18n.tr(if (rule.enabled) "Выключить" else "Включить"))
                            }
                            TextButton({ update(draft.move(index, -1)) }, enabled = canEdit && index > 0,
                                modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Выше")) }
                            TextButton({ update(draft.move(index, 1)) }, enabled = canEdit && index < draft.rules.lastIndex,
                                modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Ниже")) }
                            TextButton({ update(draft.remove(index)) }, enabled = canEdit,
                                modifier = Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Удалить"), color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
            item {
                Text(I18n.tr("Прочий трафик"), style = MaterialTheme.typography.titleMedium)
                Segmented(actions.map(I18n::tr), draft.defaultAction) { if (canEdit) update(draft.setDefault(it)) }
                if (draft.defaultAction == 1) Text(I18n.tr("Без совпавшего правила трафик пойдёт напрямую, с вашим обычным IP."),
                    color = Pal.Amber, style = MaterialTheme.typography.bodySmall)
                if (draft.defaultAction == 2) Text(I18n.tr("Без совпавшего правила трафик будет заблокирован."),
                    color = Pal.Amber, style = MaterialTheme.typography.bodySmall)
            }
            item {
                Text(I18n.tr("Сравнение маршрутов"), style = MaterialTheme.typography.titleMedium)
                Text(I18n.tr("Прогноз только для трафика внутри VPN TUN. Исключения приложений и реальный трафик не проверяются."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(target, { target = it.take(512); comparison = null }, Modifier.fillMaxWidth(),
                    singleLine = true, enabled = canEdit, label = { Text(I18n.tr("Домен или IP-адрес")) })
                OutlinedTextField(port, { port = it.filter(Char::isDigit).take(5); comparison = null },
                    Modifier.fillMaxWidth(), singleLine = true, enabled = canEdit,
                    label = { Text(I18n.tr("Порт (необязательно)")) })
                Segmented(listOf("TCP", "UDP"), if (protocol == "tcp") 0 else 1) {
                    if (canEdit) { protocol = if (it == 0) "tcp" else "udp"; comparison = null }
                }
                val validPort = port.isBlank() || port.toIntOrNull()?.let { it in 1..65535 } == true
                if (!validPort) Text(I18n.tr("Порт вне диапазона 1–65535."), color = Pal.Red)
                FilledTonalButton({
                    val submitted = draft
                    busy = true
                    comparison = null
                    error = ""
                    scope.launch {
                        try {
                            val result = model.compareRuleDraft(submitted, target, port.toIntOrNull(), protocol)
                            if (result == null) staleDraft() else comparison = result
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { error = "Не удалось сравнить маршруты." }
                        finally { busy = false }
                    }
                }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = canEdit && validPort && target.isNotBlank()) {
                    Text(I18n.tr("Сравнить маршруты"))
                }
                comparison?.let {
                    Text(I18n.tr("Сохранённые правила"), style = MaterialTheme.typography.titleSmall)
                    RouteExplanationFlow(it.saved)
                    Text(I18n.tr("Правила черновика"), style = MaterialTheme.typography.titleSmall)
                    RouteExplanationFlow(it.proposed)
                }
                Text(I18n.tr("DNS IPv4: UNKNOWN · DNS IPv6: UNKNOWN · реальный трафик: UNKNOWN"),
                    color = Pal.Amber, style = MaterialTheme.typography.bodySmall)
                Text(I18n.tr("Изменения применяются при следующем подключении."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
