package app.rayclient

/** A detached multi-edit draft owned by the exact profile and captured rule/settings snapshot. */
internal data class RoutingRuleDraft(
    val owner: Profile,
    val base: RoutingConfigSnapshot,
    val rules: List<Rule> = base.rules,
    val defaultAction: Int = base.defaultAction
) {
    // Dirty state compares ordered rule contents, not reference identity.
    // Ownership and stale-target checks deliberately retain reference equality.
    val changed: Boolean get() = defaultAction != base.defaultAction ||
        rules.size != base.rules.size || rules.indices.any { index ->
            val current = rules[index]
            val saved = base.rules[index]
            current.kind != saved.kind || current.value != saved.value ||
                current.action != saved.action || current.enabled != saved.enabled
        }
    fun matches(profile: Profile?, activeId: String, current: RoutingConfigSnapshot, frozen: Boolean): Boolean =
        !frozen && activeId != "sub" && activeId == owner.id && profile === owner && base == current

    fun put(index: Int, rule: Rule): RoutingRuleDraft {
        if (!valid(rule) || (index != -1 && index !in rules.indices)) return this
        if (index == -1) return if (rules.size >= MAX_RULES) this else copy(rules = rules + rule)
        val old = rules[index]
        if (old.kind == rule.kind && old.value == rule.value && old.action == rule.action && old.enabled == rule.enabled) return this
        return copy(rules = rules.toMutableList().also { it[index] = rule })
    }
    fun toggle(index: Int): RoutingRuleDraft {
        val old = rules.getOrNull(index) ?: return this
        return put(index, Rule(old.kind, old.value, old.action, !old.enabled))
    }
    fun move(index: Int, direction: Int): RoutingRuleDraft =
        RuleOrder.move(rules, index, direction)?.let { copy(rules = it) } ?: this
    fun remove(index: Int): RoutingRuleDraft =
        if (index !in rules.indices) this else copy(rules = rules.filterIndexed { i, _ -> i != index })
    fun setDefault(action: Int): RoutingRuleDraft =
        if (action !in 0..2) this else copy(defaultAction = action)
    fun changedRules(): List<Rule> = rules.filter { candidate -> base.rules.none { it === candidate } }
    fun validChanges(): Boolean = defaultAction in 0..2 &&
        rules.size <= maxOf(MAX_RULES, base.rules.size) && changedRules().all(::valid)
    fun proposed() = base.copy(rules = rules.toList(), defaultAction = defaultAction)

    companion object {
        const val MAX_RULES = 512
        const val MAX_VALUE = 8192
        fun valid(rule: Rule): Boolean = rule.kind in 0..2 && rule.action in 0..2 &&
            rule.value.length <= MAX_VALUE && RuleCheck.tokens(rule.value).isNotEmpty() &&
            RuleCheck.invalid(rule.kind, rule.value).isEmpty()
    }
}

internal data class RoutingDraftComparison(val saved: RouteExplanation, val proposed: RouteExplanation)

internal object RoutingDraftPreview {
    /** Both sides use one local resolution snapshot and the existing ordered TUN evaluator.
     * Android app inclusion and actual traffic are explicitly outside this preview. */
    fun compare(draft: RoutingRuleDraft, known: GeoTags.Known?, whitelist: List<String>,
                presetIps: List<String>, geoReady: Boolean, target: String, port: Int?,
                protocol: String): RoutingDraftComparison {
        val saved = draft.base.resolve(known, whitelist, presetIps, geoReady)
        val proposed = draft.proposed().resolve(known, whitelist, presetIps, geoReady)
        fun explain(resolved: RoutingConfigSnapshot.Resolved) =
            RouteExplain.evaluateTunRoute(resolved.options, target, port, protocol)
        return RoutingDraftComparison(explain(saved), explain(proposed))
    }
}

internal enum class RoutingDraftCommit { APPLIED, STALE, INVALID, SAVE_FAILED }

internal object RoutingDraftCommitPolicy {
    fun apply(draft: RoutingRuleDraft, profile: Profile?, activeId: String,
              current: RoutingConfigSnapshot, frozen: Boolean, persist: (List<Rule>, Int) -> Boolean): RoutingDraftCommit {
        if (!draft.matches(profile, activeId, current, frozen)) return RoutingDraftCommit.STALE
        if (!draft.validChanges()) return RoutingDraftCommit.INVALID
        if (!draft.changed) return RoutingDraftCommit.APPLIED
        return if (persist(draft.rules.toList(), draft.defaultAction)) RoutingDraftCommit.APPLIED
            else RoutingDraftCommit.SAVE_FAILED
    }
}
