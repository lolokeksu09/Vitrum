package app.rayclient

import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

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
        internal var failoverAdvisory by mutableStateOf<FailoverAdvisory?>(null)
        var since by mutableLongStateOf(0L)
        /** Ответ системы собственной службе: запущена ли она как «Постоянный VPN» и включена ли блокировка соединений без VPN (Android 10+). */
        var alwaysOn by mutableStateOf<Boolean?>(null)
        var lockdown by mutableStateOf<Boolean?>(null)
        private val reloadRequests = VpnReloadRequests()
        /** Перечитать настройки и перезапустить Xray, не закрывая туннель (например, после нового правила). */
        fun requestReload() { ConnectionEvidence.invalidate(); reloadRequests.request() }

        /** Network automation must use the same guarded switch path as a user action. */
        fun canAutoSwitch(): Boolean = !busy && !switching && !reloadRequests.pending && !AppState.quickBusy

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
                    networkEvidence = NetworkEvidenceState()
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
    private val foregroundUi = VpnForegroundUi(this)

    private fun goForeground(text: String): Boolean = try {
        foregroundUi.start(text)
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

    private fun updateNotification(text: String) = foregroundUi.update(text)

    private fun tileRefresh() = foregroundUi.refreshSurfaces()

    private fun stopForegroundAndSelf() {
        foregroundUi.stop()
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
            retireBlocked(g, "Ошибка: $text",
                "Kill switch: интернет заблокирован, пока вы не отключитесь",
                "Kill switch: трафик заблокирован", notifyUser = false)
            return
        }
        sessions.retire(g) { next ->
            workers.cancel()
            if (stop(next, false)) {
                state = "Ошибка: $text"
                updateNotification(state)
                stopForegroundAndSelf()
            }
        }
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

    /** Network and periodic restarts use the same TUN-preserving lifecycle. */
    private fun restartCurrentRoute(g: Int, name: String, message: String,
                                    eligible: () -> Boolean, onBegin: () -> Unit): RouteRestartDecision {
        val admission = sessions.admitRouteRestart(g, { pfd != null }, eligible) {
            onBegin()
            beginXrayRestart(g)
            state = message
            updateNotification(state)
            // Child retirement already uses pidLock. Keep that existing lock
            // across admission as well, so committed network loss cannot slip into the gap.
            retireProcess(g)
        }
        if (admission != RouteRestartDecision.PROCEED) return admission
        Thread.sleep(300)
        if (g != gen || pfd == null) return RouteRestartDecision.ABORTED
        if (!sessions.commit(g) { File(Pinger.probePath).delete() }) return RouteRestartDecision.ABORTED
        if (!relaunch(g)) return RouteRestartDecision.ABORTED
        Thread.sleep(1500)
        return if (confirmRelaunch(g, name)) RouteRestartDecision.PROCEED else RouteRestartDecision.ABORTED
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
        val prepared = VpnConfigPreparation.build(this, sv, sock.absolutePath, accessPath) { AppState.routingOptions() }
        if (!sessions.commit(g) {
                sock.parentFile?.mkdirs()
                cfgPath = writeConfig(prepared.text)
                sock.delete()
                acc.delete()
                Pinger.probePath = sock.absolutePath
                usesHy = prepared.hysteria
            }) throw ObsoleteVpnSession()
        return prepared.parsed
    }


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
                        networkEvidence, network, NetworkEvidencePolicy.established(pfd != null, since, blocked),
                        AppState.reconnectNet
                    )
                    networkEvidence = change.state
                    if (change.invalidateProof) {
                        ConnectionEvidence.invalidate()
                        VpnEventHistory.record(VpnEventType.NETWORK_AVAILABLE)
                    }
                    }
                }

                override fun onLost(network: Network) {
                    synchronized(pidLock) {
                    if (gen != owner || netCb !== this) return
                    val change = NetworkEvidencePolicy.lost(networkEvidence, network,
                        NetworkEvidencePolicy.established(pfd != null, since, blocked))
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
        var logReady = false
        try {
            if (!sessions.commit(g) {
                if (!stop(g, false, keepTun = oldTun != null)) throw ObsoleteVpnSession()
                busy = true; state = "Подключение…"; logTail = ""; hint = ""
                logFile = File(filesDir, "xray.log")
                logFile.writeText("")
                logReady = true
            }) return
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
        } catch (e: Exception) { fail(g, e.message ?: e.javaClass.simpleName, withLog = logReady) }
    }

    /**
     * Manual switching is performed by the existing watcher, not by the UI.
     * Keep Android TUN open while Xray is replaced; selectedId changes only after
     * an actual HTTP response via the candidate's own Unix socket. Failure tries
     * to restore the previous server, otherwise leaves TUN open and blocked.
     */
    private fun manualSwitch(g: Int, targetId: String, currentName: String): String? {
        val (previous, target, previousSession) = synchronized(pidLock) {
            if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null)) return null
            val previous = AppState.servers.firstOrNull { it.id == AppState.selectedId }
            val target = AppState.servers.firstOrNull { it.id == targetId }
            if (previous == null || target == null || previous.id == target.id) {
                switching = false
                AppState.message = if (previous == null || target == null) "Сервер для переключения не найден"
                    else "Сервер уже выбран"
                val name = previous?.name ?: currentName
                state = "Подключено: $name"
                updateNotification(state)
                // A missing catalog entry is not a reason to terminate a live watcher.
                return name
            }
            val session = since
            if (!beginXrayRestart(g)) return null
            state = "Переключение: ${target.name}…"
            updateNotification(state)
            Triple(previous, target, session)
        }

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

        val committed = synchronized(pidLock) {
            if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null) || pid != candidatePid)
                return null
            if (!Native.isRunning(candidatePid)) return@synchronized false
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
            true
        }
        if (!committed) return restoreManualSwitch(g, previous, previousSession, "Xray нового сервера завершился")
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
            if (!Native.isRunning(restorePid)) {
                manualSwitchFailClosed(g, "$why; прежний Xray завершился")
                return null
            }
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
        val text = "Ошибка смены сервера: трафик заблокирован"
        retireBlocked(g, text,
            "TUN сохранён. ${why.take(120)}. Отключайте VPN только если допускаете прямой доступ.",
            text, notifyUser = true)
        }
    }

    /** Both terminal failure paths retire all runtime owners without closing the Android TUN.
     * The next explicit START/STOP receives a fresh generation. */
    private fun retireBlocked(g: Int, status: String, advice: String, notification: String, notifyUser: Boolean) {
        sessions.retire(g) {
            workers.cancel()
            releaseRuntime()
            connected = false; busy = false; blocked = true; switching = false; since = 0L
            state = status; hint = advice
            VpnEventHistory.record(VpnEventType.FAIL_CLOSED)
            if (notifyUser) AppState.message = state
            updateNotification(notification); tileRefresh()
        }
    }

    /** Проверка связи через туннель: HEAD через служебный сокет. Ошибки самого сокета не считаются сбоем сервера. */
    /** Capture and compare under pidLock; never hold the lock during network IO. */
    private fun probeOwner(g: Int): VpnProbeOwner? {
        if (g != gen || pfd == null || pid <= 0 || !connected || busy || blocked ||
            switching || networkEvidence.lost || networkEvidence.reconnectPending ||
            reloadRequests.pending || Pinger.probePath.isBlank()) return null
        val server = AppState.servers.firstOrNull { it.id == AppState.selectedId } ?: return null
        return VpnProbeOwner(FailoverObservationOwner(since, server.id, ConnectionEvidence.token, pid),
            server.link, Pinger.probePath)
    }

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
        var restarts = 0
        val timing = ConnectionWatchTiming(android.os.SystemClock::elapsedRealtime)
        val wd = OwnedFailoverWatch()
        val advisory = SmartFailoverWatch()
        while (g == gen && pid > 0) {
            val owner = synchronized(pidLock) { probeOwner(g)?.takeIf { AppState.autoSwitch && !selectedIsAuto() } }
            wd.sync(owner)
            if (!AppState.autoSwitch || selectedIsAuto()) {
                advisory.reset()
                if (!sessions.commit(g) { failoverAdvisory = null }) return
            }
            val requested = synchronized(pidLock) {
                if (g != gen) return
                pendingSwitchId.also { pendingSwitchId = null }
            }
            if (requested != null) {
                if (!switching) continue
                val nextName = manualSwitch(g, requested, name)
                if (!ManualSwitchEpoch.mayProceed(g, gen, pfd != null) || nextName == null) return
                name = nextName
                timing.restarted(resetCheck = true); restarts = 0
                wd.reset()
                advisory.reset()
                if (!sessions.commit(g) { failoverAdvisory = null }) return
                continue
            }
            val reload = synchronized(pidLock) {
                if (g != gen) return
                reloadRequests.claim()
            }
            if (reload) {
                wd.reset()
                advisory.reset()
                if (!sessions.commit(g) { failoverAdvisory = null }) return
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
                    Thread.sleep(1500); timing.restarted()
                    if (!confirmRelaunch(g, cur.name)) return
                }
                continue
            }
            if (networkEvidence.reconnectPending) {
                val restart = restartCurrentRoute(g, name, "Смена сети…", eligible = {
                    val (next, claimed) = NetworkEvidencePolicy.claimReconnect(networkEvidence, AppState.reconnectNet)
                    networkEvidence = next
                    claimed
                }, onBegin = {
                    wd.reset()
                    advisory.reset()
                    failoverAdvisory = null
                })
                when (restart) {
                    RouteRestartDecision.ABORTED -> return
                    RouteRestartDecision.PROCEED -> { timing.restarted(); continue }
                    RouteRestartDecision.DEFERRED -> Unit
                }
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
                val now = timing.now()
                if (timing.stable(now)) restarts = 0
                if (connected && NetworkEvidencePolicy.allowPeriodicRestart(networkEvidence) &&
                    HyRestart.due(AppState.hyRestart, usesHy, AppState.hyRestartMin, timing.sinceStart(now))) {
                    // Recheck the same conditions at child retirement, not only at the first observation.
                    val restart = restartCurrentRoute(g, name, "Перезапуск Xray (Hysteria2)…", eligible = {
                        connected && NetworkEvidencePolicy.allowPeriodicRestart(networkEvidence) &&
                            HyRestart.due(AppState.hyRestart, usesHy, AppState.hyRestartMin, timing.sinceStart(timing.now()))
                    }, onBegin = {
                        wd.reset()
                        advisory.reset()
                        failoverAdvisory = null
                    })
                    when (restart) {
                        RouteRestartDecision.ABORTED -> return
                        RouteRestartDecision.PROCEED -> { timing.restarted(); continue }
                        RouteRestartDecision.DEFERRED -> Unit
                    }
                }
                if (AppState.autoSwitch && !switching && !wd.disabled && connected && !selectedIsAuto() && timing.probeDue(now)) {
                    timing.checked(now)
                    val observation = synchronized(pidLock) {
                        probeOwner(g)?.takeIf { AppState.autoSwitch && !selectedIsAuto() }
                    } ?: continue
                    val r = HeadProbe.head(HEALTH_URL, Pinger.connector(observation.path), 5000, false)
                    val networkAvailable = hasNetwork()
                    var verdict: Failover.Verdict? = null
                    if (!sessions.commit(g) {
                        val current = probeOwner(g)?.takeIf { AppState.autoSwitch && !selectedIsAuto() }
                        verdict = wd.accept(observation, current, r.ms >= 0, r.note, networkAvailable)
                        if (verdict != null) {
                            failoverAdvisory = advisory.observe(observation.route, r.ms, r.note, networkAvailable, System.currentTimeMillis())
                            if (networkAvailable && r.note != HeadProbe.PROXY_UNAVAILABLE)
                                Health.add(observation.link, r.ms >= 0, r.ms)
                            if (verdict == Failover.Verdict.DISABLED)
                                AppState.message = "Автопереключение отключено: служебный сокет недоступен"
                        } else {
                            advisory.reset()
                            failoverAdvisory = null
                        }
                    }) return
                    when (verdict) {
                        Failover.Verdict.SWITCH -> {
                            if (!failover(g, observation)) return
                            advisory.reset()
                            if (!sessions.commit(g) { failoverAdvisory = null }) return
                            name = AppState.servers.firstOrNull { it.id == AppState.selectedId }?.name ?: name
                            timing.restarted(resetCheck = true); restarts = 0
                        }
                        else -> {}
                    }
                }
                Thread.sleep(1000)
            } else {
                if (processDecision == WatchProcessDecision.FAILED) { if (clearDeadProcess(g, checkedPid)) fail(g, "xray остановился", withLog = true); return }   // only current watcher can fail its session
                if (!beginXrayRestart(g)) return
                val current = { g == gen && pfd != null }
                val recovery = CrashRestart.run(restarts, current) { attempt ->
                    if (!sessions.commit(g) {
                        state = "Переподключение ($attempt/3)…"
                        updateNotification(state)
                    }) return@run false
                    Thread.sleep(attempt * 1000L)
                    if (!current()) return@run false
                    if (!sessions.commit(g) { File(Pinger.probePath).delete() }) return@run false
                    relaunch(g, recoverableFailure = true)
                }
                restarts = recovery.attempts
                when (recovery.outcome) {
                    CrashRestartOutcome.CANCELLED -> return
                    CrashRestartOutcome.EXHAUSTED -> {
                        fail(g, "xray не запустился", withLog = true)
                        return
                    }
                    CrashRestartOutcome.STARTED -> {
                        Thread.sleep(1500); timing.restarted()
                        if (!confirmRelaunch(g, name)) return
                    }
                }
            }
        }
    }

    /** Игровой режим: постоянный туннель через служебный сокет, замер раз в 2 с; пинг, джиттер и потери в приложении и в уведомлении. */
    private fun gameMon(g: Int, name: String) {
        var tun: Tunnel? = null; var tgt = ""; var lastNote = 0L
        var owner: VpnProbeOwner? = null
        val buf = ArrayDeque<Int>()
        try {
        while (g == gen && pfd != null) {   // не pid: при перезапуске Xray он на время равен 0, и мониторинг выходил насовсем
            val captured = synchronized(pidLock) { probeOwner(g)?.takeIf { AppState.gameMode } }
            if (captured == null) {
                tun?.close(); tun = null; tgt = ""; owner = null; buf.clear()
                if (!sessions.commit(g) { if (AppState.gameLive != null) AppState.gameLive = null }) return
                try { Thread.sleep(1500) } catch (_: InterruptedException) { return }
                continue
            }
            val target = AppState.gameTarget
            if (tun == null || tgt != target || owner != captured) {
                tun?.close(); buf.clear(); tgt = target; owner = captured; lastNote = 0L
                if (!sessions.commit(g) { AppState.gameLive = null }) return
                val t = GameStats.parseTarget(target) ?: Target("cp.cloudflare.com", 80, "/generate_204")
                tun = Tunnel(Pinger.connector(captured.path), t.host, t.port, t.path, 3000).also { if (it.open() >= 0) it.ping() }   // прогрев не считается
            }
            val r = tun!!.ping()
            if (r < 0 && tun.open() >= 0) tun.ping()
            if (!sessions.commit(g) {
                if (VpnProbeOwner.accepts(captured, probeOwner(g)) && AppState.gameTarget == target && AppState.gameMode) {
                    buf.addLast(r); while (buf.size > 40) buf.removeFirst()
                    val live = GameStats.live(buf.toList())
                    AppState.gameLive = live
                    val now = System.currentTimeMillis()
                    if (now - lastNote > 6000) { lastNote = now; val activeName = AppState.servers.firstOrNull { it.id == AppState.selectedId }?.name ?: name; updateNotification("Подключено: $activeName · " + if (live.avg >= 0) "пинг ${live.avg} мс · джиттер ${live.jitter} мс · потери ${live.loss}%" else "нет ответа") }
                } else {
                    buf.clear()
                    owner = null
                    AppState.gameLive = null
                }
            }) return
            try { Thread.sleep(2000) } catch (_: InterruptedException) { return }
        }
        } finally {
            runCatching { tun?.close() }
            sessions.commit(g) { AppState.gameLive = null }
        }
    }

    /** Try all candidates, then the previous route. Every failure preserves Android TUN. */
    private fun failover(g: Int, observation: VpnProbeOwner): Boolean {
        val current = { FailoverEpoch.canModify(g, gen, pfd != null) }
        if (!current()) return false
        val cur = observation.route.serverId
        val cands = Failover.candidates(AppState.servers.filter { !it.isAuto }, cur, AppState.favs.toSet(), { Health.rank(it.link, AppState.pings[it.id]?.takeIf { p -> p > 0 }) })
        if (cands.isEmpty()) return true
        // Ranking can take time; admit only a still-current observation. A queued manual
        // switch/reload or network transition must win before any candidate is launched.
        val previousSession = observation.route.session
        val previous = synchronized(pidLock) {
            if (!current()) return false
            if (!AppState.autoSwitch || selectedIsAuto() || probeOwner(g) != observation) return true
            val server = AppState.servers.firstOrNull { it.id == cur && it.link == observation.link } ?: return true
            switching = true
            ConnectionEvidence.invalidate()
            state = "Сервер не отвечает, ищу другой…"; updateNotification(state)
            server
        }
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
        val startedAt = System.nanoTime()
        val sampler = VpnTrafficSampler(TrafficStats.getUidRxBytes(uid), TrafficStats.getUidTxBytes(uid), startedAt)
        if (!sessions.commit(g) { Speed.reset() }) return
        val maintenance = VpnTrafficMaintenance(startedAt)
        var mobile = TrafficLog.mobileNow(this); var step = 0   // тип сети для статистики (Wi-Fi или мобильная) проверяется раз в 5 секунд
        try {
        while (g == gen && pfd != null) {
            try { Thread.sleep(1000) } catch (_: InterruptedException) { return }
            if (g != gen || pfd == null) return
            if (step++ % 5 == 4) mobile = TrafficLog.mobileNow(this)
            val r = TrafficStats.getUidRxBytes(uid); val x = TrafficStats.getUidTxBytes(uid); val now = System.nanoTime()
            val sample = sampler.sample(r, x, now)
            val d = sample.downPerSecond; val u = sample.upPerSecond
            if (!sessions.commit(g) {
                Speed.add(d, u, sample.sessionTotal)
                if (sample.hasTrafficDelta) TrafficLog.add(TrafficLog.today(), sample.rxDelta, sample.txDelta, mobile)
                // «Показывать скорость в уведомлении» (по умолчанию выключено): раз в секунду, только пока подключено
                if (AppState.notifSpeed && connected && state.startsWith("Подключено")) updateNotification("$state · ↓ ${speed(d)} ↑ ${speed(u)}")
                if (maintenance.due(now)) {
                    TrafficLog.save(this)
                    TrafficLimit.check(this)
                }
            }) return
        }
        } finally { sessions.commit(g) { TrafficLog.save(this) } }
    }

    /** Shared terminal runtime cleanup under pidLock. TUN ownership is deliberately separate. */
    private fun releaseRuntime() {
        ConnectionEvidence.invalidate()
        val p = pid
        Native.stop(p)
        pid = 0
        unregisterNet()
        ConnLog.stopReader(); ConnLog.clear(); runCatching { File(filesDir, "access.log").delete() }
        runCatching { Health.save(this) }
        runCatching { File(filesDir, "config.json").delete() }   // в конфигурации ключи сервера
        pendingSwitchId = null; pendingSwitchManual = true
        Pinger.probePath = ""; Speed.reset()
        AppState.myIp = ""
        AppState.gameLive = null
        failoverAdvisory = null
        // A persistence failure must not prevent release of the TUN or publication of
        // the fail-closed state. Retired monitor finally blocks cannot save for us.
        runCatching { TrafficLog.save(this) }
    }

    /** [keepTun]: туннель остаётся открытым (kill switch при переподключении); закрыть его должен тот, кто открыл новый или решил отключиться. */
    private fun stop(g: Int, user: Boolean, keepTun: Boolean = false): Boolean = sessions.commit(g) {
        releaseRuntime()
        if (!keepTun) { runCatching { pfd?.close() }; pfd = null }
        connected = false; busy = false; blocked = false; switching = false; hint = ""; since = 0L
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
