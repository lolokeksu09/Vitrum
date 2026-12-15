package app.rayclient

import android.content.Context
import android.net.TrafficStats

/** Скорость для главного экрана считается здесь, а не в интерфейсе: график не обнуляется при смене вкладки. */
internal fun runVpnTrafficMonitor(context: Context, g: Int, sessions: VpnSessionGate,
                                  tunnelOpen: () -> Boolean, updateNotification: (String) -> Unit) {
    val uid = android.os.Process.myUid()
    val startedAt = System.nanoTime()
    val sampler = VpnTrafficSampler(TrafficStats.getUidRxBytes(uid), TrafficStats.getUidTxBytes(uid), startedAt)
    if (!sessions.commit(g) { Speed.reset() }) return
    val maintenance = VpnTrafficMaintenance(startedAt)
    val network = VpnTrafficNetworkSampling()
    try {
    while (g == sessions.generation && tunnelOpen()) {
        try { Thread.sleep(1000) } catch (_: InterruptedException) { return }
        if (g != sessions.generation || !tunnelOpen()) return
        val r = TrafficStats.getUidRxBytes(uid); val x = TrafficStats.getUidTxBytes(uid); val now = System.nanoTime()
        val sample = sampler.sample(r, x, now)
        // Do not enumerate Android networks while there are no bytes to classify.
        // Keep the classification read outside the session lock, as before.
        val mobile = network.mobileFor(sample, now) { TrafficLog.mobileNow(context) }
        val d = sample.downPerSecond; val u = sample.upPerSecond
        if (!sessions.commit(g) {
            Speed.add(d, u, sample.sessionTotal)
            if (sample.hasTrafficDelta) TrafficLog.add(TrafficLog.today(), sample.rxDelta, sample.txDelta, mobile)
            // «Показывать скорость в уведомлении» (по умолчанию выключено): раз в секунду, только пока подключено
            if (AppState.notifSpeed && RayVpnService.connected && RayVpnService.state.startsWith("Подключено")) updateNotification("${RayVpnService.state} · ↓ ${speed(d)} ↑ ${speed(u)}")
            if (maintenance.due(now)) {
                TrafficLog.save(context)
                TrafficLimit.check(context)
            }
        }) return
    }
    } finally { sessions.commit(g) { TrafficLog.save(context) } }
}
