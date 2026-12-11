package app.rayclient

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat

/** Dispatch acknowledgement is not proof that the service started or the tunnel is connected. */
internal enum class VpnDispatchResult {
    DISPATCHED, SERVICE_NOT_FOUND, SYSTEM_REJECTED, PERMISSION_DENIED
}

internal enum class VpnCommand(val action: String, val foreground: Boolean, val failure: String) {
    START(RayVpnService.ACTION_START, true, "Android не удалось запустить VPN. Откройте приложение и повторите попытку."),
    STOP(RayVpnService.ACTION_STOP, false, "Android не удалось отправить команду отключения VPN. Откройте приложение и повторите попытку.")
}

internal enum class VpnCommandOrigin { BOOT, TILE, ACTIVITY, AUTOMATION }

/** A single platform-call boundary; do not retry, change service flags or swallow unexpected bugs. */
internal object VpnCommandDispatch {
    internal fun attempt(send: () -> Boolean): VpnDispatchResult = try {
        if (send()) VpnDispatchResult.DISPATCHED else VpnDispatchResult.SERVICE_NOT_FOUND
    } catch (_: SecurityException) {
        VpnDispatchResult.PERMISSION_DENIED
    } catch (_: IllegalStateException) {
        // Includes Android's background/foreground-service start restrictions.
        VpnDispatchResult.SYSTEM_REJECTED
    }

    fun request(ctx: Context, command: VpnCommand, origin: VpnCommandOrigin): VpnDispatchResult {
        val intent = Intent(ctx, RayVpnService::class.java).setAction(command.action)
        val result = attempt {
            (if (command.foreground) ContextCompat.startForegroundService(ctx, intent)
             else ctx.startService(intent)) != null
        }
        if (result != VpnDispatchResult.DISPATCHED) {
            // Fixed enum values only: never log exception messages, server data or Intent extras.
            Log.w("VitrumVpnDispatch", "$origin ${command.name}: $result")
            AppState.message = command.failure
        }
        return result
    }
}
