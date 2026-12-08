package app.rayclient

/** One process owner for user catalog writes. No Activity, ViewModel or persisted command queue. */
internal object CatalogActions {
    private val queue = CatalogActionQueue {
        AppState.message = "Не удалось выполнить операцию каталога"
    }

    fun submit(action: () -> Unit) {
        if (!queue.submit(action)) AppState.message = "Слишком много операций каталога. Повторите позже."
    }

    fun acceptMove(id: String, url: String) = submit {
        synchronized(AppState) {
            if (AppState.pendingMove == (id to url)) AppState.acceptMove(id, url)
        }
    }

    /** Dismiss only the proposal displayed by this UI callback. */
    fun dismissMove(id: String, url: String) = synchronized(AppState) {
        AppState.pendingMove = SubscriptionMovePolicy.clearMatching(AppState.pendingMove, id, url)
    }

    fun declineMove(id: String, url: String) = submit {
        synchronized(AppState) {
            if (AppState.pendingMove == (id to url)) AppState.declineMove(id, url)
        }
    }

    /** Settings submission rollback also covers catalog sort and favorites. */
    fun setSort(sort: CatalogSort) = submit {
        synchronized(AppState) {
            SettingsMutation.apply(AppState.frozen, Demo.active, {
                set(AppState::sortPing, sort == CatalogSort.PING)
                set(AppState::sortRating, sort == CatalogSort.RATING)
            }) { AppState.trySave() }
        }
    }

    fun toggleFavorite(id: String) = submit {
        synchronized(AppState) {
            if (AppState.frozen) return@synchronized
            val link = AppState.servers.firstOrNull { it.id == id }?.link ?: return@synchronized
            val previous = AppState.favs.toList()
            val next = if (link in previous) previous.filterNot { it == link } else previous + link
            SettingsMutation.apply(false, Demo.active, {
                set({ AppState.favs.toList() }, { AppState.favs.clear(); AppState.favs.addAll(it) }, next)
            }) { AppState.trySave() }
        }
    }
}
