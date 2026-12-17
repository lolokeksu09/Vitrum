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

class MainActivity : ComponentActivity() {
    private var restoredNavigation: RootNavigationState? = null
    private val rootViewModel by lazy(LazyThreadSafetyMode.NONE) {
        androidx.lifecycle.ViewModelProvider(this, androidx.lifecycle.viewmodel.viewModelFactory {
            initializer {
                RootViewModel(if (Demo.active) RootNavigationState(Demo.tab, Demo.servers,
                    SettingsNavigationState(SettingsCatalog.resolve(Demo.settingsPage), Demo.settingsQuery))
                else restoredNavigation ?: RootNavigationState())
            }
        })[RootViewModel::class.java]
    }
    internal val journalViewModel by lazy(LazyThreadSafetyMode.NONE) {
        androidx.lifecycle.ViewModelProvider(this, androidx.lifecycle.viewmodel.viewModelFactory {
            initializer { JournalViewModel(LegacyJournalRepository) }
        })[JournalViewModel::class.java]
    }
    internal val serverCatalogViewModel by lazy(LazyThreadSafetyMode.NONE) {
        androidx.lifecycle.ViewModelProvider(this, androidx.lifecycle.viewmodel.viewModelFactory {
            initializer { ServerCatalogViewModel(LegacyServerCatalogRepository(applicationContext)) }
        })[ServerCatalogViewModel::class.java]
    }
    internal val homeViewModel by lazy(LazyThreadSafetyMode.NONE) {
        androidx.lifecycle.ViewModelProvider(this, androidx.lifecycle.viewmodel.viewModelFactory {
            initializer { HomeViewModel(LegacyHomeRepository) }
        })[HomeViewModel::class.java]
    }
    internal val routingViewModel by lazy(LazyThreadSafetyMode.NONE) {
        androidx.lifecycle.ViewModelProvider(this, androidx.lifecycle.viewmodel.viewModelFactory {
            initializer { RoutingViewModel(LegacyRoutingRepository(applicationContext)) }
        })[RoutingViewModel::class.java]
    }
    private val settingsRepository by lazy(LazyThreadSafetyMode.NONE) { LegacySettingsRepository(applicationContext) }
    internal val settingsViewModel by lazy(LazyThreadSafetyMode.NONE) {
        androidx.lifecycle.ViewModelProvider(this, androidx.lifecycle.viewmodel.viewModelFactory {
            initializer { SettingsViewModel(settingsRepository) }
        })[SettingsViewModel::class.java]
    }
    internal val onboardingViewModel by lazy(LazyThreadSafetyMode.NONE) {
        androidx.lifecycle.ViewModelProvider(this, androidx.lifecycle.viewmodel.viewModelFactory {
            initializer { OnboardingViewModel(LegacyOnboardingRepository(applicationContext, settingsRepository)) }
        })[OnboardingViewModel::class.java]
    }
    internal val backupViewModel by lazy(LazyThreadSafetyMode.NONE) {
        androidx.lifecycle.ViewModelProvider(this, androidx.lifecycle.viewmodel.viewModelFactory {
            initializer { BackupViewModel(LegacyBackupRepository(applicationContext)) }
        })[BackupViewModel::class.java]
    }
    internal val trafficViewModel by lazy(LazyThreadSafetyMode.NONE) {
        androidx.lifecycle.ViewModelProvider(this, androidx.lifecycle.viewmodel.viewModelFactory {
            initializer { TrafficViewModel(LegacyTrafficRepository(applicationContext, settingsRepository)) }
        })[TrafficViewModel::class.java]
    }
    internal val diagnosticViewModel by lazy(LazyThreadSafetyMode.NONE) {
        androidx.lifecycle.ViewModelProvider(this, androidx.lifecycle.viewmodel.viewModelFactory {
            initializer { DiagnosticViewModel(LegacyDiagnosticRepository(applicationContext)) }
        })[DiagnosticViewModel::class.java]
    }
    internal val shieldViewModel by lazy(LazyThreadSafetyMode.NONE) {
        androidx.lifecycle.ViewModelProvider(this, androidx.lifecycle.viewmodel.viewModelFactory {
            initializer { ShieldViewModel(LegacyShieldRepository(applicationContext)) }
        })[ShieldViewModel::class.java]
    }
    internal val gameViewModel by lazy(LazyThreadSafetyMode.NONE) {
        androidx.lifecycle.ViewModelProvider(this, androidx.lifecycle.viewmodel.viewModelFactory {
            initializer { GameViewModel(LegacyGameRepository) }
        })[GameViewModel::class.java]
    }
    private var locked by mutableStateOf(false)

    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        finishVpnPermission(it.resultCode == Activity.RESULT_OK)
    }

    private val backupCreate = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) {
        backupViewModel.exportResult(it?.toString()?.takeUnless { locked })
    }
    private val backupPick = registerForActivityResult(ActivityResultContracts.OpenDocument()) {
        backupViewModel.importResult(it?.toString()?.takeUnless { locked })
    }

    internal fun chooseBackupImport() {
        if (locked || !backupViewModel.beginImport()) return
        try { backupPick.launch(arrayOf("*/*")) }
        catch (_: Exception) { backupViewModel.pickerFailed() }
    }

    internal fun chooseBackupExport(password: String) {
        if (locked || !backupViewModel.submitExportPassword(password)) return
        try { backupCreate.launch("vitrum-backup.vitrumbak") }
        catch (_: Exception) { backupViewModel.pickerFailed() }
    }

    private fun finishVpnPermission(granted: Boolean) {
        if (homeViewModel.finishVpnPermission(granted && !locked && !AppState.frozen && !Demo.active)) {
            VpnCommandDispatch.request(this, VpnCommand.START, VpnCommandOrigin.ACTIVITY)
        }
    }

    private fun requestVpnStart(request: QuickStart? = null) {
        if (locked || AppState.frozen || Demo.active || !homeViewModel.beginVpnPermission(request)) return
        try {
            val intent = VpnService.prepare(this)
            if (intent != null) vpnPermission.launch(intent)
            else finishVpnPermission(true)
        } catch (_: Exception) {
            homeViewModel.finishVpnPermission(false)
            AppState.message = I18n.tr("Ошибка")
        }
    }

    override fun onStop() { super.onStop(); if (!isChangingConfigurations) AppLock.leftAt = android.os.SystemClock.elapsedRealtime() }
    override fun onStart() {
        super.onStart()
        // время ухода хранится в AppLock, а не в Activity: после поворота или пересоздания окна срок всё равно учитывается, а признак входа сбрасывается
        val left = AppLock.leftAt
        if (left != 0L && AppLock.expired(AppState.appLock, left, android.os.SystemClock.elapsedRealtime()) && AppLock.available(this)) { AppLock.unlocked = false; locked = true }
        AppLock.leftAt = 0L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppState.init(this)
        // поворот экрана пересоздаёт окно, но процесс жив и вход уже подтверждён; после смерти процесса флаг сброшен, и запрос будет снова
        locked = AppState.appLock && AppLock.available(this) && !Demo.requested(this, intent) && !(AppLock.unlocked && savedInstanceState != null)
        AppLock.unlocked = !locked
        // защита окна ставится до первого кадра, а не после первой композиции
        if (AppState.secureScreen || AppState.appLock) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        Demo.apply(this, intent)   // только отладочная сборка и только по команде adb (скриншоты в CI)
        if (!Demo.active) VpnRecoveryArchiveStore.refresh(applicationContext)
        if (!Demo.active && savedInstanceState != null) {
            restoredNavigation = RootNavigationState.restore(
                savedInstanceState.getInt("vitrum.nav.tab", RootTabs.HOME),
                savedInstanceState.getString("vitrum.nav.settings"),
                savedInstanceState.getBoolean("vitrum.nav.dataFromProtection"))
        }
        if (!Demo.active && !AppState.frozen) rootViewModel.runStartupMaintenance {
            AppState.autoUpdate()
            Scheduler.apply(applicationContext)
            Scheduler.applyMonitor(applicationContext)
            VpnSchedule.enqueue(applicationContext)
        }
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            // Evidence only for the debuggable, synthetic Demo mode.
            if (Demo.active) ShowcaseCaptureProfile()
            val dark = when (AppState.theme) { 1 -> true; 2 -> false; else -> isSystemInDarkTheme() }
            // «Скрывать экран от скриншотов»: снимки и запись экрана запрещены, в недавних приложениях пустое окно
            val secure = AppState.secureScreen || AppState.appLock
            DisposableEffect(secure) {
                if (secure) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                onDispose {}
            }
            // targetSdk 35 включает «от края до края» принудительно: делаем так на всех версиях, цвет значков в системных панелях следует за нашей темой
            DisposableEffect(dark) {
                val bars = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark }
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
                onDispose {}
            }
            RayTheme(dark) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { if (locked) LockScreen { AppLock.unlocked = true; locked = false } else RootContent(rootViewModel, { locked }, ::requestVpnStart) } }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (!Demo.active) {
            val navigation = rootViewModel.state.value
            outState.putInt("vitrum.nav.tab", navigation.tab)
            outState.putString("vitrum.nav.settings", navigation.settings.destination?.id)
            outState.putBoolean("vitrum.nav.dataFromProtection", navigation.settings.fromProtection)
        }
    }

    internal var scanCamera: () -> Unit = {}
    internal var scanImage: () -> Unit = {}

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handleIntent(intent) }

    /** Ссылка из браузера или мессенджера (vless://… и т.п.) либо «Поделиться → ${BRAND}». */
    private fun handleIntent(i: Intent?) {
        // ярлык значка «Подключить»: только включает VPN (если разрешение VPN уже выдано, иначе обычный запрос); «отключить» через намерение сознательно нет
        if (i?.action == "app.rayclient.action.CONNECT") { AppState.pendingConnect = true; return }
        val text = when (i?.action) {
            Intent.ACTION_VIEW -> i.dataString
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        }?.trim()
        if (!text.isNullOrEmpty() && (Links.isSupported(text) || text.startsWith("http://") || text.startsWith("https://"))) {
            rootViewModel.qrImageImport.invalidate()
            AppState.pendingInput = text
        }
    }

    /** sensitive: Android 13+ не покажет текст во всплывающем окне буфера (ссылки серверов и подписок содержат ключи). */
    internal fun copy(text: String, sensitive: Boolean = true) {
        val clip = ClipData.newPlainText("link", text)
        if (sensitive) clip.description.extras = android.os.PersistableBundle().apply {
            putBoolean(if (android.os.Build.VERSION.SDK_INT >= 33) android.content.ClipDescription.EXTRA_IS_SENSITIVE else "android.content.extra.IS_SENSITIVE", true)
        }
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
        AppState.message = I18n.tr("Скопировано")
    }

    internal fun clipboardText(): String =
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.text?.toString().orEmpty()

    // ================================================================ Главная
    internal fun doAct(a: Act) {
        when (a) {
            Act.KILL -> { AppState.killSwitch = true; AppState.save() }
            Act.DOH -> { AppState.dnsDoh = true; AppState.save() }
            Act.RECONNECT -> { AppState.reconnectNet = true; AppState.save() }
            Act.VPN_SETTINGS -> runCatching { startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) }
            Act.NONE -> {}
        }
    }

    internal fun installedGames(): List<String> {
        val pm = packageManager
        val launchable = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL).map { it.activityInfo.packageName }.distinct()
        return launchable.filter { runCatching { pm.getApplicationInfo(it, 0).category == ApplicationInfo.CATEGORY_GAME }.getOrDefault(false) }
    }

}
