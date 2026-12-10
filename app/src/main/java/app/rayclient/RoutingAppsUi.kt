package app.rayclient

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Same launcher-package inventory as the original picker; no new permissions. */
internal suspend fun loadRoutingApps(pm: PackageManager): List<Pair<String, String>> =
    withContext(Dispatchers.IO) {
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL)
            .map { (it.loadLabel(pm)?.toString() ?: it.activityInfo.packageName) to it.activityInfo.packageName }
            .distinctBy { it.second }.sortedBy { it.first.lowercase() }
    }

/** Dialog-local byte-bounded cache. Never recycle images still used by a visible row. */
internal class RoutingAppIconCache(private val pm: PackageManager) {
    private data class Entry(val image: ImageBitmap, val allocationBytes: Int)
    private val lock = Any()
    private var closed = false
    private val cache = object : LruCache<String, Entry>(RoutingIconBudget.MAX_BYTES) {
        override fun sizeOf(key: String, value: Entry): Int = RoutingIconBudget.charge(value.allocationBytes)
    }

    fun close() = synchronized(lock) {
        closed = true
        cache.evictAll()
    }

    suspend fun load(pkg: String, size: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        val px = size.coerceIn(36, 144)
        val key = "$pkg@$px"
        synchronized(lock) {
            if (closed) return@withContext null
            cache.get(key)?.let { return@withContext it.image }
        }
        try {
            val drawable = pm.getApplicationIcon(pkg).mutate()
            val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, px, px)
            drawable.draw(Canvas(bitmap))
            val entry = Entry(bitmap.asImageBitmap(), bitmap.allocationByteCount)
            synchronized(lock) {
                if (closed) null
                else cache.get(key)?.image ?: entry.image.also { cache.put(key, entry) }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { null }
    }
}

@Composable
private fun RoutingAppIcon(label: String, pkg: String, cache: RoutingAppIconCache) {
    val size = with(LocalDensity.current) { 40.dp.roundToPx() }
    val bitmap by produceState<ImageBitmap?>(null, cache, pkg, size) {
        value = null
        value = cache.load(pkg, size)
    }
    val image = bitmap
    if (image != null) Image(image, contentDescription = null, modifier = Modifier.size(40.dp))
    else Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center) {
        Text(label.take(1).uppercase(), style = MaterialTheme.typography.titleMedium)
    }
}

/** Shared row for both selection and route prediction. Package ID remains searchable. */
@Composable
internal fun RoutingAppRow(name: String, pkg: String, icons: RoutingAppIconCache, showPackage: Boolean,
                           checked: Boolean? = null, onToggle: ((Boolean) -> Unit)? = null,
                           onClick: (() -> Unit)? = null) {
    val action = when {
        checked != null && onToggle != null -> Modifier.toggleable(checked, role = Role.Checkbox, onValueChange = onToggle)
        onClick != null -> Modifier.clickable(role = Role.Button, onClick = onClick)
        else -> Modifier
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).then(action).padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        RoutingAppIcon(name, pkg, icons)
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            if (showPackage) Text(pkg, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (checked != null) Checkbox(checked, onCheckedChange = null)
        else if (onClick != null) Icon(RayIcons.Chevron, null, Modifier.size(20.dp))
    }
}

/** Full-window dialog with a bounded content width and a persistent action area. */
@Composable
internal fun RoutingAppsFrame(title: String, onDismiss: () -> Unit,
                              actions: @Composable RowScope.() -> Unit,
                              content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            EdgeToEdgeDialog()
            Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = VitrumAdaptiveLayout.HOME_MAX_WIDTH_DP.dp).fillMaxSize()
                    .padding(horizontal = VitrumVisualTokens.PAGE_GUTTER.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onDismiss, Modifier.size(48.dp)) { Icon(RayIcons.Back, I18n.tr("Закрыть")) }
                        Text(I18n.tr(title), Modifier.weight(1f).semantics { heading() },
                            style = MaterialTheme.typography.headlineSmall)
                    }
                    Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically, content = actions)
                }
            }
        }
    }
}

@Composable
internal fun MainActivity.AppPicker(draft: RoutingAppsDraft, onToggle: (String, Boolean) -> Unit,
                                    onSave: () -> Unit, onClose: () -> Unit) {
    val pm = packageManager
    var list by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(pm) {
        try { list = loadRoutingApps(pm) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    AppPickerContent(draft, list, failed, onToggle, onSave, onClose)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppPickerContent(draft: RoutingAppsDraft, list: List<Pair<String, String>>?, failed: Boolean,
                              onToggle: (String, Boolean) -> Unit, onSave: () -> Unit, onClose: () -> Unit) {
    var q by remember { mutableStateOf("") }
    var selectedOnly by rememberSaveable { mutableStateOf(false) }
    var showPackages by rememberSaveable { mutableStateOf(false) }
    val pm = LocalContext.current.packageManager
    val icons = remember(pm) { RoutingAppIconCache(pm) }
    DisposableEffect(icons) { onDispose { icons.close() } }
    val visible = remember(list, q, draft.selected, selectedOnly) {
        RoutingAppListPolicy.visible(list.orEmpty(), q, if (selectedOnly) draft.selected.toSet() else null)
    }
    val duplicateNames = remember(list) { RoutingAppListPolicy.duplicateNames(list.orEmpty()) }
    RoutingAppsFrame(title = "Программы", onDismiss = onClose,
        actions = {
            TextButton(onClose, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Отмена")) }
            Button(onSave, Modifier.heightIn(min = 48.dp), enabled = list != null && !failed) { Text(I18n.tr("Готово")) }
        }) {
        Text(I18n.tr("Выбрано приложений: ${draft.selected.distinct().size}"), style = MaterialTheme.typography.titleMedium)
        Text(I18n.tr("Изменения применятся при следующем подключении."), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true,
            leadingIcon = { Icon(RayIcons.Search, null) }, label = { Text(I18n.tr("Поиск")) })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selectedOnly, { selectedOnly = !selectedOnly }, label = { Text(I18n.tr("Показать выбранные")) })
            FilterChip(showPackages, { showPackages = !showPackages }, label = { Text(I18n.tr("Имена пакетов")) })
        }
        if (draft.error.isNotEmpty()) Text(I18n.tr(draft.error), color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall)
        when {
            failed -> Text(I18n.tr("Не удалось загрузить список программ"), color = MaterialTheme.colorScheme.error)
            list == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            visible.isEmpty() -> Text(I18n.tr("Программы не найдены"), style = MaterialTheme.typography.bodyMedium)
            else -> LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(visible, key = { it.second }) { (name, pkg) ->
                    RoutingAppRow(name, pkg, icons,
                        RoutingAppListPolicy.showPackage(name, pkg, duplicateNames, q, showPackages),
                        checked = pkg in draft.selected, onToggle = { onToggle(pkg, it) })
                }
            }
        }
    }
}
