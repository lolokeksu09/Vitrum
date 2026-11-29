package app.rayclient

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.service.quicksettings.TileService
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.ServiceCompat
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress

class RayVpnService : VpnService() {
    companion object {
        const val ACTION_START = "app.rayclient.START"
        const val ACTION_STOP = "app.rayclient.STOP"
        const val ACTION_SWITCH = "app.rayclient.SWITCH"
        const val EXTRA_SWITCH_SERVER_ID = "switch_server_id"
        const val EXTRA_SWITCH_AUTOMATIC = "switch_automatic"
        private const val HEALTH_URL = "http://cp.cloudflare.com/generate_204"
        var state by mutableStateOf("Отключено")
        var connected by mutableStateOf(false)
        var busy by mutableStateOf(false)
        var blocked by mutableStateOf(false)      // kill switch держит туннель закрытым
        var switching by mutableStateOf(false)     // manual switch is accepted but not yet validated
        var logTail by mutableStateOf("")
        var hint by mutableStateOf("")
        var since by mutableLongStateOf(0L)
        /** Ответ системы собственной службе: запущена ли она как «Постоянный VPN» и включена ли блокировка соединений без VPN (Android 10+). */
        var alwaysOn by mutableStateOf<Boolean?>(null)
        var lockdown by mutableStateOf<Boolean?>(null)
        @Volatile private var reloadRequested = false
        /** Перечитать настройки и перезапустить Xray, не закрывая туннель (например, после нового правила). */
        fun requestReload() { ConnectionEvidence.invalidate(); reloadRequested = true }

        /** Network automation must use the same guarded switch path as a user action. */
        fun canAutoSwitch(): Boolean = !busy && !switching && !reloadRequested && !AppState.quickBusy

        /** Переводит сырой лог Xray в понятное сообщение. */
        fun friendly(raw: String): String {
            val t = raw.trim()
            Regex("""code not found in (geosite|geoip)\.dat: (\S+)""").find(t)?.let { return "В правилах неизвестный ${it.groupValues[1]}: ${it.groupValues[2].lowercase()}" }
            return when {
                "address already in use" in t -> "Порт занят другой программой"
                "failed to load config" in t || "Failed to start" in t -> "Ошибка конфигурации: " + t.lines().lastOrNull { it.isNotBlank() }.orEmpty().takeLast(160)
                "REALITY" in t && ("invalid" in t || "verification" in t) -> "Сервер отклонил соединение: проверьте ключ Reality, sid и sni"
                "connection refused" in t -> "Сервер отказал в соединении"
                "i/o timeout" in t || "timeout" in t -> "Сервер не отвечает (таймаут)"
                "no such host" in t -> "Не удалось найти адрес сервера"
                else -> t.lines().lastOrNull { it.isNotBlank() }.orEmpty().takeLast(160)
            }
        }
    }

    @Volatile private var pfd: ParcelFileDescriptor? = null
    @Volatile private var pid = 0
    private val sessions = VpnSessionGate()
    private val gen: Int get() = sessions.generation
    private val workers = VpnSessionWorkers()
    @Volatile private var netChanged = false
    @Volatile private var pendingSwitchId: String? = null
    @Volatile private var pendingSwitchManual = true
    @Volatile private var usesHy = false
    @Volatile private var networkEvidence = NetworkEvidenceState<Network>()
    private var cm: ConnectivityManager? = null
    @Volatile private var netCb: ConnectivityManager.NetworkCallback? = null
    private lateinit var exe: String
    private lateinit var cfgPath: String
    private lateinit var logFile: File
    @Volatile private var lastStartId = 0

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AppState.init(this)
        synchronized(pidLock) { lastStartId = startId }
        when (intent?.action) {
            // «android.net.VpnService» приходит, когда систему просят поднять «Постоянный VPN» (Always-on)
            ACTION_START, "android.net.VpnService" -> {
                if (AppState.frozen) {
                    synchronized(pidLock) { if (pfd == null && pid <= 0 && !busy) stopSelf(startId) }
                    return START_NOT_STICKY
                }
                val g = advanceSession()
                sessions.commit(g) {
                    pendingSwitchId = null; pendingSwitchManual = true; switching = false
                    netChanged = false
                    ConnectionEvidence.invalidate()
                    VpnEventHistory.record(VpnEventType.START_REQUEST)
                }
                if (goForeground("Подключение…")) Thread({ start(g) }, "VitrumVpnStart-$g").start()
                else VpnEventHistory.record(VpnEventType.START_FAILED)
            }
            ACTION_SWITCH -> {
                val target = intent.getStringExtra(EXTRA_SWITCH_SERVER_ID)
                synchronized(pidLock) {
                if (ManualSwitchEpoch.mayRequest(connected, busy || switching, blocked,
                        pfd != null, pid, AppState.selectedId, target,
                        AppState.servers.any { it.id == target })) {
                    // Never update selectedId until the new Xray route has actually replied.
                    switching = true
                    pendingSwitchId = target
                    pendingSwitchManual = !intent.getBooleanExtra(EXTRA_SWITCH_AUTOMATIC, false)
                    VpnEventHistory.record(VpnEventType.SWITCH_REQUEST)
                    state = "Переключение сервера…"
                    updateNotification(state)
                }
                }
            }
            // Отключение в фоне: остановка Xray ждёт до 300 мс, раньше это подвешивало интерфейс. Под тем же замком, что и start(),
            // поэтому не пересекается с идущим подключением; если после «Отключить» уже нажали «Подключить», ничего не делаем.
            ACTION_STOP -> {
                val g = advanceSession()
                sessions.commit(g) {
                    pendingSwitchId = null; pendingSwitchManual = true; switching = false
                    ConnectionEvidence.invalidate()
                    VpnEventHistory.record(VpnEventType.STOP_REQUEST)
                }
                Thread({
                    synchronized(this) {
                        if (stop(g, true)) sessions.commit(g) {
                            XrayOrphans.kill(xrayPath(this))
                            stopForegroundAndSelf()
                        }
                    }
                }, "VitrumVpnStop-$g").start()
            }
        }
        return START_NOT_STICKY
    }

    // ---------- уведомление и плитка ----------
    private fun notification(text: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("vpn", "VPN", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stopI = PendingIntent.getService(this, 1, Intent(this, RayVpnService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        @Suppress("DEPRECATION")
        val b = Notification.Builder(this, "vpn").setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(getString(R.string.app_name)).setContentText(I18n.tr(text)).setContentIntent(open).setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, I18n.tr("Отключить"), stopI)
        if (AppState.privateNotif) b.setVisibility(Notification.VISIBILITY_PRIVATE)   // на заблокированном экране названия сервера нет
            .setPublicVersion(Notification.Builder(this, "vpn").setSmallIcon(R.drawable.ic_tile).setContentTitle(BRAND).setContentText(I18n.tr("VPN работает")).build())
        return b.build()
    }

    private fun goForeground(text: String): Boolean = try {
        ServiceCompat.startForeground(this, 1, notification(text),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        true
    } catch (e: RuntimeException) {
        // An Android foreground-service rejection must not start Xray.
        connected = false; busy = false
        state = "Ошибка: Android не разрешил запуск VPN-службы"
        hint = "Откройте Vitrum и подключитесь вручную (${e.javaClass.simpleName})"
        AppState.message = state
        tileRefresh()
        stopForegroundAndSelf()
        false
    }

    private fun updateNotification(text: String) { runCatching { getSystemService(NotificationManager::class.java).notify(1, notification(text)) } }

    private fun tileRefresh() { VpnWidget.refresh(this); runCatching { TileService.requestListeningState(this, ComponentName(this, VpnTileService::class.java)) } }

    private fun stopForegroundAndSelf() {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf(lastStartId)
    }

    private fun hasNetwork(): Boolean = runCatching {
        val c = cm ?: getSystemService(ConnectivityManager::class.java)
        val n = c.activeNetwork
        n != null && c.getNetworkCapabilities(n)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(true)

    // ---------- запуск ----------
    private fun fail(g: Int, msg: String, withLog: Boolean = false) {
        synchronized(pidLock) {
        if (g != gen) return
        ConnectionEvidence.invalidate()
        VpnEventHistory.record(VpnEventType.START_FAILED)
        val raw = if (withLog) runCatching { LogTail.read(logFile) }.getOrDefault("") else ""
        logTail = raw.takeLast(1500)
        var text = if (raw.isNotBlank()) friendly(raw).ifBlank { msg } else msg
        // скачанная база не подошла (Xray не нашёл метку или не смог прочитать файл): возвращаемся на встроенную, чтобы приложение не осталось без VPN
        if (AppState.ruGeo && Regex("""(geoip|geosite)\.dat""").containsMatchIn(raw)) { AppState.ruGeo = false; AppState.save(); text += ". Скачанная база IP отключена, подключитесь снова" }
        if (AppState.killSwitchEffective() && pfd != null) {
            // Kill switch: Xray остановлен, а туннель остаётся открытым и никем не читается, поэтому трафик не уходит мимо VPN.
            val p = pid; pid = 0; Native.stop(p)
            unregisterNet()
            connected = false; busy = false; blocked = true; since = 0L
            VpnEventHistory.record(VpnEventType.FAIL_CLOSED)
            state = "Ошибка: $text"; hint = "Kill switch: интернет заблокирован, пока вы не отключитесь"
            updateNotification("Kill switch: трафик заблокирован"); tileRefresh()
            return
        }
        if (!stop(g, false)) return
        state = "Ошибка: $text"
        updateNotification("Ошибка: $text")
        stopForegroundAndSelf()
        }
    }

    /** Конфигурация с ключами сервера: файл только для приложения, удаляется при отключении. */
    private fun writeConfig(text: String): String = File(filesDir, "config.json").apply {
        SafeFileReplace.write(this, text.toByteArray(Charsets.UTF_8))
    }.absolutePath

    /** Замок на смену pid: `watch` не должен запускать Xray после остановки или нового подключения (иначе два Xray на одном туннеле). */
    private val pidLock = sessions.lock

    private fun advanceSession(): Int = synchronized(pidLock) {
        val next = sessions.advance()
        workers.cancel()
        next
    }

    /** Перезапуск Xray из `watch`: только если это всё ещё то же подключение (gen) и туннель открыт. */
    private fun beginXrayRestart(g: Int): Boolean = sessions.commit(g) {
        VpnEventHistory.record(VpnEventType.RECONNECTING)
        ConnectionEvidence.invalidate()
        connected = false
        busy = true
    }

    /** Detach only the process of the active generation; a stale watcher cannot retire a new PID. */
    private fun retireProcess(g: Int): Boolean = synchronized(pidLock) {
        if (g != gen || pfd == null) return false
        val old = pid
        // Do not publish a detached handle until termination has completed.
        // A newer start must not reuse config/socket/TUN while the old child is being stopped.
        Native.stop(old)
        pid = 0
        true
    }

    private fun clearDeadProcess(g: Int, checked: Int): Boolean {
        synchronized(pidLock) {
            if (g != gen || pid != checked) return false
            pid = 0
            return true
        }
    }

    private fun relaunch(g: Int, recoverableFailure: Boolean = false): Boolean {
        val spawned = synchronized(pidLock) {
            if (g != gen || pfd == null) return false
            if (!beginXrayRestart(g)) return false
            pid = launch()
            pid
        }
        // fork() can return -1; otherwise the watcher would exit on pid <= 0
        // while the old connected status might remain visible.
        if (WatchProcessEpoch.spawnFailed(g, gen, pfd != null, spawned)) {
            if (recoverableFailure) { clearDeadProcess(g, spawned); return false }
            fail(g, "xray не запустился", withLog = true)
            return false
        }
        return g == gen && pfd != null && spawned > 0
    }

    /** Never announce a restarted process after STOP or after its PID already died. */
    private fun confirmRelaunch(g: Int, name: String): Boolean {
        synchronized(pidLock) {
        if (g != gen || pfd == null) return false
        val checkedPid = pid
        val alive = Native.isRunning(checkedPid)
        when (WatchProcessEpoch.afterAlive(g, gen, pfd != null, checkedPid, pid, alive, 0)) {
            WatchProcessDecision.IGNORE -> return false
            WatchProcessDecision.RUNNING -> {
                connected = true
                busy = false
                state = "Подключено: $name"
                VpnEventHistory.record(VpnEventType.RECONNECTED)
            }
            else -> {
                connected = false
                busy = true
                state = "Переподключение…"
            }
        }
        updateNotification(state)
        return true
        }
    }

    private fun launch(): Int {
        // предел памяти Xray: переменная окружения наследуется дочерним процессом (применяется при запуске)
        runCatching { MemLimit.env(AppState.memLimit)?.let { android.system.Os.setenv("GOMEMLIMIT", it, true) } ?: android.system.Os.unsetenv("GOMEMLIMIT") }
        return Native.start(exe, cfgPath, GeoData.assetDir(this), logFile.absolutePath, pfd!!.fd)
    }

    /** Resolve/build outside the session lock; publish the config and socket only if still current. */
    private fun prepare(g: Int, sv: Server): ParsedLink {
        val sock = File(File(filesDir, "probe"), "main.sock")
        val acc = File(filesDir, "access.log")
        val accessPath = if (AppState.connLog) acc.absolutePath else null
        val parsed: ParsedLink
        val cfgText: String
        val hysteria: Boolean
        if (sv.isAuto) {
            val plan = AutoStore.get(this, sv.link) ?: error("конфигурация авто-сервера не найдена, обновите подписку")
            val ips = AutoSub.resolveAll(AutoSub.domains(plan), 8000) { runCatching { hostIp(it) }.getOrNull() }
            val pinned = AutoSub.pinAddresses(plan) { ips[it] } ?: throw java.net.UnknownHostException()
            cfgText = ConfigBuilder.buildAuto(pinned, AppState.routingOptions(), sock.absolutePath, accessPath)
            parsed = ParsedLink(sv.name, "auto", "", 0, org.json.JSONObject())
            hysteria = HyRestart.usesHysteria("auto", cfgText)
        } else {
            parsed = Links.parse(sv.link)
            val ip = hostIp(parsed.host)
            cfgText = ConfigBuilder.build(parsed, Links.withAddress(parsed, ip), AppState.routingOptions(), sock.absolutePath, accessPath)
            hysteria = HyRestart.usesHysteria(parsed.proto, null)
        }
        if (!sessions.commit(g) {
                sock.parentFile?.mkdirs()
                cfgPath = writeConfig(cfgText)
                sock.delete()
                acc.delete()
                Pinger.probePath = sock.absolutePath
                usesHy = hysteria
            }) throw ObsoleteVpnSession()
        return parsed
    }

    private fun hostIp(host: String): String = InetAddress.getAllByName(host).let { a -> (a.firstOrNull { it is Inet4Address } ?: a.first()).hostAddress!! }

    /** Выбранный сервер — авто: переключением между серверами занимается балансировщик Xray, поэтому своё автопереключение не нужно. */
    private fun selectedIsAuto() = AppState.servers.firstOrNull { it.id == AppState.selectedId }?.isAuto == true

    private fun registerNet() {
        runCatching {
            val c = getSystemService(ConnectivityManager::class.java); cm = c
            val owner = gen
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    // Ignore a queued callback belonging to an unregistered/obsolete listener.
                    synchronized(pidLock) {
                    if (gen != owner || netCb !== this) return
                    val change = NetworkEvidencePolicy.available(
                        networkEvidence, network, connected, AppState.reconnectNet
                    )
                    networkEvidence = change.state
                    if (change.invalidateProof) {
                        ConnectionEvidence.invalidate()
                        VpnEventHistory.record(VpnEventType.NETWORK_AVAILABLE)
                    }
                    if (change.reconnect) netChanged = true
                    }
                }

                override fun onLost(network: Network) {
                    synchronized(pidLock) {
                    if (gen != owner || netCb !== this) return
                    val change = NetworkEvidencePolicy.lost(networkEvidence, network, connected)
                    networkEvidence = change.state
                    // A successful HTTP probe before network loss does not verify access now.
                    // Defer Xray relaunch until onAvailable signals a usable replacement network.
                    if (change.invalidateProof) {
                        ConnectionEvidence.invalidate()
                        VpnEventHistory.record(VpnEventType.NETWORK_LOST)
                    }
                    }
                }
            }
            netCb = cb; c.registerDefaultNetworkCallback(cb)
        }
    }

    private fun unregisterNet() {
        val old = netCb
        netCb = null
        runCatching { old?.let { cm?.unregisterNetworkCallback(it) } }
        networkEvidence = NetworkEvidenceState()
    }

    @Synchronized private fun start(g: Int) {
        // A START worker may be queued behind STOP or a newer START. Reject it
        // before calling stop(false), which would otherwise tear down that session.
        if (!VpnStartEpoch.canProceed(g, gen)) return
        // Kill switch: старый туннель не закрываем, пока не открыт новый, иначе сбой DNS или «не выбран сервер» до establish() выпустил бы трафик мимо VPN
        val oldTun = if (AppState.killSwitchEffective()) pfd else null
        if (!sessions.commit(g) {
            if (!stop(g, false, keepTun = oldTun != null)) throw ObsoleteVpnSession()
            busy = true; state = "Подключение…"; logTail = ""; hint = ""
            logFile = File(filesDir, "xray.log").apply { writeText("") }
        }) return
        try {
            val sv = AppState.servers.firstOrNull { it.id == AppState.selectedId } ?: return fail(g, "не выбран сервер")
            val parsed = try { prepare(g, sv) } catch (e: java.net.UnknownHostException) { return fail(g, "не удалось найти адрес сервера") }
            if (!sessions.commit(g) {
                exe = xrayPath(this)
                // Only the current generation may clean up abandoned children.
                XrayOrphans.kill(exe)
            }) return

            val b = Builder().setSession(parsed.name).setMtu(TunParams.orDefault(AppState.mtu))
                .addAddress("172.19.0.1", 30).addAddress("fdfe:dcba:9876::1", 126)
                .addRoute("0.0.0.0", 0).addRoute("::", 0)
                .addDnsServer(AppState.dnsSystemIp())
            // Xray работает под UID приложения, поэтому приложение в туннель не пускаем: иначе петля.
            var allowed = 0
            when (AppState.appMode) {
                1 -> AppState.apps.filter { it != packageName }.forEach { runCatching { b.addAllowedApplication(it); allowed++ } }
                else -> {
                    b.addDisallowedApplication(packageName)
                    if (AppState.appMode == 2) AppState.apps.forEach { runCatching { b.addDisallowedApplication(it) } }
                }
            }
            // без единого разрешённого приложения туннель взял бы все приложения, включая само: Xray замкнулся бы на себя
            if (AppState.appMode == 1 && allowed == 0) return fail(g, "не выбрано ни одного приложения для режима «Только выбранные»")
            synchronized(pidLock) {
                if (!VpnStartEpoch.canProceed(g, gen)) return
                pfd = b.establish() ?: return fail(g, "система не выдала TUN (VPN отозван или нет разрешения)")
                oldTun?.let { runCatching { it.close() } }
                if (Build.VERSION.SDK_INT >= 29) { alwaysOn = isAlwaysOn; lockdown = isLockdownEnabled }
                pid = launch()
            }
            Thread.sleep(1500)
            // alive() уже убрал завершившийся процесс: его PID больше не наш, kill по нему слать нельзя
            // STOP may have arrived during the 1500 ms startup check. Its worker
            // owns cleanup; an obsolete START must not announce a live tunnel.
            if (!VpnStartEpoch.canProceed(g, gen)) return
            synchronized(pidLock) {
                if (!VpnStartEpoch.canProceed(g, gen)) return
                val checked = pid
                if (!Native.isRunning(checked)) {
                    clearDeadProcess(g, checked)
                    return fail(g, "xray не запустился", withLog = true)
                }
                state = "Подключено: ${sv.name}"; connected = true; busy = false; blocked = false; since = System.currentTimeMillis()
                VpnEventHistory.record(VpnEventType.CONNECTED)
                updateNotification(state); tileRefresh()
                registerNet()
                if (AppState.connLog) ConnLog.startReader(File(filesDir, "access.log"))
                workers.start("VitrumVpnWatch-$g") { watch(g, sv.name) }
                workers.start("VitrumVpnGame-$g") { gameMon(g, sv.name) }
                workers.start("VitrumVpnSpeed-$g") { speedMon(g) }
            }
        } catch (_: ObsoleteVpnSession) {
            // The newer START/STOP owns cleanup.
        } catch (e: Exception) { fail(g, e.message ?: e.javaClass.simpleName, withLog = true) }
    }

    /**
     * Manual switching is performed by the existing watcher, not by the UI.
     * Keep Android TUN open while Xray is replaced; selectedId changes only after
     * an actual HTTP response via the candidate's own Unix socket. Failure tries
     * to restore the previous server, otherwise leaves TUN open and blocked.
     */
    private fun manualSwitch(g: Int, targetId: String): String? {
        val previous = AppState.servers.firstOrNull { it.id == AppState.selectedId }
        val target = AppState.servers.firstOrNull { it.id == targetId }
        if (previous == null || target == null || previous.id == target.id) {
            switching = false
            AppState.message = if (target == null) "Сервер для переключения не найден"
                else "Сервер уже выбран"
            if (previous != null) {
                state = "Подключено: ${previous.name}"
                updateNotification(state)
            }
            return previous?.name
        }
        if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null)) return null
        val previousSession = since
        if (!beginXrayRestart(g)) return null
        state = "Переключение: ${target.name}…"
        updateNotification(state)

        if (runCatching { prepare(g, target) }.isFailure) {
            if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null)) return null
            return restoreManualSwitch(g, previous, previousSession, "не удалось подготовить новый сервер")
        }
        if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null)) return null

        if (!retireProcess(g)) return null
        Thread.sleep(300)
        if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null)) return null
        if (!relaunch(g, recoverableFailure = true))
            return restoreManualSwitch(g, previous, previousSession, "Xray нового сервера не запустился")
        Thread.sleep(1500)
        if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null)) return null

        val candidatePid = pid
        if (!Native.isRunning(candidatePid)) {
            if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null)) return null
            if (!clearDeadProcess(g, candidatePid)) return null
            return restoreManualSwitch(g, previous, previousSession, "Xray нового сервера завершился")
        }
        // A running process is not enough: require a reply from the new route.
        var replied = probeOk(6000).ms >= 0
        if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null)) return null
        if (!replied) replied = probeOk(6000).ms >= 0
        if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null)) return null
        if (!replied || pid != candidatePid || !Native.isRunning(candidatePid))
            return restoreManualSwitch(g, previous, previousSession, "новый сервер не ответил через Xray")

        synchronized(pidLock) {
            if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null) || pid != candidatePid)
                return null
            AppState.selectedId = target.id
            AppState.save()
            since = maxOf(System.currentTimeMillis(), previousSession + 1)
            connected = true; busy = false; blocked = false; switching = false; hint = ""
            state = "Подключено: ${target.name}"
        if (pendingSwitchManual) NetworkServerAutomation.noteManualSelection(this)
        VpnEventHistory.record(VpnEventType.SWITCHED)
        if (AppState.connLog) ConnLog.startReader(File(filesDir, "access.log"))
        else { ConnLog.stopReader(); ConnLog.clear() }
        updateNotification(state); tileRefresh()
        AppState.message = "Переключено на ${target.name}"
        }
        return target.name
    }

    /** Attempt to recover the earlier server without dropping Android TUN. */
    private fun restoreManualSwitch(g: Int, previous: Server, previousSession: Long, why: String): String? {
        if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null)) return null
        if (runCatching { prepare(g, previous) }.isFailure) {
            manualSwitchFailClosed(g, "$why; прежний сервер не удалось подготовить")
            return null
        }
        if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null)) return null
        if (!retireProcess(g)) return null
        Thread.sleep(300)
        if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null)) return null
        if (!relaunch(g, recoverableFailure = true)) {
            manualSwitchFailClosed(g, "$why; восстановление Xray не удалось")
            return null
        }
        Thread.sleep(1500)
        if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null)) return null
        val restorePid = pid
        if (!Native.isRunning(restorePid)) {
            if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null)) return null
            if (!clearDeadProcess(g, restorePid)) return null
            manualSwitchFailClosed(g, "$why; прежний Xray завершился")
            return null
        }
        // Restoring the process alone is not proof that the old route still works.
        var restored = probeOk(6000).ms >= 0
        if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null)) return null
        if (!restored) restored = probeOk(6000).ms >= 0
        if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null)) return null
        if (!restored || pid != restorePid || !Native.isRunning(restorePid)) {
            manualSwitchFailClosed(g, "$why; прежний сервер не ответил")
            return null
        }
        synchronized(pidLock) {
            if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null) || pid != restorePid)
                return null
            since = maxOf(System.currentTimeMillis(), previousSession + 1)
            connected = true; busy = false; blocked = false; switching = false
            state = "Подключено: ${previous.name}"
            hint = "Не удалось переключиться: $why"
        VpnEventHistory.record(VpnEventType.SWITCH_RESTORED)
        if (AppState.connLog) ConnLog.startReader(File(filesDir, "access.log"))
        else { ConnLog.stopReader(); ConnLog.clear() }
        updateNotification(state); tileRefresh()
        AppState.message = "Не удалось переключиться. Восстановлен ${previous.name}"
        }
        return previous.name
    }

    /** An unrecoverable switch must not close the TUN even with the app kill switch off. */
    private fun manualSwitchFailClosed(g: Int, why: String) {
        synchronized(pidLock) {
        if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null)) return
        val oldPid = pid.also { pid = 0 }
        Native.stop(oldPid)
        ConnectionEvidence.invalidate()
        unregisterNet()
        ConnLog.stopReader(); ConnLog.clear()
        runCatching { File(filesDir, "config.json").delete() }
        Pinger.probePath = ""
        since = 0L; connected = false; busy = false; blocked = true; switching = false
        state = "Ошибка смены сервера: трафик заблокирован"
        VpnEventHistory.record(VpnEventType.FAIL_CLOSED)
        hint = "TUN сохранён. ${why.take(120)}. Отключайте VPN только если допускаете прямой доступ."
        AppState.message = state
        updateNotification(state); tileRefresh()
        }
    }

    /** Проверка связи через туннель: HEAD через служебный сокет. Ошибки самого сокета не считаются сбоем сервера. */
    private fun probeOk(timeout: Int): HeadResult = HeadProbe.head(HEALTH_URL, Pinger.connector(Pinger.probePath), timeout, false)

    /** Следит за Xray: показывает лог, перезапускает при смене сети и падении процесса, уходит на другой сервер, если текущий замолчал. */
    private fun watch(g: Int, name0: String) {
        try { watchLoop(g, name0) } catch (e: Exception) {
            // исключение в фоновом потоке не должно ронять приложение; если это ещё текущее подключение, сообщаем об ошибке
            if (g == gen) {
                if (switching) manualSwitchFailClosed(g, "внутренняя ошибка: ${e.javaClass.simpleName}")
                else fail(g, "внутренняя ошибка: ${e.javaClass.simpleName}", withLog = true)
            }
        }
    }

    private fun watchLoop(g: Int, name0: String) {
        var name = name0
        var restarts = 0; var lastStart = System.currentTimeMillis(); var lastCheck = lastStart
        val wd = Failover.Watch()
        while (g == gen && pid > 0) {
            val requested = synchronized(pidLock) {
                if (g != gen) return
                pendingSwitchId.also { pendingSwitchId = null }
            }
            if (requested != null) {
                if (!switching) continue
                val nextName = manualSwitch(g, requested)
                if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null) || nextName == null) return
                name = nextName
                lastStart = System.currentTimeMillis(); lastCheck = lastStart; restarts = 0
                wd.reset()
                continue
            }
            val reload = synchronized(pidLock) {
                if (g != gen) return
                reloadRequested.also { if (it) reloadRequested = false }
            }
            if (reload) {
                wd.reset()
                val cur = AppState.servers.firstOrNull { it.id == AppState.selectedId }
                val prepared = cur != null && runCatching { prepare(g, cur) }.isSuccess
                // prepare() may block in DNS resolution while STOP or a newer START runs.
                if (!FailoverEpoch.canModify(g, gen, pfd != null)) return
                if (prepared) {
                    if (!beginXrayRestart(g) || !retireProcess(g)) return
                    Thread.sleep(300)
                    if (g != gen || pfd == null) return
                    if (!sessions.commit(g) {
                        if (AppState.connLog) ConnLog.startReader(File(filesDir, "access.log")) else { ConnLog.stopReader(); ConnLog.clear() }
                    }) return
                    if (!relaunch(g)) return
                    Thread.sleep(1500); lastStart = System.currentTimeMillis()
                    if (!confirmRelaunch(g, cur.name)) return
                }
                continue
            }
            val changed = synchronized(pidLock) {
                if (g != gen) return
                netChanged.also { if (it) netChanged = false }
            }
            if (changed) {
                wd.reset()
                if (!beginXrayRestart(g)) return
                if (!sessions.commit(g) { state = "Смена сети…"; updateNotification(state) }) return
                if (!retireProcess(g)) return
                Thread.sleep(300)
                if (g != gen || pfd == null) return
                if (!sessions.commit(g) { File(Pinger.probePath).delete() }) return
                if (!relaunch(g)) return
                Thread.sleep(1500); lastStart = System.currentTimeMillis()
                if (!confirmRelaunch(g, name)) return
                continue
            }
            val checkedPid = pid
            val isAlive = Native.isRunning(checkedPid)
            val processDecision = WatchProcessEpoch.afterAlive(
                g, gen, pfd != null, checkedPid, pid, isAlive, restarts
            )
            if (processDecision == WatchProcessDecision.IGNORE) return
            if (processDecision == WatchProcessDecision.RUNNING) {
                val raw = runCatching { LogTail.read(logFile) }.getOrDefault("")
                if (!FailoverEpoch.canModify(g, gen, pfd != null)) return
                if (!sessions.commit(g) {
                    logTail = raw.takeLast(1500)
                    hint = if (listOf("i/o timeout", "connection refused", "REALITY", "no such host").any { it in raw.takeLast(800) }) friendly(raw.takeLast(800)) else ""
                }) return
                val now = System.currentTimeMillis()
                if (now - lastStart > 60_000) restarts = 0
                if (connected && HyRestart.due(AppState.hyRestart, usesHy, AppState.hyRestartMin, now - lastStart)) {
                    // Hysteria2 по таймеру: Xray перезапускается, туннель остаётся открытым
                    wd.reset()
                    if (!beginXrayRestart(g)) return
                    if (!sessions.commit(g) { state = "Перезапуск Xray (Hysteria2)…"; updateNotification(state) }) return
                    if (!retireProcess(g)) return
                    Thread.sleep(300)
                    if (g != gen || pfd == null) return
                    if (!sessions.commit(g) { File(Pinger.probePath).delete() }) return
                    if (!relaunch(g)) return
                    Thread.sleep(1500); lastStart = System.currentTimeMillis()
                    if (!confirmRelaunch(g, name)) return
                    continue
                }
                if (AppState.autoSwitch && !switching && !wd.disabled && connected && !selectedIsAuto() && now - lastStart > 12_000 && now - lastCheck >= 10_000) {
                    lastCheck = now
                    val r = probeOk(5000)
                    // A blocking HEAD result must not affect health, failover or UI after STOP/new START.
                    if (!FailoverEpoch.canModify(g, gen, pfd != null)) return
                    val networkAvailable = hasNetwork()
                    if (!FailoverEpoch.canModify(g, gen, pfd != null)) return
                    if (r.note != HeadProbe.PROXY_UNAVAILABLE) AppState.servers.firstOrNull { it.id == AppState.selectedId }?.let { Health.add(it.link, r.ms >= 0, r.ms) }
                    when (wd.onResult(r.ms >= 0, r.note, networkAvailable)) {
                        Failover.Verdict.DISABLED -> AppState.message = "Автопереключение отключено: служебный сокет недоступен"
                        Failover.Verdict.SWITCH -> {
                            if (!failover(g)) return
                            name = AppState.servers.firstOrNull { it.id == AppState.selectedId }?.name ?: name
                            lastStart = System.currentTimeMillis(); lastCheck = lastStart; restarts = 0
                        }
                        else -> {}
                    }
                }
                Thread.sleep(1000)
            } else {
                if (processDecision == WatchProcessDecision.FAILED) { if (clearDeadProcess(g, checkedPid)) fail(g, "xray остановился", withLog = true); return }   // only current watcher can fail its session
                if (!beginXrayRestart(g)) return
                restarts++
                if (!sessions.commit(g) { state = "Переподключение ($restarts/3)…"; updateNotification(state) }) return
                Thread.sleep(restarts * 1000L)
                if (g != gen || pfd == null) return
                if (!sessions.commit(g) { File(Pinger.probePath).delete() }) return
                if (!relaunch(g)) return
                Thread.sleep(1500); lastStart = System.currentTimeMillis()
                if (!confirmRelaunch(g, name)) return
            }
        }
    }

    /** Игровой режим: постоянный туннель через служебный сокет, замер раз в 2 с; пинг, джиттер и потери в приложении и в уведомлении. */
    private fun gameMon(g: Int, name: String) {
        var tun: Tunnel? = null; var tgt = ""; var lastNote = 0L
        val buf = ArrayDeque<Int>()
        try {
        while (g == gen && pfd != null) {   // не pid: при перезапуске Xray он на время равен 0, и мониторинг выходил насовсем
            if (!AppState.gameMode || !connected || Pinger.probePath.isEmpty()) {
                tun?.close(); tun = null; tgt = ""; buf.clear()
                if (!sessions.commit(g) { if (AppState.gameLive != null) AppState.gameLive = null }) return
                try { Thread.sleep(1500) } catch (_: InterruptedException) { return }
                continue
            }
            val target = AppState.gameTarget
            if (tun == null || tgt != target) {
                tun?.close(); buf.clear(); tgt = target
                val t = GameStats.parseTarget(target) ?: Target("cp.cloudflare.com", 80, "/generate_204")
                tun = Tunnel(Pinger.connector(Pinger.probePath), t.host, t.port, t.path, 3000).also { if (it.open() >= 0) it.ping() }   // прогрев не считается
            }
            val r = tun!!.ping()
            if (r < 0 && tun.open() >= 0) tun.ping()
            buf.addLast(r); while (buf.size > 40) buf.removeFirst()
            val live = GameStats.live(buf.toList())
            if (!sessions.commit(g) { if (AppState.gameTarget == target && AppState.gameMode && connected && !switching) AppState.gameLive = live }) return
            val now = System.currentTimeMillis()
            if (now - lastNote > 6000 && connected && !switching && AppState.gameTarget == target && AppState.gameMode) { lastNote = now; val activeName = AppState.servers.firstOrNull { it.id == AppState.selectedId }?.name ?: name; updateNotification("Подключено: $activeName · " + if (live.avg >= 0) "пинг ${live.avg} мс · джиттер ${live.jitter} мс · потери ${live.loss}%" else "нет ответа") }
            try { Thread.sleep(2000) } catch (_: InterruptedException) { return }
        }
        } finally {
            runCatching { tun?.close() }
            sessions.commit(g) { AppState.gameLive = null }
        }
    }

    /** Try all candidates, then the previous route. Every failure preserves Android TUN. */
    private fun failover(g: Int): Boolean {
        val current = { FailoverEpoch.canModify(g, gen, pfd != null) }
        if (!current()) return false
        val cur = AppState.selectedId
        val cands = Failover.candidates(AppState.servers.filter { !it.isAuto }, cur, AppState.favs.toSet(), { Health.rank(it.link, AppState.pings[it.id]?.takeIf { p -> p > 0 }) })
        if (cands.isEmpty()) return true
        val previous = AppState.servers.firstOrNull { it.id == cur }
        if (previous == null) {
            manualSwitchFailClosed(g, "прежний сервер не найден")
            return false
        }
        val previousSession = since
        // Also routes unexpected watcher exceptions through the TUN-preserving failure path.
        if (!sessions.commit(g) {
            switching = true
            ConnectionEvidence.invalidate()
            state = "Сервер не отвечает, ищу другой…"; updateNotification(state)
        }) return false
        val result = FailoverRecovery.run(previous, cands, current) { attemptFailoverServer(g, it) }
        if (!current() || result.outcome == RecoveryOutcome.CANCELLED) return false
        val chosen = result.server
        if (chosen == null) {
            manualSwitchFailClosed(g, "кандидаты и прежний сервер не ответили")
            return false
        }
        synchronized(pidLock) {
            if (!current()) return false
            if (!Native.isRunning(pid)) {
                manualSwitchFailClosed(g, "Xray завершился после проверки")
                return false
            }
            AppState.selectedId = chosen.id; AppState.save()
            since = maxOf(System.currentTimeMillis(), previousSession + 1)
            connected = true; busy = false; blocked = false; switching = false
            state = "Подключено: ${chosen.name}"
            hint = if (result.outcome == RecoveryOutcome.RESTORED) "Автопереключение не удалось: прежний сервер восстановлен" else ""
            VpnEventHistory.record(if (result.outcome == RecoveryOutcome.RESTORED)
                VpnEventType.AUTO_SWITCH_RESTORED else VpnEventType.AUTO_SWITCHED)
        if (AppState.connLog) ConnLog.startReader(File(filesDir, "access.log"))
        else { ConnLog.stopReader(); ConnLog.clear() }
        updateNotification(state); tileRefresh()
        AppState.message = if (result.outcome == RecoveryOutcome.RESTORED)
            "Автопереключение не удалось: прежний сервер восстановлен"
            else "Сервер не отвечал. Переключился на ${chosen.name}"
        }
        return true
    }

    /** A failed spawn is recoverable here: the next candidate must still get a chance. */
    private fun attemptFailoverServer(g: Int, server: Server): Boolean {
        val current = { FailoverEpoch.canModify(g, gen, pfd != null) }
        if (!current()) return false
        val prepared = runCatching { prepare(g, server) }.isSuccess
        if (!current() || !prepared) return false
        if (!beginXrayRestart(g) || !retireProcess(g)) return false
        Thread.sleep(300)
        if (!current() || !relaunch(g, recoverableFailure = true)) return false
        Thread.sleep(1500)
        if (!current()) return false
        val candidatePid = pid
        if (!Native.isRunning(candidatePid)) return false
        var replied = probeOk(6000).ms >= 0
        if (!current()) return false
        if (!replied) replied = probeOk(6000).ms >= 0
        if (!current()) return false
        return replied && pid == candidatePid && Native.isRunning(candidatePid)
    }

    /** Скорость для главного экрана считается здесь, а не в интерфейсе: график не обнуляется при смене вкладки. */
    private fun speedMon(g: Int) {
        val uid = android.os.Process.myUid()
        var lr = TrafficStats.getUidRxBytes(uid); var lt = TrafficStats.getUidTxBytes(uid); var t = System.nanoTime()
        val r0 = lr; val t0 = lt
        if (!sessions.commit(g) { Speed.reset() }) return
        var lastSave = System.currentTimeMillis()
        var mobile = TrafficLog.mobileNow(this); var step = 0   // тип сети для статистики (Wi-Fi или мобильная) проверяется раз в 5 секунд
        try {
        while (g == gen && pfd != null) {
            try { Thread.sleep(1000) } catch (_: InterruptedException) { return }
            if (g != gen || pfd == null) return
            if (step++ % 5 == 4) mobile = TrafficLog.mobileNow(this)
            val r = TrafficStats.getUidRxBytes(uid); val x = TrafficStats.getUidTxBytes(uid); val now = System.nanoTime()
            val sec = ((now - t) / 1e9).coerceAtLeast(0.2)
            val d = ((r - lr).coerceAtLeast(0) / sec).toLong(); val u = ((x - lt).coerceAtLeast(0) / sec).toLong()
            if (!sessions.commit(g) {
                Speed.add(d, u, (r - r0) + (x - t0))
                if (lr >= 0 && lt >= 0 && r >= 0 && x >= 0) TrafficLog.add(TrafficLog.today(), (r - lr).coerceAtLeast(0), (x - lt).coerceAtLeast(0), mobile)
            }) return
            // «Показывать скорость в уведомлении» (по умолчанию выключено): раз в секунду, только пока подключено
            if (!sessions.commit(g) {
                if (AppState.notifSpeed && connected && state.startsWith("Подключено")) updateNotification("$state · ↓ ${speed(d)} ↑ ${speed(u)}")
            }) return
            if (System.currentTimeMillis() - lastSave > 60_000) { lastSave = System.currentTimeMillis(); TrafficLog.save(this); TrafficLimit.check(this) }
            lr = r; lt = x; t = now
        }
        } finally { sessions.commit(g) { TrafficLog.save(this) } }
    }

    /** [keepTun]: туннель остаётся открытым (kill switch при переподключении); закрыть его должен тот, кто открыл новый или решил отключиться. */
    private fun stop(g: Int, user: Boolean, keepTun: Boolean = false): Boolean = sessions.commit(g) {
        ConnectionEvidence.invalidate()
        val p = pid
        Native.stop(p)
        pid = 0
        unregisterNet()
        ConnLog.stopReader(); ConnLog.clear(); runCatching { File(filesDir, "access.log").delete() }
        runCatching { Health.save(this) }
        runCatching { File(filesDir, "config.json").delete() }   // в конфигурации ключи сервера
        if (!keepTun) { runCatching { pfd?.close() }; pfd = null }
        connected = false; busy = false; blocked = false; switching = false; pendingSwitchId = null; hint = ""; since = 0L; Pinger.probePath = ""; Speed.reset()
        AppState.myIp = ""
        AppState.gameLive = null
        netChanged = false
        TrafficLog.save(this)
        if (!keepTun) { alwaysOn = null; lockdown = null }   // системные настройки могли измениться; до следующего подключения Shield не должен считать их проверенными
        if (user) {
            state = "Отключено"
            VpnEventHistory.record(VpnEventType.STOPPED)
        } else if (!state.startsWith("Ошибка")) state = "Отключено"
        tileRefresh()
    }

    override fun onRevoke() {
        val g = advanceSession()
        if (stop(g, true)) sessions.commit(g) { stopForegroundAndSelf() }
        super.onRevoke()
    }
    override fun onDestroy() {
        val g = advanceSession()
        stop(g, false)
        super.onDestroy()
    }
}
