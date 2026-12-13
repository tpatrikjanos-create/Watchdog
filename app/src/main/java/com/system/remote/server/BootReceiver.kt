package com.system.remote.server

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.system.remote.SystemApp
import com.system.remote.core.AppLog
import com.system.remote.core.ModuleId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** Starts the server after a reboot (once the PIN was entered) or after an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as SystemApp
        val enabled = runBlocking { app.settings.enabled.first() }
        AppLog.i("Kapcsolat", "Rendszeresemény: ${intent.action?.substringAfterLast('.')}")
        if (enabled[ModuleId.CONNECTION] == true) RemoteService.start(context)
    }
}
