package app.rayclient

/** A profile's editable contents, independent of the catalog, UI and persistence. */
internal data class RoutingProfileDraft(
    val rules: List<Rule>,
    val presets: Set<String>,
    val exceptRu: Boolean,
    val whitelist: Boolean,
    val domainStrategy: Int,
    val defaultAction: Int
) {
    fun snapshot(previous: Profile): Profile {
        // Rule reference identity remains intentional: stale editor targets rely on it.
        if (previous.rules == rules && previous.presets == presets &&
            previous.exceptRu == exceptRu && previous.wl == whitelist &&
            previous.ds == domainStrategy && previous.dflt == defaultAction) return previous
        return Profile(previous.id, previous.name, rules.toList(), presets.toSet(), exceptRu,
            whitelist, domainStrategy, defaultAction)
    }
}
