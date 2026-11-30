package app.rayclient

import java.util.UUID

// ---------- профили маршрутизации ----------
/** Preserve the original Profile object when the editable draft is unchanged. */
internal fun AppState.snapshotOf(p: Profile) = RoutingProfileDraft(rules.toList(), presets.toSet(),
    exceptRu, useWhitelist, domainStrategy, defaultAction).snapshot(p)

internal fun AppState.captureActiveProfile() {
    if (activeProfile == "sub") return
    val index = profiles.indexOfFirst { it.id == activeProfile }
    if (index < 0) return
    val previous = profiles[index]
    val next = snapshotOf(previous)
    if (next !== previous) profiles[index] = next
}

internal fun AppState.loadProfile(p: Profile) { rules.clear(); rules.addAll(p.rules); presets.clear(); presets.addAll(p.presets); exceptRu = p.exceptRu; useWhitelist = p.wl; domainStrategy = p.ds; defaultAction = p.dflt }

/** Маршрутизация из заголовка подписки (если панель её передаёт). */
internal fun AppState.subProfile(): Profile? = subs.firstNotNullOfOrNull { s -> if (s.routing.isBlank()) null else HappRouting.parse(s.routing) }
    ?.let { Profile("sub", "Из подписки", it.rules, emptySet(), false, false, it.domainStrategy) }

private fun AppState.profileCatalog() = RoutingProfileCatalog(profiles.toList(), activeProfile,
    RoutingProfileDraft(rules.toList(), presets.toSet(), exceptRu, useWhitelist, domainStrategy, defaultAction))

private fun AppState.editProfiles(transform: (RoutingProfileCatalog) -> RoutingProfileCatalog?): Boolean =
    synchronized(AppState) {
        if (frozen) return@synchronized false
        val before = profileCatalog()
        val next = transform(before) ?: run {
            message = "Профиль недоступен"
            return@synchronized false
        }
        if (next == before) return@synchronized true
        try {
            SettingsMutation.apply(frozen, Demo.active, {
                set({ profiles.toList() }, { profiles.clear(); profiles.addAll(it) }, next.profiles)
                set(AppState::activeProfile, next.activeId)
                set({ rules.toList() }, { rules.clear(); rules.addAll(it) }, next.draft.rules)
                set({ presets.toList() }, { presets.clear(); presets.addAll(it) }, next.draft.presets.toList())
                set(AppState::exceptRu, next.draft.exceptRu)
                set(AppState::useWhitelist, next.draft.whitelist)
                set(AppState::domainStrategy, next.draft.domainStrategy)
                set(AppState::defaultAction, next.draft.defaultAction)
            }) { trySave() }
        } catch (_: Exception) {
            message = "Не удалось сохранить профиль: изменения отменены"
            false
        }
    }

internal fun AppState.activateProfile(id: String): Boolean =
    editProfiles { it.activate(id, if (id == "sub") subProfile() else null) }

internal fun AppState.newProfile(name: String, copy: Boolean): Boolean =
    editProfiles { it.create(UUID.randomUUID().toString(), name, copy) }

internal fun AppState.renameProfile(id: String, name: String): Boolean =
    editProfiles { it.rename(id, name) }

internal fun AppState.deleteProfile(id: String): Boolean =
    editProfiles { it.delete(id) }

internal fun AppState.profileName(id: String) = if (id == "sub") "Из подписки" else profiles.firstOrNull { it.id == id }?.name ?: ""

