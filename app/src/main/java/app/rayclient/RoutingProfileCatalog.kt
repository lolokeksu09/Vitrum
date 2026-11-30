package app.rayclient

/** A staged routing-profile transition. Existing rule references remain intact. */
internal data class RoutingProfileCatalog(
    val profiles: List<Profile>, val activeId: String, val draft: RoutingProfileDraft
) {
    private fun captured(): List<Profile> = profiles.map {
        if (it.id == activeId && activeId != "sub") draft.snapshot(it) else it
    }

    private fun withActive(list: List<Profile>, target: Profile) =
        RoutingProfileCatalog(list, target.id, RoutingProfileDraft(target.rules.toList(), target.presets.toSet(),
            target.exceptRu, target.wl, target.ds, target.dflt))

    fun activate(id: String, subscription: Profile?): RoutingProfileCatalog? {
        if (id == activeId) return this
        val list = captured()
        val target = (if (id == "sub") subscription else list.firstOrNull { it.id == id }) ?: return null
        return withActive(list, target)
    }

    fun create(id: String, name: String, copy: Boolean): RoutingProfileCatalog {
        require(id != "sub" && profiles.none { it.id == id })
        val target = if (copy) Profile(id, name, draft.rules.toList(), draft.presets.toSet(),
            draft.exceptRu, draft.whitelist, draft.domainStrategy, draft.defaultAction)
        else Profile(id, name, emptyList(), emptySet(), false, false, 1, 0)
        return withActive(captured() + target, target)
    }

    fun rename(id: String, name: String): RoutingProfileCatalog? {
        if (id == "sub" || profiles.none { it.id == id }) return null
        val list = captured().map {
            if (it.id == id && it.name != name)
                Profile(it.id, name, it.rules, it.presets, it.exceptRu, it.wl, it.ds, it.dflt)
            else it
        }
        return copy(profiles = list)
    }

    fun delete(id: String): RoutingProfileCatalog? {
        if (id == "sub" || profiles.size <= 1 || profiles.none { it.id == id }) return null
        val list = captured().filterNot { it.id == id }
        return if (activeId == id) withActive(list, list.first()) else copy(profiles = list)
    }
}
