package app.rayclient

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

@Composable
internal fun MainActivity.SettingsHelp() {
    // Search is transient: do not persist arbitrary typed text in a saved-state Bundle.
    var query by remember { mutableStateOf("") }
    var categoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var topicId by rememberSaveable { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current
    val results = HelpCatalog.search(query, I18n::translate)

    fun changeQuery(value: String) {
        if (query != value) {
            query = value
            topicId = null
        }
    }

    Column(Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(VitrumVisualTokens.SECTION_GAP.dp)) {
        OutlinedTextField(query, ::changeQuery, Modifier.fillMaxWidth(), singleLine = true,
            leadingIcon = { Icon(RayIcons.Search, null) },
            label = { Text(I18n.tr("Поиск по справке")) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton({ changeQuery("") }, Modifier.size(48.dp)) {
                    Icon(RayIcons.Close, I18n.tr("Очистить поиск"))
                }
            })
        if (query.isBlank()) {
            Panel {
                HelpCategory.entries.forEachIndexed { index, category ->
                    val topics = HelpCatalog.topics.filter { it.category == category }
                    val expanded = categoryId == category.name
                    HelpDisclosureRow(category.title, expanded,
                        subtitle = I18n.tr("Терминов: ${topics.size}"),
                        leading = {
                            val icon = when (category) {
                                HelpCategory.CONNECTION -> RayIcons.Plug
                                HelpCategory.PROTECTION -> RayIcons.Shield
                                HelpCategory.ROUTING -> RayIcons.Route
                                HelpCategory.DIAGNOSTICS -> RayIcons.Gauge
                            }
                            Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                        },
                        onClick = {
                            focus.clearFocus()
                            categoryId = HelpCatalog.toggle(categoryId, category.name)
                            topicId = null
                        })
                    if (expanded) Column(Modifier.fillMaxWidth().padding(start = 12.dp, bottom = 8.dp)) {
                        topics.forEach { topic ->
                            HelpTopicRow(topic, topicId == topic.id) {
                                topicId = HelpCatalog.toggle(topicId, topic.id)
                            }
                        }
                    }
                    if (index < HelpCategory.entries.lastIndex) HelpDivider()
                }
            }
        } else {
            Text(I18n.tr("Найдено терминов: ${results.size}"),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (results.isEmpty()) Panel {
                Column(Modifier.padding(VitrumVisualTokens.CONTENT_PADDING.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(I18n.tr("Ничего не найдено"), style = MaterialTheme.typography.titleMedium)
                    FilledTonalButton({ changeQuery(""); focus.clearFocus() }, Modifier.heightIn(min = 48.dp)) {
                        Text(I18n.tr("Сбросить поиск"))
                    }
                }
            } else Panel {
                results.forEachIndexed { index, topic ->
                    HelpTopicRow(topic, topicId == topic.id) {
                        focus.clearFocus()
                        topicId = HelpCatalog.toggle(topicId, topic.id)
                    }
                    if (index < results.lastIndex) HelpDivider()
                }
            }
        }
    }
}

@Composable
private fun HelpDivider() {
    HorizontalDivider(Modifier.padding(horizontal = VitrumVisualTokens.CONTENT_PADDING.dp),
        color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun HelpTopicRow(topic: HelpTopic, expanded: Boolean, onClick: () -> Unit) {
    HelpDisclosureRow(topic.term, expanded, onClick = onClick)
    if (expanded) Text(I18n.tr(topic.text),
        Modifier.fillMaxWidth().padding(horizontal = VitrumVisualTokens.CONTENT_PADDING.dp).padding(bottom = 14.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun HelpDisclosureRow(title: String, expanded: Boolean, subtitle: String? = null,
                              leading: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = VitrumVisualTokens.TOUCH_MIN.dp)
        .semantics { stateDescription = I18n.tr(if (expanded) "Развёрнуто" else "Свёрнуто") }
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = VitrumVisualTokens.CONTENT_PADDING.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        leading?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(I18n.tr(title), style = MaterialTheme.typography.titleSmall)
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Icon(RayIcons.Chevron, null, Modifier.size(20.dp).rotate(if (expanded) 90f else 0f),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
