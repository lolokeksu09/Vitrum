package app.rayclient

import androidx.compose.runtime.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

// ---------- добавление / подписки ----------
private fun AppState.catalogSaveError() {
    message = if (frozen) "Не удалось подтвердить сохранение. Перезапустите приложение."
        else "Не удалось сохранить каталог: данные не изменены"
}

internal fun AppState.addInput(text: String, name: String = "") {
    synchronized(AppState) {
    if (frozen) return
    val t = text.trim()
    if (t.isEmpty()) return
    if (t.startsWith("http://")) { message = "Адрес без шифрования (http) не поддерживается. Нужна ссылка https://"; return }
    if (t.startsWith("https://")) {
        val sub = Sub(UUID.randomUUID().toString(), t, name.ifBlank { runCatching { URL(t).host }.getOrDefault("подписка") }, 0)
        val before = autoCatalogSnapshot()
        if (!commitCatalog(before.copy(subs = before.subs + sub))) { catalogSaveError(); return }
        refreshSub(sub)
    } else {
        var ok = 0; var bad = 0
        val before = autoCatalogSnapshot()
        val next = before.servers.toMutableList()
        val links = next.mapTo(HashSet()) { it.link }
        t.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { l ->
            runCatching { val p = Links.parse(l)
                if (!links.add(l)) { message = "Такие серверы уже есть"; return@forEach }
                next += Server(UUID.randomUUID().toString(), name.ifBlank { p.name }, l, null); ok++ }
                .onFailure { bad++; message = "Не удалось разобрать ссылку сервера. Проверьте формат." }
        }
        if (ok == 0) return
        if (!commitCatalog(before.withCatalog(next))) { catalogSaveError(); return }
        if (bad == 0) message = "Добавлено: $ok"
    }
    }
}

/** Resolve current identity and count pending work before starting any download. */
private fun AppState.reserveRefresh(s: Sub): SubscriptionRefreshLeases.Key? = synchronized(AppState) {
    val key = SubscriptionRefreshLeases.Key(s.id, refreshEpoch.token(s.id))
    if (Demo.active || !current(s, key.epoch)) return@synchronized null
    when (SubscriptionRefreshOwner.leases.acquire(key)) {
        SubscriptionRefreshLeases.Admission.ACCEPTED -> { subBusy++; key }
        SubscriptionRefreshLeases.Admission.DUPLICATE -> null
        SubscriptionRefreshLeases.Admission.FULL -> {
            message = "Очередь обновления подписок заполнена. Повторите позже."
            null
        }
    }
}

private fun AppState.releaseRefresh(key: SubscriptionRefreshLeases.Key) = synchronized(AppState) {
    SubscriptionRefreshOwner.leases.release(key)
    subBusy--
}

internal fun AppState.refreshSub(s: Sub, onDone: () -> Unit = {}) {
    val key = reserveRefresh(s) ?: run { onDone(); return }
    if (!SubscriptionRefreshOwner.queue.submit {
        try { fetchSub(s, expectedEpoch = key.epoch) }
        finally { releaseRefresh(key); onDone() }
    }) {
        releaseRefresh(key)
        message = "Очередь обновления подписок заполнена. Повторите позже."
        onDone()
    }
}

/** WorkManager keeps ownership of periodic execution; it never detaches a network task. */
internal fun AppState.refreshPeriodic(s: Sub, allowed: () -> Boolean) {
    if (!allowed()) return
    val key = reserveRefresh(s) ?: return
    try { fetchSub(s, expectedEpoch = key.epoch, allowed = allowed) }
    finally { releaseRefresh(key) }
}

/** User-Agent запросов к панели: по нему администратор заводит отдельное правило для Vitrum. Идентификатор устройства панели не передаётся. */
internal fun AppState.userAgent(): String = "Vitrum/" + (appVersion(ctx!!) ?: "0")

/** Обновления подписок идут по одному: параллельные потоки одновременно меняли общий список серверов и выбранный сервер. */
private val subLock = Any()
// State mutations use the short AppState monitor; downloads never hold it.
private val refreshEpoch = SubscriptionEpoch()
private fun AppState.current(s: Sub, epoch: Long, requireJson: Boolean = false): Boolean =
    !frozen && refreshEpoch.isCurrent(s.id, epoch) &&
        subs.any { it.id == s.id && it.url == s.url && (!requireJson || it.json) }

/** Общий срок на чтение ответа: таймаут чтения действует на каждый кусок, и медленная отдача по байту держала бы замок почти бесконечно. */
private const val RESPONSE_MS = 60_000L

internal fun AppState.fetchSub(s: Sub, urlOverride: String? = null, expectedEpoch: Long = synchronized(AppState) { refreshEpoch.token(s.id) }, allowed: () -> Boolean = { true }) {
    synchronized(subLock) {
        val epoch = synchronized(AppState) {
            if (!allowed() || !current(s, expectedEpoch)) return
            expectedEpoch
        }
        fun status(phase: SubscriptionRefreshPhase) = synchronized(AppState) {
            if (allowed() && current(s, epoch)) SubscriptionRefreshUi.set(s.id, phase)
        }
        status(SubscriptionRefreshPhase.DOWNLOADING)
        var connection: HttpURLConnection? = null
        try {
            val conn = (URL(urlOverride ?: s.url).openConnection() as HttpURLConnection).also { connection = it }
            conn.connectTimeout = 15000; conn.readTimeout = 20000
            conn.setRequestProperty("User-Agent", userAgent())
            val ctype = conn.contentType ?: "?"
            val headers = { n: String -> conn.getHeaderField(n)?.trim().orEmpty() }
            fun decB64(v: String) = if (v.startsWith("base64:")) runCatching { String(java.util.Base64.getDecoder().decode(v.removePrefix("base64:"))) }.getOrDefault("") else v
            val body = conn.inputStream.use { ins ->
                val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192); var total = 0; val until = System.currentTimeMillis() + RESPONSE_MS
                while (true) { val n = ins.read(buf); if (n < 0) break; total += n; if (total > 2_000_000) error("ответ подписки слишком большой"); if (System.currentTimeMillis() > until) error("ответ приходит слишком долго"); out.write(buf, 0, n) }
                out.toString("UTF-8").trim()
            }
            val text = if ("://" in body) body else runCatching {
                val x = body.filterNot { it.isWhitespace() }.replace('-', '+').replace('_', '/'); String(java.util.Base64.getDecoder().decode(x + "=".repeat((4 - x.length % 4) % 4)))
            }.getOrDefault(body)
            // метаданные: заголовок ответа, а если его нет, комментарий `#ключ: значение` в теле (тот же https-ответ панели, те же проверки)
            val cm = SubMetaParser.comments(text)
            fun hdr(n: String) = headers(n).ifEmpty { cm[n].orEmpty() }
            val info = hdr("subscription-userinfo").split(';').mapNotNull { p -> p.trim().split('=').takeIf { it.size == 2 }?.let { it[0].trim() to (it[1].trim().toLongOrNull() ?: 0L) } }.toMap()
            // адреса поддержки и запасной берём только из заголовков ответа: комментарий в тексте подписки может написать любой автор текста
            val meta = SubMetaParser.parse({ n -> if (n == "fallback-url") headers(n) else hdr(n) }, s.url)
            val title = decB64(hdr("profile-title")); val announce = decB64(hdr("announce")); val support = SubMetaParser.httpsUrl(headers("support-url")) ?: ""; val routingHdr = headers("routing")
            val freshCount = synchronized(AppState) {
            if (!allowed() || !current(s, epoch)) return
            // сервер с той же ссылкой сохраняет id: по нему лежат замеры, а выбранный сервер не теряется
            val known = servers.filter { it.subId == s.id && !it.isAuto }.associate { it.link to it.id }
            val fresh = text.lines().map { it.trim() }.filter { Links.isSupported(it) }.mapNotNull { l ->
                runCatching { Server(known[l] ?: UUID.randomUUID().toString(), Links.parse(l).name, l, s.id) }.getOrNull() }.distinctBy { it.link }
            if (fresh.isEmpty()) { status(SubscriptionRefreshPhase.UNSUPPORTED); message = SubscriptionErrorText.unsupportedResponse(ctype); return }
            val selectedBefore = servers.firstOrNull { it.id == selectedId }
            val routeProtected = RayVpnService.connected || RayVpnService.busy || RayVpnService.blocked || RayVpnService.switching
            val incomingLinks = fresh.mapTo(mutableSetOf()) { it.link }
            if (selectedBefore?.subId == s.id && !selectedBefore.isAuto &&
                !SubscriptionRefreshPolicy.mayApply(selectedBefore.subId, selectedBefore.link, s.id, incomingLinks, routeProtected)) {
                status(SubscriptionRefreshPhase.PROTECTED)
                message = "Обновление не применено: выбранный сервер исчез из подписки. Отключите VPN и повторите обновление."
                return
            }
            val before = autoCatalogSnapshot()
            val cur = before.subs.firstOrNull { it.id == s.id } ?: return
            val updated = cur.copy(
                name = if (title.isNotBlank() && cur.name == runCatching { URL(cur.url).host }.getOrNull()) title else cur.name,
                updated = System.currentTimeMillis(),
                used = (info["upload"] ?: 0) + (info["download"] ?: 0), total = info["total"] ?: 0, expire = info["expire"] ?: 0,
                support = support, announce = announce, routing = routingHdr,
                intervalH = meta.intervalH, refill = meta.refill, page = meta.page, fallback = meta.fallback ?: cur.fallback)
            if (!commitCatalog(before.refreshOrdinary(s.id, fresh, updated))) {
                SubscriptionRefreshUi.set(s.id, SubscriptionRefreshPhase.FAILED)
                catalogSaveError()
                return
            }
            meta.newUrl?.let { url -> if (updated.declinedUrl != url) pendingMove = s.id to url }
            if (activeProfile == "sub") subProfile()?.let { loadProfile(it) }
            message = "Подписка обновлена: ${fresh.size}"
            HappRouting.parse(routingHdr)?.dropped?.size?.takeIf { it > 0 }?.let { n -> message = "Подписка обновлена: ${fresh.size}. Пропущено слишком широких правил «напрямую»: $n" }
            fresh.size
            }
            if (s.json) {
                status(SubscriptionRefreshPhase.JSON)
                val n = fetchAuto(s, urlOverride ?: s.url, epoch, allowed)
                synchronized(AppState) {
                    if (allowed() && current(s, epoch, requireJson = true)) {
                        status(if (n == null) SubscriptionRefreshPhase.PARTIAL else SubscriptionRefreshPhase.DONE)
                        if (n != null) message = "Подписка обновлена: ${freshCount}, авто-серверов: $n"
                    }
                }
            } else status(SubscriptionRefreshPhase.DONE)

        } catch (e: Exception) {
            if (!allowed() || !synchronized(AppState) { current(s, epoch) }) return
            val fb = s.fallback
            if (urlOverride == null && fb.startsWith("https://")) { message = "Основной адрес недоступен, пробую запасной"; fetchSub(s, fb, epoch, allowed) } else { status(SubscriptionRefreshPhase.FAILED); message = "Ошибка обновления: ${SubscriptionErrorText.downloadFailure(e)}" }
        } finally {
            connection?.disconnect()
            synchronized(AppState) {
                if (!allowed() && current(s, epoch) &&
                    SubscriptionRefreshUi.states[s.id]?.phase in setOf(SubscriptionRefreshPhase.DOWNLOADING, SubscriptionRefreshPhase.JSON))
                    SubscriptionRefreshUi.clear(s.id)
            }
        }
    }
}

/** Читает ответ не больше limit байт (чужой файл не должен забить память и диск). */
private fun readLimited(u: URL, limit: Int): String = (u.openConnection() as HttpURLConnection).run {
    connectTimeout = 15000; readTimeout = 20000
    inputStream.use { ins ->
        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192); var total = 0; val until = System.currentTimeMillis() + RESPONSE_MS
        while (true) { val n = ins.read(buf); if (n < 0) break; total += n; if (total > limit) error("файл слишком большой"); if (System.currentTimeMillis() > until) error("ответ приходит слишком долго"); out.write(buf, 0, n) }
        out.toString("UTF-8")
    }
}

internal fun AppState.refreshAllSubs() = subs.toList().forEach { refreshSub(it) }

internal fun AppState.autoUpdate() {
    val day = 24 * 3600 * 1000L
    // сервис может сам попросить обновляться чаще или реже (profile-update-interval, в часах)
    fun periodOf(s: Sub) = (if (s.intervalH > 0) s.intervalH * 60 else updMinutes).coerceAtLeast(15) * 60_000L
    if (autoUpd) subs.toList().filter { System.currentTimeMillis() - it.updated > periodOf(it) }.forEach { refreshSub(it) }
    val wl = File(ctx!!.filesDir, "whitelist.txt")
    if (useWhitelist && System.currentTimeMillis() - wl.lastModified() > day) Thread {
        runCatching { Whitelist.clean(readLimited(URL(WHITELIST_URL), 2_000_000))?.let { wl.writeText(it) } }
    }.start()
    if (presets.any { p -> PRESETS.any { it.id == p && it.asns.isNotEmpty() } }) Thread { AsnPrefixes.refresh(ctx!!, presets.toSet(), force = false) }.start()
    val cm = ctx!!.getSystemService(android.net.ConnectivityManager::class.java)
    if (ruGeo && System.currentTimeMillis() - ruGeoAt > day && !cm.isActiveNetworkMetered) GeoData.update(ctx!!)
}

private fun AppState.mayDeleteServers(affectedServerIds: Set<String>): Boolean {
    val allowed = ServerDeletionPolicy.mayDelete(
        selectedId = selectedId,
        affectedServerIds = affectedServerIds,
        connected = RayVpnService.connected,
        busy = RayVpnService.busy,
        blocked = RayVpnService.blocked,
        switching = RayVpnService.switching
    )
    if (!allowed) message = "Сначала отключите VPN, чтобы удалить выбранный сервер."
    return allowed
}

internal fun AppState.delete(s: Server) {
    synchronized(AppState) {
    if (frozen) return
    if (!mayDeleteServers(setOf(s.id))) return
    val before = autoCatalogSnapshot()
    if (s.isAuto || s !in before.servers) return
    if (!commitCatalog(before.withCatalog(before.servers.filterNot { it == s }))) catalogSaveError()
    }
}

internal fun AppState.deleteSub(s: Sub) {
    synchronized(AppState) {
    if (frozen) return
    val affectedServerIds = servers.filter { it.subId == s.id }.mapTo(mutableSetOf()) { it.id }
    if (!mayDeleteServers(affectedServerIds)) return
    if (subs.none { it.id == s.id }) return
    if (!commitAutoCatalog(s.id, emptyList(), autoCatalogSnapshot().remove(s.id, deleteSubscription = true))) {
        message = if (frozen) "Не удалось подтвердить сохранение. Перезапустите приложение."
            else "Не удалось сохранить удаление авто-серверов: данные не изменены"
        return
    }
    refreshEpoch.invalidate(s.id)
    SubscriptionRefreshUi.clear(s.id)
    }
}


/** Пользователь согласился на переезд подписки: меняем адрес и сразу обновляем. */
internal fun AppState.acceptMove(subId: String, newUrl: String) {
    synchronized(AppState) {
    if (frozen) return
    val before = autoCatalogSnapshot()
    val sub = before.subs.firstOrNull { it.id == subId } ?: return
    val updated = sub.copy(url = newUrl, declinedUrl = "")
    if (!commitCatalog(before.copy(subs = before.subs.map { if (it.id == subId) updated else it }))) {
        catalogSaveError(); return
    }
    refreshEpoch.invalidate(subId)
    SubscriptionRefreshUi.clear(subId)
    pendingMove = null
    refreshSub(updated)
    }
}

/** Отказ запоминается, чтобы не спрашивать про тот же адрес при каждом обновлении. */
internal fun AppState.declineMove(subId: String, newUrl: String) {
    synchronized(AppState) {
    if (frozen) return
    val before = autoCatalogSnapshot()
    if (before.subs.none { it.id == subId }) return
    if (!commitCatalog(before.copy(subs = before.subs.map { if (it.id == subId) it.copy(declinedUrl = newUrl) else it }))) {
        catalogSaveError(); return
    }
    pendingMove = null
    }
}

// ---------- JSON-подписка (авто-серверы) ----------

/**
 * Читает `<адрес подписки>/json` и добавляет конфиги с балансировщиком как авто-серверы. Возвращает их число
 * или null, если не вышло: тогда прежние авто-серверы остаются как были, а причина показывается сообщением.
 */
internal fun AppState.fetchAuto(s: Sub, baseUrl: String, epoch: Long = synchronized(AppState) { refreshEpoch.token(s.id) }, allowed: () -> Boolean = { true }): Int? {
    if (!allowed() || !synchronized(AppState) { current(s, epoch, requireJson = true) }) return null
    var connection: HttpURLConnection? = null
    val url = AutoSub.jsonUrl(baseUrl) ?: run { message = "JSON-режим: нужен адрес https://"; return null }
    return try {
        val conn = (URL(url).openConnection() as HttpURLConnection).also { connection = it }
        conn.connectTimeout = 15000; conn.readTimeout = 25000
        conn.setRequestProperty("User-Agent", userAgent())
        if (!allowed()) return null
        if (conn.responseCode != 200) { message = "JSON-режим: сервис ответил ${conn.responseCode}"; return null }
        val body = conn.inputStream.use { ins ->
            val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192); var total = 0; val until = System.currentTimeMillis() + RESPONSE_MS
            while (true) { val n = ins.read(buf); if (n < 0) break; total += n; if (total > 6_000_000) error("ответ слишком большой"); if (System.currentTimeMillis() > until) error("ответ приходит слишком долго"); out.write(buf, 0, n) }
            out.toString("UTF-8")
        }
        val parsed = AutoSub.parse(body, s.id)
        synchronized(AppState) {
        if (!allowed() || !current(s, epoch, requireJson = true)) return null
        val selectedBefore = servers.firstOrNull { it.id == selectedId }
        val routeProtected = RayVpnService.connected || RayVpnService.busy || RayVpnService.blocked || RayVpnService.switching
        val incomingLinks = parsed.configs.mapTo(mutableSetOf()) { it.key }
        if (selectedBefore?.subId == s.id && selectedBefore.isAuto &&
            !SubscriptionRefreshPolicy.mayApply(selectedBefore.subId, selectedBefore.link, s.id, incomingLinks, routeProtected)) {
            message = "Обновление не применено: выбранный сервер исчез из подписки. Отключите VPN и повторите обновление."
            return null
        }
        val next = autoCatalogSnapshot().refresh(s.id, parsed.configs) { UUID.randomUUID().toString() }
        if (!commitAutoCatalog(s.id, parsed.configs, next)) {
            message = if (frozen) "Не удалось подтвердить сохранение. Перезапустите приложение."
                else "JSON-режим: не удалось сохранить авто-серверы; прежние настройки сохранены"
            return null
        }
        if (parsed.configs.isEmpty()) message = "В ответе /json нет конфигов с балансировщиком"
        else if (parsed.skipped > 0) message = "Пропущено конфигов, которые приложение не поддерживает: ${parsed.skipped}"
        parsed.configs.size
        }
    } catch (e: Exception) { if (allowed() && synchronized(AppState) { current(s, epoch, requireJson = true) }) message = "JSON-режим: ${SubscriptionErrorText.downloadFailure(e)}"; null }
    finally { connection?.disconnect() }
}

/** Включает или выключает JSON-режим подписки. При выключении авто-серверы удаляются вместе с конфигурациями. */
internal fun AppState.setJson(s: Sub, on: Boolean) {
    synchronized(AppState) {
    if (frozen) return
    val i = subs.indexOfFirst { it.id == s.id }; if (i < 0) return
    if (!on) {
        val autoServerIds = servers.filter { it.subId == s.id && it.isAuto }.mapTo(mutableSetOf()) { it.id }
        val routeProtected = RayVpnService.connected || RayVpnService.busy || RayVpnService.blocked || RayVpnService.switching
        if (!SubscriptionRefreshPolicy.mayRemoveAutoServers(selectedId, autoServerIds, routeProtected)) {
            message = "Сначала отключите VPN, чтобы удалить выбранный сервер."
            return
        }
        if (!commitAutoCatalog(s.id, emptyList(), autoCatalogSnapshot().remove(s.id, deleteSubscription = false))) {
            message = if (frozen) "Не удалось подтвердить сохранение. Перезапустите приложение."
                else "Не удалось сохранить отключение авто-серверов: настройки не изменены"
            return
        }
    } else {
        val before = autoCatalogSnapshot()
        if (!commitCatalog(before.copy(subs = before.subs.map { if (it.id == s.id) it.copy(json = true) else it }))) {
            catalogSaveError(); return
        }
    }
    refreshEpoch.invalidate(s.id)
    SubscriptionRefreshUi.clear(s.id)
    if (on) refreshSub(subs[i])
    }
}

