package com.system.remote.core

import android.service.notification.NotificationListenerService

/**
 * Declared now so Android can grant notification access in Phase 2.
 * Forwarding notifications is implemented in Phase 4.
 */
class SystemNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        AppLog.i("Értesítések", "Értesítés-figyelő csatlakozva")
        ModuleManager.refresh()
    }

    override fun onListenerDisconnected() {
        AppLog.i("Értesítések", "Értesítés-figyelő leválasztva")
        ModuleManager.refresh()
    }
}
