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
            ContextCompat.startForegroundService(this, Intent(this, RayVpnService::class.java).setAction(RayVpnService.ACTION_START))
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
            RayTheme(dark) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { if (locked) LockScreen { AppLock.unlocked = true; locked = false } else Root() } }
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

    @Composable
    private fun Root() {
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
                ctx.startService(Intent(ctx, RayVpnService::class.java).setAction(RayVpnService.ACTION_STOP))
            else requestVpnStart()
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
            else requestVpnStart()
        }
        val scan = rememberLauncherForActivityResult(ScanContract()) { r ->
            r.contents?.let {
                rootViewModel.qrImageImport.invalidate()
                if (!locked && !AppState.frozen) AppState.pendingInput = it
            }
        }
        val pickImg = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null && !locked && !AppState.frozen) {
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
                if (AppState.autoOpen && AppState.selectedId != null) requestVpnStart()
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
                ShieldDialog()
        JournalDialog()
        GameDialog()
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
