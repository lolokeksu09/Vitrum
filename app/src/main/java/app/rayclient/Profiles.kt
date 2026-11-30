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

internal fun AppState.activateProfile(id: String) {
    if (id == activeProfile) return
    captureActiveProfile()
    val target = if (id == "sub") subProfile() else profiles.firstOrNull { it.id == id }
    if (target == null) { message = "Профиль недоступен"; return }
    loadProfile(target); activeProfile = id; save()
}

internal fun AppState.newProfile(name: String, copy: Boolean) {
    captureActiveProfile()
    val id = UUID.randomUUID().toString()
    val p = if (copy) Profile(id, name, rules.toList(), presets.toSet(), exceptRu, useWhitelist, domainStrategy, defaultAction) else Profile(id, name, emptyList(), emptySet(), false, false, 1, 0)
    profiles += p; loadProfile(p); activeProfile = id; save()
}

internal fun AppState.renameProfile(id: String, name: String) { profiles.indexOfFirst { it.id == id }.let { if (it >= 0) profiles[it] = Profile(id, name, profiles[it].rules, profiles[it].presets, profiles[it].exceptRu, profiles[it].wl, profiles[it].ds, profiles[it].dflt) }; save() }

internal fun AppState.deleteProfile(id: String) {
    if (profiles.size <= 1) return
    profiles.removeAll { it.id == id }
    if (activeProfile == id) { val f = profiles.first(); loadProfile(f); activeProfile = f.id }
    save()
}

internal fun AppState.profileName(id: String) = if (id == "sub") "Из подписки" else profiles.firstOrNull { it.id == id }?.name ?: ""

