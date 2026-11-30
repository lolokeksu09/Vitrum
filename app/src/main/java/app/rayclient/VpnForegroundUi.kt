package app.rayclient

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.service.quicksettings.TileService
import androidx.core.app.ServiceCompat

/** Android foreground notification and launcher surfaces; session decisions stay in the service. */
internal class VpnForegroundUi(private val service: RayVpnService) {
    private fun notification(text: String): Notification {
        val nm = service.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("vpn", "VPN", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(service, 0, Intent(service, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stopI = PendingIntent.getService(service, 1, Intent(service, RayVpnService::class.java).setAction(RayVpnService.ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        @Suppress("DEPRECATION")
        val b = Notification.Builder(service, "vpn").setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(service.getString(R.string.app_name)).setContentText(I18n.tr(text)).setContentIntent(open).setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, I18n.tr("Отключить"), stopI)
        if (AppState.privateNotif) b.setVisibility(Notification.VISIBILITY_PRIVATE)   // на заблокированном экране названия сервера нет
            .setPublicVersion(Notification.Builder(service, "vpn").setSmallIcon(R.drawable.ic_tile).setContentTitle(BRAND).setContentText(I18n.tr("VPN работает")).build())
        return b.build()
    }


    fun start(text: String) {
        ServiceCompat.startForeground(service, 1, notification(text),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
    }

    fun update(text: String) {
        runCatching { service.getSystemService(NotificationManager::class.java).notify(1, notification(text)) }
    }

    fun refreshSurfaces() {
        VpnWidget.refresh(service)
        runCatching { TileService.requestListeningState(service, ComponentName(service, VpnTileService::class.java)) }
    }

    fun stop() {
        runCatching { ServiceCompat.stopForeground(service, ServiceCompat.STOP_FOREGROUND_REMOVE) }
    }
}
