package app.rayclient

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class BackupExportResult { SAVED, UNREADABLE, FAILED }

/** Decrypted values are never part of observable UI state, saved state or logs. */
internal class BackupOpened(val values: Map<String, Any>, val servers: Int, val subscriptions: Int)

internal interface BackupRepository {
    fun allowed(): Boolean
    fun canRestore(): Boolean
    suspend fun export(document: String, password: String): BackupExportResult
    suspend fun read(document: String): String?
    suspend fun unlock(file: String, password: String): BackupOpened?
    suspend fun restore(opened: BackupOpened): Boolean
    fun notify(message: String)
}

internal class LegacyBackupRepository(context: Context) : BackupRepository {
    private val app = context.applicationContext

    override fun allowed(): Boolean = !AppState.frozen && !Demo.active
    override fun canRestore(): Boolean = allowed() &&
        !RayVpnService.connected && !RayVpnService.busy && !RayVpnService.blocked && !RayVpnService.switching

    override suspend fun export(document: String, password: String): BackupExportResult =
        withContext(Dispatchers.IO) {
            if (!allowed()) return@withContext BackupExportResult.FAILED
            val values = Backup.collect(app) ?: return@withContext BackupExportResult.UNREADABLE
            val bytes = Backup.seal(values, password).toByteArray(Charsets.UTF_8)
            if (bytes.size > Backup.MAX_FILE_BYTES || !allowed()) return@withContext BackupExportResult.FAILED
            val output = app.contentResolver.openOutputStream(Uri.parse(document), "wt")
                ?: return@withContext BackupExportResult.FAILED
            output.use { it.write(bytes) }
            BackupExportResult.SAVED
        }

    override suspend fun read(document: String): String? = withContext(Dispatchers.IO) {
        if (!allowed()) return@withContext null
        app.contentResolver.openInputStream(Uri.parse(document))?.use { Backup.readLimited(it) }
    }

    override suspend fun unlock(file: String, password: String): BackupOpened? =
        withContext(Dispatchers.Default) {
            if (!allowed()) return@withContext null
            val values = Backup.open(file, password) ?: return@withContext null
            val (servers, subscriptions) = Backup.counts(values)
            BackupOpened(values, servers, subscriptions)
        }

    override suspend fun restore(opened: BackupOpened): Boolean = withContext(Dispatchers.IO) {
        // The existing restore transaction repeats the VPN/frozen guard under AppState.
        if (!canRestore()) false else Backup.restore(app, opened.values)
    }

    override fun notify(message: String) { AppState.message = I18n.tr(message) }
}
