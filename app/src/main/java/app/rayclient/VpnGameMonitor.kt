package app.rayclient

/** Игровой режим: постоянный туннель через служебный сокет, замер раз в 2 с; HTTP-время ответа, разброс и запросы без ответа в приложении и уведомлении. */
internal fun runVpnGameMonitor(g: Int, name: String, sessions: VpnSessionGate,
                               tunnelOpen: () -> Boolean, currentProbeOwner: () -> VpnProbeOwner?,
                               updateNotification: (String) -> Unit) {
    var tun: Tunnel? = null; var tgt = ""; var lastNote = 0L
    var owner: VpnProbeOwner? = null
    val buf = ArrayDeque<Int>()
    try {
    while (g == sessions.generation && tunnelOpen()) {   // не pid: при перезапуске Xray он на время равен 0, и мониторинг выходил насовсем
        val captured = synchronized(sessions.lock) { if (AppState.gameMode) currentProbeOwner() else null }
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
            if (VpnProbeOwner.accepts(captured, currentProbeOwner()) && AppState.gameTarget == target && AppState.gameMode) {
                buf.addLast(r); while (buf.size > 40) buf.removeFirst()
                val live = GameStats.live(buf.toList())
                AppState.gameLive = live
                val now = System.currentTimeMillis()
                if (now - lastNote > 6000) { lastNote = now; val activeName = AppState.servers.firstOrNull { it.id == AppState.selectedId }?.name ?: name; updateNotification("Подключено: $activeName · " + if (live.avg >= 0) "HTTP ${live.avg} мс · Разброс HTTP: ${live.jitter} мс · Без HTTP-ответа: ${live.loss}%" else "Нет HTTP-ответа") }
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
