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

/** Presentation-only disclosure. Opening a group never invokes a routing action. */
@Composable
internal fun RoutingAdvancedSection(title: String, summary: String, expanded: Boolean,
                                   onToggle: () -> Unit, help: String? = null,
                                   content: @Composable () -> Unit) {
    var showHelp by remember { mutableStateOf(false) }
    Panel(Modifier.padding(bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = VitrumVisualTokens.TOUCH_MIN.dp)
                .semantics { stateDescription = I18n.tr(if (expanded) "Развёрнуто" else "Свёрнуто") }
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = VitrumVisualTokens.CONTENT_PADDING.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(I18n.tr(title), style = MaterialTheme.typography.titleSmall)
                    Text(summary, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(RayIcons.Chevron, null, Modifier.size(20.dp).rotate(if (expanded) 90f else 0f),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (help != null) IconButton({ showHelp = true }, Modifier.size(48.dp)) {
                Icon(RayIcons.Info, I18n.tr("Справка") + ": " + I18n.tr(title), Modifier.size(17.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (expanded) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            content()
        }
    }
    if (showHelp && help != null) RayInfoDialog(
        title = I18n.tr(title), message = I18n.tr(help), onDismiss = { showHelp = false })
}

/** Slot keys remain unique even for duplicate values. Menu state belongs to the actual Rule reference,
 * not another equal rule occupying the same list position after a reorder or refresh. */
internal class RoutingRuleIdentity(private val rule: Rule) {
    override fun equals(other: Any?): Boolean = other is RoutingRuleIdentity && other.rule === rule
    override fun hashCode(): Int = System.identityHashCode(rule)
}

/** A continuous panel assembled from independently lazy rows. Interior rows draw only side outlines;
 * the first and last segments retain the design-system corner radii. */
@Composable
internal fun RoutingRuleSegment(first: Boolean, last: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val corner = CornerSize(0.dp)
    val large = MaterialTheme.shapes.large
    val shape = large.copy(
        topStart = if (first) large.topStart else corner,
        topEnd = if (first) large.topEnd else corner,
        bottomStart = if (last) large.bottomStart else corner,
        bottomEnd = if (last) large.bottomEnd else corner
    )
    val outline = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f)
    val edge = if (first || last) Modifier.border(1.dp, outline, shape) else Modifier.drawBehind {
        val width = 1.dp.toPx()
        drawLine(outline, androidx.compose.ui.geometry.Offset(width / 2, 0f),
            androidx.compose.ui.geometry.Offset(width / 2, size.height), strokeWidth = width)
        drawLine(outline, androidx.compose.ui.geometry.Offset(size.width - width / 2, 0f),
            androidx.compose.ui.geometry.Offset(size.width - width / 2, size.height), strokeWidth = width)
    }
    Column(Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerLow).then(edge),
        content = content)
}
