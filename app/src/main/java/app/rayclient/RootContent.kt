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

@Composable
internal fun MainActivity.RootContent(rootViewModel: RootViewModel, isLocked: () -> Boolean,
                                      requestVpnStart: (QuickStart?) -> Unit) {
    val navigation by rootViewModel.state.collectAsStateWithLifecycle()
    val tab = navigation.tab
    val servers = navigation.servers
    val tabState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    // Dialogs and the server sheet own their modal back handling. The root owns tab/page/search.
    androidx.activity.compose.BackHandler(enabled = RootTabs.handlesBack(navigation) && !servers) {
        focusManager.clearFocus()
        rootViewModel.back()
    }
    val ctx = this
    val toggle: () -> Unit = {
        if (RayVpnService.connected || RayVpnService.busy || RayVpnService.blocked || RayVpnService.switching)
            VpnCommandDispatch.request(ctx, VpnCommand.STOP, VpnCommandOrigin.ACTIVITY)
        else requestVpnStart(null)
    }
    val quick: () -> Unit = homeViewModel::quickConnect
    val quickRequest by homeViewModel.pendingConnect.collectAsStateWithLifecycle()
    LaunchedEffect(quickRequest) {
        val request = quickRequest ?: return@LaunchedEffect
        if (homeViewModel.takeQuickConnect(request)) {
            // Preserve measured plan, endpoint and freshness through Android permission.
            requestVpnStart(request)
        }
    }
    LaunchedEffect(AppState.pendingConnect) {
        if (!AppState.pendingConnect) return@LaunchedEffect
        AppState.pendingConnect = false
        if (AppState.selectedId == null) AppState.message = I18n.tr("Выберите сервер на главном экране")
        else requestVpnStart(null)
    }
    val scan = rememberLauncherForActivityResult(ScanContract()) { r ->
        r.contents?.let {
            rootViewModel.qrImageImport.invalidate()
            if (!isLocked() && !AppState.frozen) AppState.pendingInput = it
        }
    }
    val pickImg = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && !isLocked() && !AppState.frozen) {
            val resolver = applicationContext.contentResolver
            rootViewModel.qrImageImport.submit({ QrImageDecoder.decode(resolver, uri) }) { text ->
                // This retained callback captures no Activity. Do not publish behind the lock or after restore.
                if (!AppState.frozen && (!AppState.appLock || AppLock.unlocked)) {
                    if (text != null) AppState.pendingInput = text
                    else AppState.message = I18n.tr("QR-код на картинке не найден")
                }
            }
        }
    }
    scanCamera = {
        rootViewModel.qrImageImport.invalidate()
        scan.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("Наведите камеру на QR-код").setBeepEnabled(false).setOrientationLocked(false))
    }
    scanImage = {
        rootViewModel.qrImageImport.invalidate()
        pickImg.launch("image/*")
    }
    LaunchedEffect(Unit) {
        // Notification access is requested by the explicit action on onboarding page 3.
        // Auto-prompting here obscures the first-run screen on Android 13+.
        if (!Demo.active && !AppState.frozen) rootViewModel.runRootEntryMaintenance {
            if (AppState.autoOpen && AppState.selectedId != null) requestVpnStart(null)
            AppState.autoCheckUpdate()
            if (AppState.scenariosOn) Scenarios.syncService(ctx)
        }
    }
    // «Проверять защиту после подключения» (по умолчанию выключено): ждём, пока туннель поднимется, запускаем проверку сети и сообщаем только о проблеме
    val tunnelUp = RayVpnService.connected
    // короткая отдача при успешном подключении; если приложение открыли уже при работающем VPN, не вибрируем (начальное значение = текущее)
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var wasUp by remember { mutableStateOf(tunnelUp) }
    LaunchedEffect(tunnelUp) {
        if (tunnelUp && !wasUp) haptic.tap(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        // один раз после первого подключения: если телефон может закрывать VPN в фоне, подсказываем, где это поправить
        if (tunnelUp && !wasUp && !AppState.bgHintShown) {
            AppState.bgHintShown = true; AppState.save()
            if (!Background.ignoringBatteryOptimizations(ctx)) AppState.message = I18n.tr("Чтобы VPN не отключался в фоне: Настройки → Подключение → Работа в фоне")
        }
        wasUp = tunnelUp
    }
    LaunchedEffect(tunnelUp, AppState.shieldAuto) {
        if (!tunnelUp || !AppState.shieldAuto) return@LaunchedEffect
        val session = RayVpnService.since
        kotlinx.coroutines.delay(8_000)
        if (!RayVpnService.connected || RayVpnService.since != session) return@LaunchedEffect
        Shield.runNet()
        var waited = 0
        while (AppState.shieldBusy && waited < 60_000) { kotlinx.coroutines.delay(500); waited += 500 }
        val checks = Shield.evaluate(ctx)
        if (Shield.hasProblem(checks, Shield.score(checks))) AppState.message = I18n.tr("Щит: найдена проблема. Откройте «Щит приватности».")
    }
    LaunchedEffect(AppState.message) { if (AppState.message.isNotEmpty()) { Toast.makeText(ctx, I18n.tr(AppState.message), Toast.LENGTH_LONG).show(); AppState.message = "" } }
    // Native, opaque app background. Connection state is presented in content,
    // not encoded in a decorative animation behind every settings screen.
    Box(Modifier.fillMaxSize()) {
        Scaffold(containerColor = MaterialTheme.colorScheme.background, bottomBar = {
            FloatingNav(tab) { rootViewModel.selectTab(it) }
        }) { pad ->
            CompositionLocalProvider(LocalTabBottom provides pad.calculateBottomPadding()) {
            Box(Modifier.padding(top = pad.calculateTopPadding()).fillMaxSize()) {
                tabState.SaveableStateProvider(tab) {
                    when (tab) {
                        RootTabs.HOME -> HomeTab(toggle, quick, still = servers) { rootViewModel.selectTab(RootTabs.SERVERS) }
                        RootTabs.SERVERS -> ServersTab()
                        RootTabs.ROUTING -> RoutingTab()
                        RootTabs.SETTINGS -> SettingsTab(navigation.settings, rootViewModel::openSettings,
                            rootViewModel::searchSettings, rootViewModel::back)
                    }
                }
            }
            }
        }
    }
    ServersSheet(servers) { rootViewModel.showServers(false) }
    // Diagnostics are global: a result must remain visible even if the user
    // leaves Settings before a background check completes.
    DiagDialog()
    BackupDialogs()
    // Keep onboarding behind the add-server dialog: the first-run "Ввести самому"
    // action must open a usable input rather than an obscured second window.
    if (!AppState.onboarded) OnboardingDialog()
    if (AppState.showAdd) AddDialog { AppState.showAdd = false }
    RootExternalImportDialogs()
    ShieldDialog()
    JournalDialog()
    GameDialog()
    RootUpdateDialog()
}
