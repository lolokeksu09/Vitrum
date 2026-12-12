@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package app.rayclient

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.content.pm.ApplicationInfo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import android.net.Uri
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

private fun describePending(text: String): String {
    val t = text.trim()
    if (t.startsWith("http://") || t.startsWith("https://")) {
        val host = runCatching { java.net.URL(t).host }.getOrDefault("?")
        return "Подписка с адреса $host.\nПриложение скачает с него список серверов." + if (t.startsWith("http://")) "\nАдрес без шифрования (http) не поддерживается." else ""
    }
    val lines = t.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val ok = lines.mapNotNull { runCatching { Links.parse(it) }.getOrNull() }
    if (ok.isEmpty()) return "Не удалось разобрать ссылку."
    val p = ok.first()
    return (if (ok.size > 1) "Серверов: ${ok.size}. Первый: " else "Сервер: ") + "${p.name}\n${p.proto.uppercase()} · ${p.host}:${p.port}"
}

@Composable
internal fun MainActivity.RootExternalImportDialogs() {
    AppState.pendingInput?.let { text ->
        val httpPlain = text.startsWith("http://")
        RayDialogFrame(
            title = I18n.tr("Добавить из внешней ссылки?"),
            onDismiss = { AppState.pendingInput = null },
            content = {
                Text(describePending(text), style = MaterialTheme.typography.bodyMedium)
                Text(I18n.tr("Ссылку прислало другое приложение, сайт или QR-код. Добавляйте только то, чему доверяете."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            },
            confirmButton = {
                TextButton(
                    { serverCatalogViewModel.addInput(text); AppState.pendingInput = null },
                    enabled = !httpPlain,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text(I18n.tr("Добавить")) }
            },
            dismissButton = {
                TextButton({ AppState.pendingInput = null }, Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Отмена")) }
            }
        )
    }
    AppState.pendingMove?.let { (id, nu) ->
        val sub = AppState.subs.firstOrNull { it.id == id }
        if (sub == null) CatalogActions.dismissMove(id, nu)
        else RayDialogFrame(
            title = I18n.tr("Подписка переехала"),
            onDismiss = { CatalogActions.dismissMove(id, nu) },
            content = {
                Text(I18n.tr("Сервис сообщает новый адрес подписки «${sub.name}»:") ,
                    style = MaterialTheme.typography.bodyMedium)
                Text("${hostOf(sub.url)} → ${hostOf(nu)}", style = MaterialTheme.typography.titleSmall)
                Text(I18n.tr("Переключайтесь, только если доверяете новому адресу: с него приложение будет получать список серверов."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            },
            confirmButton = {
                TextButton({ CatalogActions.acceptMove(id, nu) }, Modifier.heightIn(min = 48.dp)) {
                    Text(I18n.tr("Переключить"))
                }
            },
            dismissButton = {
                TextButton({ CatalogActions.declineMove(id, nu) }, Modifier.heightIn(min = 48.dp)) {
                    Text(I18n.tr("Не сейчас"))
                }
            }
        )
    }
}

@Composable
internal fun MainActivity.RootUpdateDialog() {
    AppState.updateInfo?.takeIf { !AppState.frozen && !Demo.active }?.let { u ->
        RayDialogFrame(
            title = I18n.tr("Доступна версия ${u.version}"),
            onDismiss = { synchronized(AppState) { if (AppState.updateInfo === u) AppState.updateInfo = null } },
            content = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(I18n.tr(u.notes.ifBlank { "Описание не указано." }), style = MaterialTheme.typography.bodyMedium)
                    Text(I18n.tr("Страница загрузки: ${hostOf(u.url)}"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (u.sha256.isNotBlank()) Text("SHA-256: ${u.sha256}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(I18n.tr("APK откроется в браузере, дальше установка вручную поверх текущей версии."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton({
                    synchronized(AppState) {
                        if (AppState.updateInfo === u && !AppState.frozen && !Demo.active) {
                            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u.url))) }
                                .onFailure { AppState.message = "Не удалось открыть страницу загрузки" }
                            AppState.updateInfo = null
                        }
                    }
                },
                    Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Скачать")) }
            },
            dismissButton = {
                TextButton({ synchronized(AppState) { if (AppState.updateInfo === u) AppState.updateInfo = null } },
                    Modifier.heightIn(min = 48.dp)) { Text(I18n.tr("Позже")) }
            }
        )
    }
}
