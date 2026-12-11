package app.rayclient

// One physical request per process; all ownership/settings changes use AppState's monitor.
private val updateOwner = UpdateCheckOwner()

internal fun AppState.updateSourceChanged() {
    updateOwner.sourceChanged()
    updateInfo = null
}

internal fun AppState.updateAutomaticDisabled() = updateOwner.automaticDisabled()

internal fun AppState.checkUpdate(silent: Boolean) {
    val (ticket, app) = synchronized(this) {
        val context = ctx ?: return
        val request = updateOwner.begin(updateUrl.trim(), silent, updAutoDefault, lastUpd,
            System.currentTimeMillis(), !frozen && !Demo.active) ?: return
        updateChecking = true
        updateInfo = null
        request to context.applicationContext
    }

    fun complete(result: Result<UpdateInfo?>) = synchronized(this) {
        val current = updateOwner.finish(ticket, updateUrl.trim(), updAutoDefault, !frozen && !Demo.active)
        updateChecking = updateOwner.running
        if (current) {
            result.onSuccess { info ->
                val previous = lastUpd
                lastUpd = System.currentTimeMillis()
                // Preserve the existing storage contract; a failed save must not advance the throttle.
                if (!runCatching { trySave() }.getOrDefault(false)) lastUpd = previous
                updateInfo = info
                if (info == null && !ticket.silent) message = "Обновлений нет"
            }.onFailure {
                if (!ticket.silent) message = "Не удалось проверить обновления"
            }
        }
        Unit
    }

    try {
        Thread({
            val result = try {
                if (ticket.source.isEmpty()) Updater.checkDefault(app) else Updater.check(app, ticket.source)
            } catch (e: Exception) {
                Result.failure(e)
            }
            complete(result)
        }, "VitrumUpdateCheck").start()
    } catch (e: Exception) {
        complete(Result.failure(e))
    }
}

internal fun AppState.autoCheckUpdate() = checkUpdate(true)
