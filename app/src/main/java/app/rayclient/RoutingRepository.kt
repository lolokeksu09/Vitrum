package app.rayclient

import android.content.Context
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

internal data class RoutingProfileLabel(val id: String, val name: String)
internal data class RoutingUiState(
    val profile: String,
    val profiles: List<RoutingProfileLabel>,
    val hasSubscriptionProfile: Boolean,
    val rules: List<Rule>,
    val presets: Set<String>,
    val exceptRu: Boolean,
    val useWhitelist: Boolean,
    val appMode: Int,
    val apps: List<String>,
    val defaultAction: Int,
    val domainStrategy: Int,
    val balancerStrategy: Int,
    val hasAuto: Boolean,
    val blockAds: Boolean,
    val bypassLan: Boolean,
    val sniff: Boolean,
    val blockV6: Boolean
) {
    val editable: Boolean get() = profile != "sub"
    val profileName: String get() = if (!editable) "Из подписки" else profiles.firstOrNull { it.id == profile }?.name.orEmpty()
}
internal data class RuleTarget(val profile: String, val index: Int, val original: Rule?)
internal data class BankConfirmation(val mode: Int, val apps: List<String>, val plan: BankApps.Plan)
internal enum class RoutingFlag { EXCEPT_RU, WHITELIST, ADS, LAN, SNIFF, IPV6 }
internal enum class RuleCommit { APPLIED, STALE, SAVE_FAILED }
internal object RoutingEditPolicy {
    fun matches(profile: String, rules: List<Rule>, target: RuleTarget): Boolean =
        profile != "sub" && profile == target.profile &&
            if (target.index == -1) target.original == null
            else target.original != null && rules.getOrNull(target.index) === target.original
    fun canApplyBank(mode: Int, apps: List<String>, confirmation: BankConfirmation): Boolean =
        mode == confirmation.mode && apps == confirmation.apps
}

internal interface RoutingRepository {
    val snapshots: Flow<RoutingUiState>
    fun current(): RoutingUiState
    fun activate(id: String)
    fun profileAction(profile: String, mode: String, name: String)
    fun deleteProfile(id: String)
    fun setFlag(flag: RoutingFlag, enabled: Boolean)
    fun setAppMode(mode: Int)
    fun setPreset(id: String, enabled: Boolean)
    fun setDefault(profile: String, action: Int)
    fun setDomainStrategy(strategy: Int)
    fun setBalancerStrategy(strategy: Int)
    fun toggleRule(target: RuleTarget, enabled: Boolean)
    fun moveRule(target: RuleTarget, direction: Int)
    fun deleteRule(target: RuleTarget)
    suspend fun validateGeo(rule: Rule): List<String>
    fun commitRule(target: RuleTarget, rule: Rule): RuleCommit
    fun bankPlan(installed: Set<String>): BankConfirmation?
    fun applyBank(confirmation: BankConfirmation)
    fun explain(pkg: String, target: String, port: Int?, protocol: String): RouteExplanation
    fun saveApps(draft: RoutingAppsDraft): AppsCommit
    fun openRuleDraft(): RoutingRuleDraft? = null
    suspend fun compareRuleDraft(draft: RoutingRuleDraft, target: String, port: Int?, protocol: String): RoutingDraftComparison? = null
    suspend fun commitRuleDraft(draft: RoutingRuleDraft): RoutingDraftCommit = RoutingDraftCommit.STALE
}

internal class LegacyRoutingRepository(context: Context) : RoutingRepository {
    private val app = context.applicationContext
    override val snapshots = snapshotFlow { current() }
    override fun current() = RoutingUiState(
        AppState.activeProfile, AppState.profiles.map { RoutingProfileLabel(it.id, it.name) },
        AppState.subProfile() != null, AppState.rules.toList(), AppState.presets.toSet(),
        AppState.exceptRu, AppState.useWhitelist, AppState.appMode, AppState.apps.toList(),
        AppState.defaultAction, AppState.domainStrategy, AppState.balancerStrategy,
        AppState.subs.any { it.json }, AppState.blockAds, AppState.bypassLan, AppState.sniff, AppState.blockV6
    )
    private fun change(profileOnly: Boolean = false, reload: Boolean = false, block: SettingsEdit.() -> Unit) {
        val accepted = synchronized(AppState) {
            if (AppState.frozen || (profileOnly && AppState.activeProfile == "sub")) return
            try {
                SettingsMutation.apply(AppState.frozen, Demo.active, block) { AppState.trySave() }
            } catch (_: Exception) {
                AppState.message = "Не удалось сохранить профиль: изменения отменены"
                false
            }
        }
        if (accepted && reload && !Demo.active && RayVpnService.connected) RayVpnService.requestReload()
    }
    private fun stale() { AppState.message = I18n.tr("Профиль недоступен") }
    override fun activate(id: String) {
        synchronized(AppState) {
            if (!AppState.frozen) AppState.activateProfile(id)
        }
    }
    override fun profileAction(profile: String, mode: String, name: String) {
        synchronized(AppState) {
            if (AppState.frozen || profile != AppState.activeProfile) { stale(); return }
            when (mode) {
                "rename" -> if (profile != "sub") AppState.renameProfile(profile, name)
                "copy" -> AppState.newProfile(name, true)
                "new" -> AppState.newProfile(name, false)
            }
        }
    }
    override fun deleteProfile(id: String) {
        synchronized(AppState) {
            if (!AppState.frozen && id != "sub" && id == AppState.activeProfile) AppState.deleteProfile(id)
        }
    }
    override fun setFlag(flag: RoutingFlag, enabled: Boolean) {
        val profileOnly = flag == RoutingFlag.EXCEPT_RU || flag == RoutingFlag.WHITELIST
        change(profileOnly, reload = !profileOnly) {
            when (flag) {
                RoutingFlag.EXCEPT_RU -> set(AppState::exceptRu, enabled)
                RoutingFlag.WHITELIST -> set(AppState::useWhitelist, enabled)
                RoutingFlag.ADS -> set(AppState::blockAds, enabled)
                RoutingFlag.LAN -> set(AppState::bypassLan, enabled)
                RoutingFlag.SNIFF -> set(AppState::sniff, enabled)
                RoutingFlag.IPV6 -> set(AppState::blockV6, enabled)
            }
        }
    }
    override fun setAppMode(mode: Int) { require(mode in 0..2); change { set(AppState::appMode, mode) } }
    override fun saveApps(draft: RoutingAppsDraft): AppsCommit = synchronized(AppState) {
        RoutingAppsCommit.apply(draft, AppState.appMode, AppState.apps.toList(), AppState.frozen) { next ->
            try {
                SettingsMutation.apply(AppState.frozen, Demo.active, {
                    set({ AppState.apps.toList() }, { AppState.apps.clear(); AppState.apps.addAll(it) }, next)
                }) { AppState.trySave() }
            } catch (_: Exception) { false }
        }
    }
    override fun setPreset(id: String, enabled: Boolean) {
        change(profileOnly = true) {
            val current = AppState.presets.toList()
            val next = if (enabled && id !in current) current + id else if (!enabled) current.filterNot { it == id } else current
            set({ AppState.presets.toList() }, { AppState.presets.clear(); AppState.presets.addAll(it) }, next)
        }
    }
    override fun setDefault(profile: String, action: Int) {
        require(action in 0..2)
        synchronized(AppState) {
            if (profile != AppState.activeProfile) { stale(); return }
            change(profileOnly = true) { set(AppState::defaultAction, action) }
        }
    }
    override fun setDomainStrategy(strategy: Int) { require(strategy in 0..2); change(profileOnly = true) { set(AppState::domainStrategy, strategy) } }
    override fun setBalancerStrategy(strategy: Int) { require(strategy in 0..3); change(profileOnly = true) { set(AppState::balancerStrategy, strategy) } }
    private fun mutateRule(target: RuleTarget, block: (MutableList<Rule>) -> Unit): RuleCommit = synchronized(AppState) {
        if (AppState.frozen || !RoutingEditPolicy.matches(AppState.activeProfile, AppState.rules, target)) {
            stale()
            return RuleCommit.STALE
        }
        val before = AppState.rules.toList()
        val next = before.toMutableList().apply { block(this) }
        if (before == next) return RuleCommit.APPLIED
        val accepted = try {
            SettingsMutation.apply(AppState.frozen, Demo.active, {
                set({ AppState.rules.toList() }, { AppState.rules.clear(); AppState.rules.addAll(it) }, next.toList())
            }) { AppState.trySave() }
        } catch (_: Exception) { false }
        if (!accepted) {
            AppState.message = "Не удалось сохранить профиль: изменения отменены"
            RuleCommit.SAVE_FAILED
        } else RuleCommit.APPLIED
    }
    override fun toggleRule(target: RuleTarget, enabled: Boolean) {
        val r = target.original ?: return
        mutateRule(target) { it[target.index] = Rule(r.kind, r.value, r.action, enabled) }
    }
    override fun moveRule(target: RuleTarget, direction: Int) {
        if (target.original == null) return
        mutateRule(target) { rows ->
            RuleOrder.move(rows.toList(), target.index, direction)?.let {
                rows.clear(); rows.addAll(it)
            }
        }
    }
    override fun deleteRule(target: RuleTarget) {
        if (target.original != null) mutateRule(target) { it.removeAt(target.index) }
    }
    override suspend fun validateGeo(rule: Rule): List<String> = withContext(Dispatchers.IO) {
        GeoTags.sanitize(rule, GeoTags.load(GeoData.assetDir(app))).dropped
    }
    override fun commitRule(target: RuleTarget, rule: Rule): RuleCommit = mutateRule(target) { rows ->
        if (target.original == null) rows += rule
        else rows[target.index] = rule
    }
    override fun bankPlan(installed: Set<String>): BankConfirmation? {
        val ui = current()
        val plan = BankApps.plan(ui.appMode, ui.apps, installed)
        if (plan.found.isEmpty()) { AppState.message = I18n.tr("Установленных банков и госуслуг из списка не нашлось"); return null }
        if (plan.added.isEmpty() && ui.appMode == 2) { AppState.message = I18n.tr("Уже в списке: эти программы и так идут мимо VPN"); return null }
        return BankConfirmation(ui.appMode, ui.apps, plan)
    }
    override fun applyBank(confirmation: BankConfirmation) {
        synchronized(AppState) {
            if (AppState.frozen || !RoutingEditPolicy.canApplyBank(AppState.appMode, AppState.apps, confirmation)) { stale(); return }
            change {
                val old = AppState.apps.toList()
                val next = old + confirmation.plan.added.filterNot { it in old }
                set({ AppState.apps.toList() }, { AppState.apps.clear(); AppState.apps.addAll(it) }, next)
                set(AppState::appMode, confirmation.plan.mode)
            }
        }
    }
    override fun openRuleDraft(): RoutingRuleDraft? = synchronized(AppState) {
        if (AppState.frozen || Demo.active || AppState.activeProfile == "sub") return@synchronized null
        val owner = AppState.profiles.firstOrNull { it.id == AppState.activeProfile } ?: return@synchronized null
        RoutingRuleDraft(owner, RoutingConfigSnapshot.capture())
    }

    private fun draftCurrent(draft: RoutingRuleDraft): Boolean =
        !Demo.active && draft.matches(AppState.profiles.firstOrNull { it.id == AppState.activeProfile },
            AppState.activeProfile, RoutingConfigSnapshot.capture(), AppState.frozen)

    override suspend fun compareRuleDraft(draft: RoutingRuleDraft, target: String, port: Int?,
                                         protocol: String): RoutingDraftComparison? {
        if (!synchronized(AppState) { draftCurrent(draft) } || !draft.validChanges()) return null
        val comparison = withContext(Dispatchers.IO) {
            val input = draft.base
            val whitelist = if (input.useWhitelist) runCatching {
                java.io.File(app.filesDir, "whitelist.txt").readLines()
                    .map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
            }.getOrDefault(emptyList()) else emptyList()
            RoutingDraftPreview.compare(draft, GeoTags.load(GeoData.assetDir(app)), whitelist,
                AsnPrefixes.prefixes(app, input.presets), input.ruGeo && GeoData.ready(app), target, port, protocol)
        }
        return comparison.takeIf { synchronized(AppState) { draftCurrent(draft) } }
    }

    override suspend fun commitRuleDraft(draft: RoutingRuleDraft): RoutingDraftCommit {
        if (!synchronized(AppState) { draftCurrent(draft) }) return RoutingDraftCommit.STALE
        if (!draft.validChanges()) return RoutingDraftCommit.INVALID
        val validGeo = withContext(Dispatchers.IO) {
            val known = GeoTags.load(GeoData.assetDir(app))
            draft.changedRules().all { rule -> GeoTags.sanitize(rule, known).dropped.isEmpty() }
        }
        if (!validGeo) return RoutingDraftCommit.INVALID
        return synchronized(AppState) {
            if (Demo.active) return@synchronized RoutingDraftCommit.STALE
            RoutingDraftCommitPolicy.apply(draft,
                AppState.profiles.firstOrNull { it.id == AppState.activeProfile },
                AppState.activeProfile, RoutingConfigSnapshot.capture(), AppState.frozen) { rows, action ->
                try {
                    SettingsMutation.apply(AppState.frozen, false, {
                        set({ AppState.rules.toList() }, { AppState.rules.clear(); AppState.rules.addAll(it) }, rows)
                        set(AppState::defaultAction, action)
                    }) { AppState.trySave() }
                } catch (_: Exception) { false }
            }
        }
    }

    override fun explain(pkg: String, target: String, port: Int?, protocol: String): RouteExplanation {
        val input = RoutingConfigSnapshot.capture()
        return RouteExplain.evaluate(AppState.routingOptions(input), input.appMode, input.apps,
            pkg, app.packageName, target, port, protocol)
    }
}
