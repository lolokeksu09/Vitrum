package app.rayclient

import androidx.compose.runtime.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.CancellationException
import java.io.InputStream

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
        SubscriptionRefreshLeases.Admission.ACCEPTED -> {
            subBusy++
            SubscriptionRefreshUi.begin(key)
            key
        }
        SubscriptionRefreshLeases.Admission.DUPLICATE -> null
        SubscriptionRefreshLeases.Admission.FULL -> {
            message = "Очередь обновления подписок заполнена. Повторите позже."
            null
        }
    }
}

private fun AppState.releaseRefresh(key: SubscriptionRefreshLeases.Key) = synchronized(AppState) {
    if (SubscriptionRefreshOwner.leases.release(key)) {
        SubscriptionRefreshUi.finish(key)
        subBusy = (subBusy - 1).coerceAtLeast(0)
    }
}

internal fun AppState.refreshSub(s: Sub, onDone: () -> Unit = {}) =
    enqueueRefresh(s, null, onDone)

/** Review only the ordinary list and its metadata; JSON plans retain their existing update path. */
internal fun AppState.reviewSub(s: Sub) = synchronized(AppState) {
    if (frozen || Demo.active || subs.none { it == s }) return@synchronized
    val ticket = SubscriptionReviewOwner.begin(s)
    if (ticket == null) {
        message = "Сначала завершите предпросмотр подписки."
        return@synchronized
    }
    enqueueRefresh(s, ticket) { SubscriptionReviewOwner.finishDownload(ticket) }
}

private fun AppState.enqueueRefresh(s: Sub, review: Long?, onDone: () -> Unit) {
    val key = reserveRefresh(s) ?: run { onDone(); return }
    if (!SubscriptionRefreshOwner.queue.submit {
        try { fetchSubInternal(s, null, key.epoch,
            allowed = { review == null || SubscriptionReviewOwner.active(review) }, review = review) }
        finally { releaseRefresh(key); onDone() }
    }) {
        synchronized(AppState) {
            if (current(s, key.epoch)) {
                SubscriptionRefreshUi.set(key, SubscriptionRefreshPhase.FAILED, SubscriptionFailure.QUEUE)
                message = "Очередь обновления подписок заполнена. Повторите позже."
            }
            releaseRefresh(key)
        }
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
    !frozen && !Demo.active && refreshEpoch.isCurrent(s.id, epoch) &&
        subs.any { it.id == s.id && it.url == s.url && (!requireJson || it.json) }

/** Общий срок на чтение ответа: таймаут чтения действует на каждый кусок, и медленная отдача по байту держала бы замок почти бесконечно. */
private const val RESPONSE_MS = 60_000

private fun readResponse(input: InputStream, limit: Int, allowed: () -> Boolean = { true }): String {
    val deadline = BoundedNetworkInput.deadline(System.nanoTime(), RESPONSE_MS)
    return BoundedNetworkInput.readUtf8(input, limit) {
        if (!allowed()) throw CancellationException()
        deadline()
    }
}

internal fun AppState.fetchSub(s: Sub, urlOverride: String? = null, expectedEpoch: Long = synchronized(AppState) { refreshEpoch.token(s.id) }, allowed: () -> Boolean = { true }) =
    fetchSubInternal(s, urlOverride, expectedEpoch, allowed, null)

private fun AppState.fetchSubInternal(s: Sub, urlOverride: String?, expectedEpoch: Long, allowed: () -> Boolean, review: Long?) {
    synchronized(subLock) {
        val epoch = synchronized(AppState) {
            if (!allowed() || !current(s, expectedEpoch)) return
            expectedEpoch
        }
        val owner = SubscriptionRefreshLeases.Key(s.id, epoch)
        fun status(phase: SubscriptionRefreshPhase, reason: SubscriptionFailure? = null,
                   ordinary: SubscriptionImportCounts? = null, preserved: Boolean = false,
                   httpCode: Int? = null) = synchronized(AppState) {
            if (allowed() && current(s, epoch))
                SubscriptionRefreshUi.set(owner, phase, reason, fallback = urlOverride != null,
                    ordinary = ordinary, preserved = preserved, httpCode = httpCode)
        }
        fun stillCurrent() = allowed() && synchronized(AppState) { current(s, epoch) }
        status(SubscriptionRefreshPhase.DOWNLOADING)
        var connection: HttpURLConnection? = null
        try {
            val conn = (URL(urlOverride ?: s.url).openConnection() as HttpURLConnection).also { connection = it }
            conn.connectTimeout = 15000; conn.readTimeout = 20000
            conn.setRequestProperty("User-Agent", userAgent())
            val code = conn.responseCode
            if (code !in 200..299) throw SubscriptionHttpFailure(code)
            val ctype = conn.contentType ?: "?"
            val headers = { n: String -> conn.getHeaderField(n)?.trim().orEmpty() }
            fun decB64(v: String) = if (v.startsWith("base64:")) runCatching { String(java.util.Base64.getDecoder().decode(v.removePrefix("base64:"))) }.getOrDefault("") else v
            val body = conn.inputStream.use { readResponse(it, 2_000_000, ::stillCurrent).trim() }
            val text = if ("://" in body) body else runCatching {
                val x = body.filterNot { it.isWhitespace() }.replace('-', '+').replace('_', '/'); String(java.util.Base64.getDecoder().decode(x + "=".repeat((4 - x.length % 4) % 4)))
            }.getOrDefault(body)
            // метаданные: заголовок ответа, а если его нет, комментарий `#ключ: значение` в теле (тот же https-ответ панели, те же проверки)
            val cm = SubMetaParser.comments(text)
            fun hdr(n: String) = headers(n).ifEmpty { cm[n].orEmpty() }
            val usage = SubscriptionUsage.parse(hdr("subscription-userinfo"))
            // адреса поддержки и запасной берём только из заголовков ответа: комментарий в тексте подписки может написать любой автор текста
            val meta = SubMetaParser.parse({ n -> if (n == "fallback-url") headers(n) else hdr(n) }, s.url)
            val title = decB64(hdr("profile-title")); val announce = decB64(hdr("announce")); val support = SubMetaParser.httpsUrl(headers("support-url")) ?: ""; val routingHdr = headers("routing")
            val parsed = SubscriptionImport.parseDetailed(text, ::stillCurrent)
            val freshCount = synchronized(AppState) {
            if (!allowed() || !current(s, epoch)) return
            // сервер с той же ссылкой сохраняет id: по нему лежат замеры, а выбранный сервер не теряется
            val previous = servers.filter { it.subId == s.id && !it.isAuto }.mapTo(HashSet()) { it.link }
            val fresh = SubscriptionImport.materialize(parsed.candidates, servers, s.id) { UUID.randomUUID().toString() }
            status(SubscriptionRefreshPhase.DOWNLOADING, ordinary = parsed.counts)
            if (fresh.isEmpty()) {
                status(SubscriptionRefreshPhase.UNSUPPORTED, SubscriptionErrorText.unsupportedReason(ctype),
                    preserved = previous.isNotEmpty())
                message = SubscriptionErrorText.unsupportedResponse(ctype)
                return
            }
            val incomingLinks = fresh.mapTo(HashSet()) { it.link }
            if (SubscriptionReplacementPolicy.preserve(previous, incomingLinks, parsed.counts.rejected)) {
                status(SubscriptionRefreshPhase.UNSUPPORTED, SubscriptionFailure.INCOMPLETE, preserved = true)
                message = SubscriptionErrorText.reasonText(SubscriptionFailure.INCOMPLETE)
                return
            }
            val selectedBefore = servers.firstOrNull { it.id == selectedId }
            val routeProtected = RayVpnService.connected || RayVpnService.busy || RayVpnService.blocked || RayVpnService.switching
            if (review == null && selectedBefore?.subId == s.id && !selectedBefore.isAuto &&
                !SubscriptionRefreshPolicy.mayApply(selectedBefore.subId, selectedBefore.link, s.id, incomingLinks, routeProtected)) {
                status(SubscriptionRefreshPhase.PROTECTED, SubscriptionFailure.ACTIVE_SERVER, preserved = true)
                message = "Обновление не применено: выбранный сервер исчез из подписки. Отключите VPN и повторите обновление."
                return
            }
            val before = autoCatalogSnapshot()
            val cur = before.subs.firstOrNull { it.id == s.id } ?: return
            val updated = cur.copy(
                name = if (title.isNotBlank() && cur.name == runCatching { URL(cur.url).host }.getOrNull()) title else cur.name,
                updated = System.currentTimeMillis(),
                used = usage.used, total = usage.total, expire = usage.expire,
                support = support, announce = announce, routing = routingHdr,
                intervalH = meta.intervalH, refill = meta.refill, page = meta.page, fallback = meta.fallback ?: cur.fallback)
            val next = before.refreshOrdinary(s.id, fresh, updated)
            if (review != null) {
                val proposal = SubscriptionReviewProposal(cur, epoch, before, next, meta.newUrl,
                    parsed.counts, urlOverride != null)
                if (SubscriptionReviewOwner.stage(review, proposal))
                    status(SubscriptionRefreshPhase.REVIEWED, ordinary = parsed.counts)
                return
            }
            if (!commitCatalog(next)) {
                SubscriptionRefreshUi.set(owner, SubscriptionRefreshPhase.FAILED, SubscriptionFailure.STORAGE, fallback = urlOverride != null,
                    preserved = !frozen && previous.isNotEmpty())
                catalogSaveError()
                return
            }
            finishOrdinaryRefresh(updated, meta.newUrl, fresh.size)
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

        } catch (_: CancellationException) {
            return
        } catch (e: Exception) {
            // Revalidate the live owner and fallback under the same monitor as publication.
            val fb = synchronized(AppState) {
                if (!allowed() || !current(s, epoch)) return
                val fallback = subs.firstOrNull { it.id == s.id }?.fallback.orEmpty()
                if (urlOverride == null && fallback.startsWith("https://") &&
                    !SubMetaParser.sameUrl(fallback, s.url)) {
                    message = "Основной адрес недоступен, пробую запасной"
                    fallback
                } else {
                    status(SubscriptionRefreshPhase.FAILED, SubscriptionErrorText.downloadReason(e),
                        preserved = servers.any { it.subId == s.id && !it.isAuto },
                        httpCode = (e as? SubscriptionHttpFailure)?.code)
                    message = "Ошибка обновления: ${SubscriptionErrorText.downloadFailure(e)}"
                    null
                }
            }
            if (fb != null) {
                connection?.disconnect()
                connection = null
                fetchSubInternal(s, fb, epoch, allowed, review)
            }
        } finally {
            connection?.disconnect()
            // Lease release retires unfinished attempts exactly once, including cancellation.
            // Never clear a newer generation's state or already completed history here.
        }
    }
}

private fun AppState.finishOrdinaryRefresh(updated: Sub, proposedUrl: String?, count: Int) {
    pendingMove = SubscriptionMovePolicy.afterRefresh(pendingMove, updated.id, proposedUrl, updated.declinedUrl)
    if (activeProfile == "sub") subProfile()?.let { loadProfile(it) }
    message = "Подписка обновлена: $count"
    HappRouting.parse(updated.routing)?.dropped?.size?.takeIf { it > 0 }?.let { n ->
        message = "Подписка обновлена: $count. Пропущено слишком широких правил «напрямую»: $n"
    }
}

internal fun AppState.applySubscriptionReview(ticket: Long) = synchronized(AppState) {
    val proposal = SubscriptionReviewOwner.take(ticket) ?: return@synchronized
    val live = autoCatalogSnapshot()
    if (!current(proposal.sub, proposal.epoch) || !proposal.matches(live)) {
        message = "Предпросмотр устарел. Проверьте изменения заново."
        return@synchronized
    }
    val routeProtected = RayVpnService.connected || RayVpnService.busy || RayVpnService.blocked || RayVpnService.switching
    if (!proposal.mayApply(live.servers.firstOrNull { it.id == live.selectedId }, routeProtected)) {
        message = SubscriptionErrorText.reasonText(SubscriptionFailure.ACTIVE_SERVER)
        return@synchronized
    }
    // A concurrent periodic/manual refresh must not be overwritten by a reviewed snapshot.
    val key = reserveRefresh(proposal.sub) ?: run {
        message = "Предпросмотр устарел. Проверьте изменения заново."
        return@synchronized
    }
    try {
        if (!commitCatalog(proposal.next)) {
            SubscriptionRefreshUi.set(key, SubscriptionRefreshPhase.FAILED, SubscriptionFailure.STORAGE,
                fallback = proposal.fallback, ordinary = proposal.counts, preserved = !frozen)
            catalogSaveError()
            return@synchronized
        }
        finishOrdinaryRefresh(proposal.next.subs.first { it.id == proposal.sub.id },
            proposal.proposedUrl, proposal.counts.accepted)
        SubscriptionRefreshUi.set(key, SubscriptionRefreshPhase.DONE,
            fallback = proposal.fallback, ordinary = proposal.counts)
    } finally { releaseRefresh(key) }
}

/** Читает ответ не больше limit байт (чужой файл не должен забить память и диск). */
private fun readLimited(u: URL, limit: Int): String = (u.openConnection() as HttpURLConnection).run {
    connectTimeout = 15000; readTimeout = 20000
    try { inputStream.use { readResponse(it, limit) } }
    finally { disconnect() }
}

internal fun AppState.refreshAllSubs() = subs.toList().forEach { refreshSub(it) }

// Automatic maintenance is process-scoped; manual refresh actions retain their original ownership.
private val automaticWhitelist = MaintenanceSingleFlight<Unit>()
private val automaticAsn = MaintenanceSingleFlight<Set<String>>()

internal fun AppState.autoUpdate() {
    if (frozen || Demo.active) return
    val day = 24 * 3600 * 1000L
    // сервис может сам попросить обновляться чаще или реже (profile-update-interval, в часах)
    fun periodOf(s: Sub) = (if (s.intervalH > 0) s.intervalH * 60 else updMinutes).coerceAtLeast(15) * 60_000L
    if (autoUpd) subs.toList().filter { System.currentTimeMillis() - it.updated > periodOf(it) }.forEach { refreshSub(it) }
    val app = context().applicationContext
    val wl = File(app.filesDir, "whitelist.txt")
    fun whitelistDue() = !frozen && !Demo.active && useWhitelist &&
        System.currentTimeMillis() - wl.lastModified() > day
    if (whitelistDue()) automaticWhitelist.submit(Unit) {
        // Recheck before any IO: an earlier refresh or setting change may have made this unnecessary.
        if (whitelistDue()) runCatching {
            Whitelist.clean(readLimited(URL(WHITELIST_URL), 2_000_000))?.let { cleaned ->
                synchronized(AppState) {
                    if (!frozen && !Demo.active && useWhitelist)
                        SafeFileReplace.write(wl, cleaned.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }
    val asnPresets = presets.toSet().filterTo(mutableSetOf()) { id ->
        PRESETS.any { it.id == id && it.asns.isNotEmpty() }
    }.toSet()
    if (asnPresets.isNotEmpty()) automaticAsn.submit(asnPresets) {
        if (!frozen && !Demo.active) {
            val current = asnPresets.intersect(presets.toSet())
            if (current.isNotEmpty()) AsnPrefixes.refresh(app, current, force = false)
        }
    }
    val cm = app.getSystemService(android.net.ConnectivityManager::class.java)
    if (ruGeo && System.currentTimeMillis() - ruGeoAt > day && !cm.isActiveNetworkMetered) GeoData.update(app)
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
    pendingMove = SubscriptionMovePolicy.clearMatching(pendingMove, s.id)
    }
}


/** Пользователь согласился на переезд подписки: меняем адрес и сразу обновляем. */
internal fun AppState.acceptMove(subId: String, newUrl: String) {
    synchronized(AppState) {
    if (frozen) return
    val before = autoCatalogSnapshot()
    val sub = before.subs.firstOrNull { it.id == subId } ?: return
    if (pendingMove != (subId to newUrl)) return
    val acceptedUrl = SubMetaParser.httpsUrl(newUrl) ?: return
    if (SubMetaParser.sameUrl(acceptedUrl, sub.url)) return
    val updated = sub.copy(url = acceptedUrl, declinedUrl = "")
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
    if (before.subs.none { it.id == subId } || pendingMove != (subId to newUrl)) return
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
    val owner = SubscriptionRefreshLeases.Key(s.id, epoch)
    fun publishMessage(text: String, reason: SubscriptionFailure, httpCode: Int? = null) = synchronized(AppState) {
        if (allowed() && current(s, epoch, requireJson = true)) {
            SubscriptionRefreshUi.set(owner, SubscriptionRefreshPhase.JSON, reason,
                preserved = servers.any { it.subId == s.id && it.isAuto }, httpCode = httpCode)
            message = text
        }
    }
    val url = AutoSub.jsonUrl(baseUrl) ?: run { publishMessage("JSON-режим: нужен адрес https://", SubscriptionFailure.JSON_ADDRESS); return null }
    return try {
        val conn = (URL(url).openConnection() as HttpURLConnection).also { connection = it }
        conn.connectTimeout = 15000; conn.readTimeout = 25000
        conn.setRequestProperty("User-Agent", userAgent())
        if (!allowed()) return null
        val code = conn.responseCode
        if (!allowed() || !synchronized(AppState) { current(s, epoch, requireJson = true) }) return null
        if (code != 200) { publishMessage("JSON-режим: сервис ответил $code", SubscriptionFailure.HTTP, code); return null }
        val body = conn.inputStream.use {
            readResponse(it, 6_000_000) { allowed() && synchronized(AppState) { current(s, epoch, requireJson = true) } }
        }
        val parsed = AutoSub.parse(body, s.id) { allowed() && synchronized(AppState) { current(s, epoch, requireJson = true) } }
        synchronized(AppState) {
        if (!allowed() || !current(s, epoch, requireJson = true)) return null
        val selectedBefore = servers.firstOrNull { it.id == selectedId }
        val routeProtected = RayVpnService.connected || RayVpnService.busy || RayVpnService.blocked || RayVpnService.switching
        val incomingLinks = parsed.configs.mapTo(mutableSetOf()) { it.key }
        val previous = servers.filter { it.subId == s.id && it.isAuto }.mapTo(HashSet()) { it.link }
        SubscriptionRefreshUi.set(owner, SubscriptionRefreshPhase.JSON,
            auto = SubscriptionImportCounts(parsed.configs.size, parsed.skipped))
        if (parsed.configs.isEmpty()) {
            publishMessage(SubscriptionErrorText.reasonText(SubscriptionFailure.JSON_EMPTY), SubscriptionFailure.JSON_EMPTY)
            return null
        }
        if (SubscriptionReplacementPolicy.preserve(previous, incomingLinks, parsed.skipped)) {
            publishMessage(SubscriptionErrorText.reasonText(SubscriptionFailure.INCOMPLETE), SubscriptionFailure.INCOMPLETE)
            return null
        }
        if (selectedBefore?.subId == s.id && selectedBefore.isAuto &&
            !SubscriptionRefreshPolicy.mayApply(selectedBefore.subId, selectedBefore.link, s.id, incomingLinks, routeProtected)) {
            SubscriptionRefreshUi.set(owner, SubscriptionRefreshPhase.JSON, SubscriptionFailure.ACTIVE_SERVER, preserved = true)
            message = "Обновление не применено: выбранный сервер исчез из подписки. Отключите VPN и повторите обновление."
            return null
        }
        val next = autoCatalogSnapshot().refresh(s.id, parsed.configs) { UUID.randomUUID().toString() }
        if (!commitAutoCatalog(s.id, parsed.configs, next)) {
            SubscriptionRefreshUi.set(owner, SubscriptionRefreshPhase.JSON, SubscriptionFailure.STORAGE, preserved = !frozen && previous.isNotEmpty())
            message = if (frozen) "Не удалось подтвердить сохранение. Перезапустите приложение."
                else "JSON-режим: не удалось сохранить авто-серверы; прежние настройки сохранены"
            return null
        }
        if (parsed.skipped > 0) message = "Пропущено конфигов, которые приложение не поддерживает: ${parsed.skipped}"
        parsed.configs.size
        }
    } catch (_: CancellationException) { null }
    catch (e: Exception) { publishMessage("JSON-режим: ${SubscriptionErrorText.downloadFailure(e)}", SubscriptionErrorText.downloadReason(e)); null }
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

