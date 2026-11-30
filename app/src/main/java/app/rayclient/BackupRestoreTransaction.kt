package app.rayclient

/**
 * Prepare every sensitive field before editing preferences, then replace or restore the
 * previous snapshot. The caller owns the AppState lock and VPN-idle checks.
 * No disk access, Android context or Keystore implementation is embedded here.
 */
internal object BackupRestoreTransaction {
    enum class Result { RESTORED, ROLLED_BACK, ROLLBACK_FAILED }

    fun prepare(
        normalized: Map<String, Any>,
        sealedKeys: Set<String>,
        seal: (Map<String, String>) -> Map<String, String>?
    ): Map<String, Any>? {
        val sensitive = LinkedHashMap<String, String>()
        for ((key, value) in normalized) {
            if (key in sealedKeys) sensitive[key] = value as? String ?: return null
        }
        val encrypted = if (sensitive.isEmpty()) emptyMap()
            else try { seal(sensitive) ?: return null } catch (_: Exception) { return null }
        if (encrypted.keys != sensitive.keys) return null
        return LinkedHashMap(normalized).apply { putAll(encrypted) }
    }

    /**
     * SharedPreferences.commit can change the memory snapshot before disk failure.
     * Exceptions are treated like a failed commit. If rollback cannot be confirmed,
     * keep saves frozen instead of overwriting potentially restored data.
     */
    fun replace(
        previous: Map<String, *>,
        prepared: Map<String, *>,
        freeze: (Boolean) -> Unit,
        write: (Map<String, *>) -> Boolean
    ): Result {
        val old = previous.toMap()
        fun attempt(snapshot: Map<String, *>): Boolean =
            try { write(snapshot) } catch (_: Exception) { false }

        freeze(true)
        if (attempt(prepared)) return Result.RESTORED
        if (!attempt(old)) return Result.ROLLBACK_FAILED
        freeze(false)
        return Result.ROLLED_BACK
    }
}
