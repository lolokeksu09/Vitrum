package app.rayclient

/** Idle selection only. An active VPN route is owned by RayVpnService. */
internal object IdleSelectionPolicy {
    fun commit(target: Server, current: Server?, selectedId: String?, frozen: Boolean,
               connected: Boolean, busy: Boolean, blocked: Boolean,
               persist: (String) -> Boolean): Boolean {
        if (frozen || current?.id != target.id || current.link != target.link ||
            connected || busy || blocked) return false
        if (selectedId == target.id) return true
        return persist(target.id)
    }
}

internal object IdleServerSelection {
    fun commit(target: Server): Boolean = synchronized(AppState) {
        try {
            IdleSelectionPolicy.commit(target, AppState.servers.firstOrNull { it.id == target.id },
                AppState.selectedId, AppState.frozen, RayVpnService.connected,
                RayVpnService.busy || RayVpnService.switching || AppState.quickBusy, RayVpnService.blocked) { id ->
                SettingsMutation.apply(AppState.frozen, Demo.active, {
                    set(AppState::selectedId, id)
                }) { AppState.trySave() }
            }
        } catch (_: Exception) {
            AppState.message = "Не удалось подтвердить сохранение. Перезапустите приложение."
            false
        }
    }
}
