package app.rayclient

import android.content.Intent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.dp

/** Use the same selection policy for the server list and diagnostic results. */
internal fun MainActivity.chooseServerFromUi(targetId: String): ServerChoiceDecision? {
    val decision = synchronized(AppState) {
        if (AppState.frozen) return null
        val target = AppState.servers.firstOrNull { it.id == targetId } ?: run {
            AppState.message = I18n.tr("Сервер больше не доступен")
            return null
        }
        val choice = ServerChoicePolicy.decide(
            target.id, AppState.selectedId, RayVpnService.connected,
            RayVpnService.busy || RayVpnService.switching || AppState.quickBusy,
            RayVpnService.blocked
        )
        if (choice == ServerChoiceDecision.SELECT && !IdleServerSelection.commit(target)) return null
        choice
    }
    when (decision) {
        ServerChoiceDecision.REQUEST_SWITCH -> startService(Intent(this, RayVpnService::class.java)
            .setAction(RayVpnService.ACTION_SWITCH)
            .putExtra(RayVpnService.EXTRA_SWITCH_SERVER_ID, targetId))
        ServerChoiceDecision.SELECT -> NetworkServerAutomation.noteManualSelection(this)
        ServerChoiceDecision.NO_CHANGE, ServerChoiceDecision.REQUIRE_DISCONNECT -> Unit
    }
    return decision
}

@Composable
internal fun ServerChoiceBlockedDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(I18n.tr("Смена сервера")) },
        text = { Text(I18n.tr("Смена сервера недоступна, пока VPN запускается, переключается или удерживает заблокированный туннель. Дождитесь завершения действия.")) },
        confirmButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(I18n.tr("Понятно"))
            }
        }
    )
}
