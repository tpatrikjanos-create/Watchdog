package com.system.remote.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.system.remote.R
import com.system.remote.core.AppLog
import com.system.remote.core.DeviceInfo
import com.system.remote.core.ModuleManager
import com.system.remote.ui.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Foreground service that keeps the server alive in the background. Visible notification, always. */
class RemoteService : Service() {

    companion object {
        private const val CHANNEL = "system_remote"
        private const val NOTIFICATION_ID = 1

        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running

        private val _error = MutableStateFlow<String?>(null)
        val error: StateFlow<String?> = _error

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, RemoteService::class.java))
            }.onFailure {
                AppLog.i("Kapcsolat", "A szolgáltatás nem indítható most: ${it.message}")
                _error.value = "Nem indult el: ${it.message}. Nyisd meg egyszer az appot."
                ModuleManager.refresh()
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, RemoteService::class.java))
        }
    }

    private var server: RemoteServer? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Távoli kapcsolat", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Jelzi, hogy a System szervere fut."
            },
        )
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), type)
        startServer()
    }

    private fun startServer() {
        try {
            val s = RemoteServer(applicationContext)
            s.start(30_000, false)
            server = s
            _running.value = true
            _error.value = null
            AppLog.i("Kapcsolat", "Szerver fut a ${RemoteServer.PORT}-es porton" +
                (DeviceInfo.tailscaleIp()?.let { " (Tailscale: $it)" } ?: " (Tailscale cím nem látszik)"))
        } catch (e: Exception) {
            _running.value = false
            _error.value = "A szerver nem indult el: ${e.message}"
            AppLog.i("Kapcsolat", "A szerver nem indult el: ${e.message}")
        }
        ModuleManager.refresh()
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("System: távoli kapcsolat fut")
            .setContentText("Tailscale-en keresztül érhető el. Kikapcsolás: System → Modulok.")
            .setOngoing(true)
            .setContentIntent(open)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (server == null) startServer()
        return START_STICKY
    }

    override fun onDestroy() {
        server?.stop()
        server = null
        ScreenStreamer.stopAll()
        _running.value = false
        AppLog.i("Kapcsolat", "Szerver leállítva")
        ModuleManager.refresh()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
