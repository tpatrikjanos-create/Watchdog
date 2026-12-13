package com.system.remote

import android.app.Application
import android.os.SystemClock
import com.system.remote.core.AppLog
import com.system.remote.core.ModuleManager
import com.system.remote.core.SettingsStore
import com.system.remote.core.ShizukuController
import com.system.remote.server.Auth
import com.system.remote.server.FilePerms
import com.system.remote.server.NotificationStore
import com.system.remote.server.ScreenStreamer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class SystemApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    lateinit var settings: SettingsStore
        private set

    override fun onCreate() {
        super.onCreate()
        startedAt = SystemClock.elapsedRealtime()
        AppLog.init(this)
        settings = SettingsStore(this)
        Auth.init(this)
        FilePerms.init(this)
        NotificationStore.init(this)
        ScreenStreamer.init(this)
        ModuleManager.init(this, settings, appScope)
        ShizukuController.init(this, settings, appScope)
        AppLog.i("App", "A System elindult (verzió ${BuildConfig.VERSION_NAME})")
    }

    companion object {
        var startedAt: Long = 0
            private set
    }
}
