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
internal enum class RuleCommit { APPLIED, STALE }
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
    fun toggleApp(pkg: String, enabled: Boolean)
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
    fun saveApps()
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
    private fun change(profileOnly: Boolean = false, reload: Boolean = false, block: () -> Unit) {
        synchronized(AppState) {
            if (AppState.frozen || (profileOnly && AppState.activeProfile == "sub")) return
            block()
            AppState.save()
        }
        if (reload && RayVpnService.connected) RayVpnService.requestReload()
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
                RoutingFlag.EXCEPT_RU -> AppState.exceptRu = enabled
                RoutingFlag.WHITELIST -> AppState.useWhitelist = enabled
                RoutingFlag.ADS -> AppState.blockAds = enabled
                RoutingFlag.LAN -> AppState.bypassLan = enabled
                RoutingFlag.SNIFF -> AppState.sniff = enabled
                RoutingFlag.IPV6 -> AppState.blockV6 = enabled
            }
        }
    }
    override fun setAppMode(mode: Int) { require(mode in 0..2); change { AppState.appMode = mode } }
    override fun toggleApp(pkg: String, enabled: Boolean) {
        synchronized(AppState) {
            if (AppState.frozen) return
            if (enabled && pkg !in AppState.apps) AppState.apps += pkg
            else if (!enabled) AppState.apps.removeAll { it == pkg }
        }
    }
    override fun saveApps() { change {} }
    override fun setPreset(id: String, enabled: Boolean) {
        change(profileOnly = true) { if (enabled) AppState.presets += id else AppState.presets -= id }
    }
    override fun setDefault(profile: String, action: Int) {
        require(action in 0..2)
        synchronized(AppState) {
            if (profile != AppState.activeProfile) { stale(); return }
            change(profileOnly = true) { AppState.defaultAction = action }
        }
    }
    override fun setDomainStrategy(strategy: Int) { require(strategy in 0..2); change(profileOnly = true) { AppState.domainStrategy = strategy } }
    override fun setBalancerStrategy(strategy: Int) { require(strategy in 0..3); change(profileOnly = true) { AppState.balancerStrategy = strategy } }
    private fun mutateRule(target: RuleTarget, block: () -> Unit): RuleCommit = synchronized(AppState) {
        if (AppState.frozen || !RoutingEditPolicy.matches(AppState.activeProfile, AppState.rules, target)) {
            stale()
            return RuleCommit.STALE
        }
        block()
        AppState.save()
        RuleCommit.APPLIED
    }
    override fun toggleRule(target: RuleTarget, enabled: Boolean) {
        val r = target.original ?: return
        mutateRule(target) { AppState.rules[target.index] = Rule(r.kind, r.value, r.action, enabled) }
    }
    override fun moveRule(target: RuleTarget, direction: Int) {
        if (target.original == null) return
        mutateRule(target) {
            RuleOrder.move(AppState.rules.toList(), target.index, direction)?.let {
                AppState.rules.clear(); AppState.rules.addAll(it)
            }
        }
    }
    override fun deleteRule(target: RuleTarget) {
        if (target.original != null) mutateRule(target) { AppState.rules.removeAt(target.index) }
    }
    override suspend fun validateGeo(rule: Rule): List<String> = withContext(Dispatchers.IO) {
        GeoTags.sanitize(rule, GeoTags.load(GeoData.assetDir(app))).dropped
    }
    override fun commitRule(target: RuleTarget, rule: Rule): RuleCommit = mutateRule(target) {
        if (target.original == null) AppState.rules += rule
        else AppState.rules[target.index] = rule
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
                confirmation.plan.added.forEach { if (it !in AppState.apps) AppState.apps += it }
                AppState.appMode = confirmation.plan.mode
            }
        }
    }
    override fun explain(pkg: String, target: String, port: Int?, protocol: String): RouteExplanation {
        val input = RoutingConfigSnapshot.capture()
        return RouteExplain.evaluate(AppState.routingOptions(input), input.appMode, input.apps,
            pkg, app.packageName, target, port, protocol)
    }
}
