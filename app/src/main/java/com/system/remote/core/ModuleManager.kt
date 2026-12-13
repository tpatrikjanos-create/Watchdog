package com.system.remote.core

import android.app.AppOpsManager
import android.content.Context
import android.os.Environment
import android.os.Process
import androidx.core.app.NotificationManagerCompat
import com.system.remote.server.RemoteServer
import com.system.remote.server.RemoteService
import com.system.remote.server.ScreenStreamer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Combines the saved switches with the real requirements (permissions, Shizuku, server) into one
 * status per module, and starts/stops the background server with the Connection switch.
 */
object ModuleManager {
    private lateinit var app: Context
    private lateinit var settings: SettingsStore
    private lateinit var scope: CoroutineScope

    private val _enabled = MutableStateFlow<Map<ModuleId, Boolean>>(emptyMap())
    val enabled: StateFlow<Map<ModuleId, Boolean>> = _enabled

    private val _statuses = MutableStateFlow<Map<ModuleId, ModuleStatus>>(emptyMap())
    val statuses: StateFlow<Map<ModuleId, ModuleStatus>> = _statuses

    fun init(context: Context, settingsStore: SettingsStore, appScope: CoroutineScope) {
        app = context.applicationContext
        settings = settingsStore
        scope = appScope
        scope.launch {
            settings.enabled.collect {
                val before = _enabled.value
                _enabled.value = it
                applySideEffects(before, it)
                refresh()
            }
        }
    }

    private fun applySideEffects(before: Map<ModuleId, Boolean>, now: Map<ModuleId, Boolean>) {
        val conn = now[ModuleId.CONNECTION] == true
        if (conn && (before[ModuleId.CONNECTION] != true || !RemoteService.running.value)) RemoteService.start(app)
        if (!conn && before[ModuleId.CONNECTION] == true) RemoteService.stop(app)
        if (now[ModuleId.SCREEN] != true || now[ModuleId.SHIZUKU] != true) ScreenStreamer.stopAll()
    }

    fun setEnabled(id: ModuleId, value: Boolean) {
        scope.launch {
            settings.setEnabled(id, value)
            AppLog.i("Beállítás", "${id.title}: ${if (value) "bekapcsolva" else "kikapcsolva"}")
        }
    }

    fun refresh() {
        if (!::app.isInitialized) return
        val old = _statuses.value
        val new = ModuleId.entries.associateWith { compute(it) }
        _statuses.value = new
        for (id in ModuleId.entries) {
            val before = old[id] ?: continue
            val after = new[id] ?: continue
            if (before::class != after::class) AppLog.i(id.title, "Állapot: ${label(after)}")
        }
    }

    private fun compute(id: ModuleId): ModuleStatus {
        if (_enabled.value[id] != true) return ModuleStatus.Off
        return when (id) {
            ModuleId.SHIZUKU -> shizukuStatus()
            ModuleId.CONNECTION -> connectionStatus()
            ModuleId.SCREEN -> when {
                _enabled.value[ModuleId.SHIZUKU] != true -> ModuleStatus.Unavailable(
                    "A képernyő nézéséhez a Shizuku modul is kell.",
                    FixAction.ENABLE_SHIZUKU_MODULE,
                )
                shizukuStatus() !is ModuleStatus.Working -> ModuleStatus.Unavailable(
                    "A Shizuku most nem működik. Nézd meg a Shizuku fület.",
                )
                else -> remote("Nézhető a böngészőből" +
                    if (ScreenStreamer.viewers > 0) " (most ${ScreenStreamer.viewers} néző)" else "")
            }
            ModuleId.FILES -> if (!Environment.isExternalStorageManager()) {
                ModuleStatus.Unavailable("Hiányzik a „Minden fájl elérése” engedély.", FixAction.ALL_FILES)
            } else remote("A közös mappák elérhetők a böngészőből")
            ModuleId.NOTIFICATIONS -> if (!hasNotificationAccess()) {
                ModuleStatus.Unavailable(
                    "Hiányzik az értesítés-hozzáférés. Ha a kapcsoló szürke, előbb az app adatlapján " +
                        "a ⋮ menüben engedélyezd a „Korlátozott beállításokat”.",
                    FixAction.NOTIFICATION_ACCESS,
                    FixAction.APP_DETAILS,
                )
            } else remote("Figyeli a kiválasztott appokat")
            ModuleId.DEVICE -> remote(
                if (hasUsageAccess()) "Akku, tárhely, memória, hálózat, appok és használat"
                else "Működik. Az appok napi használatához külön engedély kell (Modulok → Eszközállapot).",
            )
        }
    }

    /** Remote features work only when the Connection module is running. */
    private fun remote(detail: String): ModuleStatus {
        if (_enabled.value[ModuleId.CONNECTION] != true) {
            return ModuleStatus.Unavailable(
                "Az előfeltételek rendben, de a Távoli kapcsolat modul ki van kapcsolva.",
                FixAction.ENABLE_CONNECTION,
            )
        }
        if (!RemoteService.running.value) {
            return ModuleStatus.Unavailable("A szerver nem fut. Nézd meg a Távoli kapcsolat modult.")
        }
        return ModuleStatus.Working(detail)
    }

    private fun connectionStatus(): ModuleStatus {
        if (!RemoteService.running.value) {
            return ModuleStatus.Unavailable(RemoteService.error.value ?: "A szerver indul…")
        }
        val ip = DeviceInfo.tailscaleIp()
            ?: return ModuleStatus.Unavailable(
                "A szerver fut, de nem látok Tailscale címet. Kapcsold be a Tailscale appot.",
                FixAction.OPEN_TAILSCALE,
            )
        return ModuleStatus.Working("http://$ip:${RemoteServer.PORT}")
    }

    private fun shizukuStatus(): ModuleStatus {
        val s = ShizukuController.state.value
        return when {
            !s.installed -> ModuleStatus.Unavailable("A Shizuku nincs telepítve.", FixAction.INSTALL_SHIZUKU)
            !s.running -> ModuleStatus.Unavailable(
                "A Shizuku nem fut. Indítsd el a Shizuku appban.",
                FixAction.OPEN_SHIZUKU,
            )
            !s.granted -> ModuleStatus.Unavailable(
                "A System még nem kapott engedélyt a Shizukutól.",
                FixAction.REQUEST_SHIZUKU,
            )
            else -> ModuleStatus.Working(
                if (s.uid == 2000) "Fut, shell jogosultsággal" else "Fut (uid ${s.uid ?: "?"})",
            )
        }
    }

    fun hasNotificationAccess(): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(app).contains(app.packageName)

    fun hasUsageAccess(): Boolean {
        val ops = app.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = ops.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            app.packageName,
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun label(status: ModuleStatus?): String = when (status) {
        is ModuleStatus.Working -> "Működik"
        is ModuleStatus.Unavailable -> "Nem elérhető"
        ModuleStatus.Off, null -> "Kikapcsolva"
    }
}
