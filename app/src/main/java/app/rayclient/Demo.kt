package app.rayclient

import android.content.Intent
import android.content.pm.ApplicationInfo
import kotlin.math.sin

/**
 * Демо-режим для скриншотов в эмуляторе (скрипты и workflow для снимков из репозитория убраны).
 * Только отладочная сборка и только по команде adb, например:
 *   am start -S -n app.rayclient/.MainActivity --ez vitrum_demo true --es vitrum_screen servers --es vitrum_theme dark --es vitrum_lang ru
 * Данные выдуманные (домены example.com), на диск не сохраняются, подписки не обновляются.
 */
object Demo {
    /** Начальная вкладка и раздел настроек для этого запуска. */
    var tab = 0
    var settingsPage: String? = null
    var settingsQuery: String = ""
    var servers = false   // открыть шторку серверов

    /** UI fixtures may mutate in-memory state, but must never persist it to a real user profile. */
    @Volatile var active = false
    @Volatile var networkUnavailable = false
    private var trafficFixture = ""

    // Immutable debug-only display fixture; never writes the real TrafficLog or settings.
    internal fun trafficOverview(date: java.time.LocalDate): TrafficOverview? {
        if (!active || trafficFixture !in setOf("sample", "empty")) return null
        val daily = (0 until 31).map { offset ->
            val totals = if (trafficFixture != "sample") null else when (offset) {
                0 -> TrafficTotals(20_000_000L, 3_000_000L, 4_000_000L)
                2 -> TrafficTotals(8_000_000L, 1_000_000L, 0L)
                5 -> TrafficTotals(12_000_000L, 2_000_000L, 2_000_000L)
                else -> null
            }
            TrafficDay(date.minusDays(offset.toLong()).toString(), totals)
        }
        val week = TrafficAnalyticsPolicy.project(daily, TrafficAnalyticsPeriod.WEEK).totals
        val month = TrafficAnalyticsPolicy.project(daily, TrafficAnalyticsPeriod.MONTH).totals
        return TrafficOverview(daily.first().totals ?: TrafficTotals(), week, month,
            daily.take(7).map { Triple(it.date, it.totals?.rx ?: 0L, it.totals?.tx ?: 0L) }, daily)
    }
    val allowsPersistence: Boolean get() = !active

    /** Запущено в демо-режиме для снимков: блокировку приложения не включаем. */
    fun requested(act: MainActivity, i: Intent?): Boolean =
        i?.getBooleanExtra("vitrum_demo", false) == true && act.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    fun apply(act: MainActivity, i: Intent?) {
        active = requested(act, i)
        trafficFixture = if (active) i?.getStringExtra("vitrum_traffic").orEmpty() else ""
        networkUnavailable = active && i?.getBooleanExtra("vitrum_offline", false) == true
        if (!active) return
        val intent = i ?: return
        AppState.autoUpd = false; AppState.monitor = false   // без фоновых запросов к выдуманной подписке
        // The demo catalog is localized before it is populated. Real app data is untouched.
        when (intent.getStringExtra("vitrum_lang")) { "ru" -> AppState.lang = "ru"; "en" -> AppState.lang = "en" }
        load()
        // Test-only catalog states: no network requests and no persisted user settings.
        networkUnavailable = intent.getBooleanExtra("vitrum_offline", false)
        AppState.subBusy = if (intent.getBooleanExtra("vitrum_sub_busy", false)) 1 else 0
        AppState.pingBusy = intent.getBooleanExtra("vitrum_ping_busy", false)
        AppState.query = intent.getStringExtra("vitrum_query").orEmpty()
        AppState.countryFilter = ""
        AppState.onlyFav = false
        when (intent.getStringExtra("vitrum_theme")) { "dark" -> AppState.theme = 1; "light" -> AppState.theme = 2 }
        val screen = intent.getStringExtra("vitrum_screen") ?: "home"
        tab = when {
            screen == "servers" -> RootTabs.SERVERS
            screen == "routing" -> RootTabs.ROUTING
            screen.startsWith("settings") -> RootTabs.SETTINGS
            else -> RootTabs.HOME
        }
        servers = screen == "servers-sheet"
        settingsPage = screen.substringAfter("settings:", "").ifEmpty { null }
        settingsQuery = intent.getStringExtra("vitrum_settings_query").orEmpty()
        AppState.gameBusy = false
        AppState.gameMode = false
        AppState.gameLive = null
        AppState.gameResults = emptyList()
        when (screen) {
            "routing" -> {
                AppState.activeProfile = AppState.profiles.firstOrNull()?.id ?: "default"
                AppState.rules.clear()
                AppState.rules += Rule(0, "example.com", 0)
                AppState.rules += Rule(1, "203.0.113.0/24", 2)
                // Explicit isolated debug-only long-list fixture; existing default capture remains unchanged.
                if (intent.getBooleanExtra("vitrum_long_rules", false)) {
                    AppState.rules.clear()
                    repeat(24) { index ->
                        AppState.rules += Rule(0, "qa-rule-" + (index + 1).toString().padStart(2, '0') + ".example.com", 0)
                    }
                }
                AppState.appMode = 0
                AppState.defaultAction = 0
                // Isolated debug-only profile selection fixture for accessibility QA.
                if (intent.getBooleanExtra("vitrum_profile_menu", false)) {
                    val first = Profile("qa-profile-a", "QA profile A", AppState.rules.toList(),
                        emptySet(), false, false, 1)
                    val second = Profile("qa-profile-b", "QA profile B", listOf(Rule(0, "example.net", 0)),
                        emptySet(), false, false, 1)
                    AppState.profiles.clear()
                    AppState.profiles.addAll(listOf(first, second))
                    AppState.activeProfile = first.id
                    AppState.loadProfile(first)
                }
            }
            "shield" -> AppState.showShield = true
            "game" -> AppState.showGame = true
            "journal" -> AppState.showJournal = true
            "journal-recovery" -> {
                VpnEventHistory.seedDemo()
                AppState.showJournal = true
            }
            "game-results", "game-partial", "game-busy", "game-live" -> {
                // In-memory measurements deliberately generated for UI only. Demo cannot start probes or recommend a server.
                val byId = AppState.servers.associateBy { it.id }
                fun fixture(id: String, samples: List<Int>, note: String = "") =
                    GameStats.row(id, byId.getValue(id).name, Series(50, samples, note))
                when (screen) {
                    "game-results" -> AppState.gameResults = listOf(
                        fixture("demo-1", listOf(41, 48, 46, 60, 48, 47, 49, 44, 50, 48, 45, 50)),
                        fixture("demo-0", listOf(56, 63, 65, 79, 63, 60, 62, 66, 58, 64, 59, 61))
                    )
                    "game-partial" -> AppState.gameResults = listOf(
                        fixture("demo-1", listOf(48, -1), "Отменено"),
                        fixture("demo-0", emptyList(), "Отменено")
                    )
                    "game-busy" -> AppState.gameBusy = true
                    "game-live" -> {
                        AppState.gameMode = true
                        AppState.gameLive = GameStats.live(listOf(42, 48, -1, 49, 50))
                    }
                }
                AppState.showGame = true
            }
            "journal-traffic" -> {
                ConnLog.clear()
                ConnLog.add(ParsedConn("api.example.com", 443, "tcp", 0, true))
                ConnLog.add(ParsedConn("media.example.net", 443, "tcp", 1, true))
                ConnLogUi.version++
                AppState.connLog = true
                AppState.showJournal = true
            }
        }
        // Each UI-only scenario starts from a known service state. No VPN is started.
        RayVpnService.connected = false
        RayVpnService.busy = false
        RayVpnService.blocked = false
        RayVpnService.switching = false
        RayVpnService.state = "Отключено"
        AppState.quickBusy = false
        Speed.reset()
        when (intent.getStringExtra("vitrum_state")) {
            "connected" -> fakeConnected()
            "connecting" -> {
                RayVpnService.busy = true
                RayVpnService.state = "Подключение…"
            }
            "switching" -> {
                fakeConnected()
                RayVpnService.switching = true
                RayVpnService.state = "Переключение сервера…"
            }
            "blocked" -> {
                RayVpnService.blocked = true
                RayVpnService.state = "Ошибка смены сервера: трафик заблокирован"
            }
            "error" -> {
                RayVpnService.state = "Ошибка: Тестовая ошибка подключения"
            }
            "catalog-rating" -> {
                // Dedicated synthetic HTTP evidence; never change real persisted history.
                val now = System.currentTimeMillis()
                AppState.servers.filter { it.subId == "demo" }.forEachIndexed { index, server ->
                    repeat(8) { n -> Health.add(server.link, index == 0 || n % 2 == 0, 80 + index * 20,
                        now - n * 60_000L, HealthMethod.HEAD) }
                }
            }
            "catalog-subscription-protected" -> {
                val key = SubscriptionRefreshLeases.Key("demo", 1)
                SubscriptionRefreshUi.clear("demo")
                SubscriptionRefreshUi.begin(key)
                SubscriptionRefreshUi.set(key, SubscriptionRefreshPhase.UNSUPPORTED,
                    SubscriptionFailure.INCOMPLETE, ordinary = SubscriptionImportCounts(4, 2, 1), preserved = true)
            }
            "catalog-quality" -> {
                // Synthetic measurement states only; no probes or persistence.
                AppState.pings["demo-0"] = -1
                AppState.pings["demo-1"] = -2
                AppState.pings.remove("demo-2")
                AppState.pings["demo-3"] = 0
            }
            "long-server" -> AppState.selectedId = "demo-8"
            "unselected" -> AppState.selectedId = null
            "selecting" -> AppState.quickBusy = true
            "empty" -> {
                AppState.servers.clear()
                AppState.subs.clear()
                AppState.favs.clear()
                AppState.selectedId = null
                HealthUi.version++
            }
        }
        // Isolated proposal for the actual preview dialog. No network or storage writes.
        if (screen == "servers" && intent.getBooleanExtra("vitrum_review_fixture", false)) {
            val sub = AppState.subs.single { it.id == "demo" }
            val servers = AppState.servers.filter { it.subId == sub.id && !it.isAuto }
            val selected = servers.first { it.id == "demo-0" }
            val before = AutoCatalogSnapshot(servers, listOf(sub), selected.id, NetworkServerPolicy())
            val incoming = servers.filterNot { it.id == selected.id }
            val next = before.refreshOrdinary(sub.id, incoming, sub)
            SubscriptionReviewOwner.invalidate()
            val ticket = checkNotNull(SubscriptionReviewOwner.begin(sub))
            check(SubscriptionReviewOwner.stage(ticket, SubscriptionReviewProposal(
                sub, 0L, before, next, null, SubscriptionImportCounts(incoming.size, 0), false)))
            SubscriptionReviewOwner.finishDownload(ticket)
        }
        // Explicit first-run fixture for onboarding UI captures; demo data stays synthetic and in-memory.
        if (intent.getBooleanExtra("vitrum_onboarding", false)) AppState.onboarded = false
    }

    private fun load() {
        AppState.onboarded = true
        val now = System.currentTimeMillis()
        val names = if (AppState.lang == "en") listOf(
            "🇩🇪 Germany · Frankfurt", "🇳🇱 Netherlands · Amsterdam", "🇫🇮 Finland · Helsinki", "🇸🇪 Sweden · Stockholm",
            "🇺🇸 USA · New York", "🇯🇵 Japan · Tokyo", "🇹🇷 Türkiye · Istanbul", "🇰🇿 Kazakhstan · Almaty",
            "🇷🇺 Russia → 🇩🇪 Germany (bridge)"
        ) else listOf(
            "🇩🇪 Германия · Франкфурт", "🇳🇱 Нидерланды · Амстердам", "🇫🇮 Финляндия · Хельсинки",
            "🇸🇪 Швеция · Стокгольм", "🇺🇸 США · Нью-Йорк", "🇯🇵 Япония · Токио",
            "🇹🇷 Турция · Стамбул", "🇰🇿 Казахстан · Алматы", "🇷🇺 Россия → 🇩🇪 Германия (мост)"
        )
        val pings = listOf(48, 63, 71, 92, 138, 212, 104, 87, 156)
        val fresh = AppState.subs.none { it.id == "demo" }   // при повторном запуске подписка и серверы уже сохранены, а пинги и история живут только в памяти
        if (fresh) AppState.subs += Sub("demo", "https://sub.example.com/demo", "Demo VPN", now - 20 * 60_000L,
            used = 12_400_000_000L, total = 300_000_000_000L, expire = now / 1000 + 29 * 86_400L,
            announce = "Новые серверы в Японии и Турции")
        names.forEachIndexed { k, n ->
            val net = if (k % 3 == 2) "xhttp" else "tcp"
            val link = "vless://00000000-0000-4000-8000-00000000000$k@demo$k.example.com:443?type=$net&security=reality" +
                "&pbk=ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789abcdefg&sid=ab12&sni=www.example.com&fp=chrome"
            if (fresh) AppState.servers += Server("demo-$k", n, link, "demo")
            AppState.pings["demo-$k"] = pings[k]
            repeat(12) { j -> Health.add(link, (j + k) % 9 != 0, pings[k] + j * 3) }   // история для рейтинга стабильности
        }
        AppState.favs.clear()
        AppState.favs += AppState.servers.filter { it.subId == "demo" }.take(2).map { it.link }
        AppState.selectedId = "demo-0"
        HealthUi.version++
    }

    /** Вид «Подключено» без настоящего туннеля: таймер, скорость и график. */
    private fun fakeConnected() {
        RayVpnService.connected = true; RayVpnService.busy = false; RayVpnService.blocked = false
        RayVpnService.since = System.currentTimeMillis() - 3_723_000L
        RayVpnService.state = "Подключено: " + (AppState.servers.firstOrNull { it.id == AppState.selectedId }?.name ?: "")
        Speed.reset(); var total = 1_480_000_000L
        for (k in 0 until Speed.WINDOW) {
            val d = (900_000 + 650_000 * sin(k / 3.0) + 300_000 * sin(k / 1.3)).toLong().coerceAtLeast(40_000L)
            val u = d / 7; total += d + u
            Speed.add(d, u, total)
        }
    }
}
