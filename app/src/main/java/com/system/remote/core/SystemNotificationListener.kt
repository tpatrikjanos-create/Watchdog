package com.system.remote.core

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.system.remote.server.NotificationStore

/** Receives only what Android exposes to notification listeners. */
class SystemNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        AppLog.i("Értesítések", "Értesítés-figyelő csatlakozva")
        ModuleManager.refresh()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (ModuleManager.enabled.value[ModuleId.NOTIFICATIONS] != true) return
        runCatching { NotificationStore.onPosted(sbn) }
            .onFailure { AppLog.i("Értesítések", "Hiba: ${it.message}") }
    }

    override fun onListenerDisconnected() {
        AppLog.i("Értesítések", "Értesítés-figyelő leválasztva")
        ModuleManager.refresh()
    }
}
