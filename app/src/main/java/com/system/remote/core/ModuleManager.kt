package com.system.remote.core

import android.app.AppOpsManager
import android.content.Context
import android.os.Environment
import android.os.Process
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Combines the saved switches with the real requirements (permissions, Shizuku) into one status per module.
 * Modules never depend on each other except where stated (Screen needs Shizuku).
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
                _enabled.value = it
                refresh()
            }
        }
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
            val before = old[id]
            val after = new[id]
            if (before != null && before::class != after!!::class) {
                AppLog.i(id.title, "Állapot: ${label(after)}")
            }
        }
    }

    private fun compute(id: ModuleId): ModuleStatus {
        if (_enabled.value[id] != true) return ModuleStatus.Off
        return when (id) {
            ModuleId.SHIZUKU -> shizukuStatus()
            ModuleId.SCREEN -> when {
                _enabled.value[ModuleId.SHIZUKU] != true -> ModuleStatus.Unavailable(
                    "A képernyő nézéséhez a Shizuku modul is kell.",
                    FixAction.ENABLE_SHIZUKU_MODULE,
                )
                shizukuStatus() !is ModuleStatus.Working -> ModuleStatus.Unavailable(
                    "A Shizuku most nem működik. Nézd meg a Shizuku fület.",
                )
                else -> notBuiltYet(id)
            }
            ModuleId.FILES -> if (!Environment.isExternalStorageManager()) {
                ModuleStatus.Unavailable("Hiányzik a „Minden fájl elérése” engedély.", FixAction.ALL_FILES)
            } else notBuiltYet(id)
            ModuleId.NOTIFICATIONS -> if (!hasNotificationAccess()) {
                ModuleStatus.Unavailable(
                    "Hiányzik az értesítés-hozzáférés. Ha a kapcsoló szürke, előbb az app adatlapján " +
                        "a ⋮ menüben engedélyezd a „Korlátozott beállításokat”.",
                    FixAction.NOTIFICATION_ACCESS,
                    FixAction.APP_DETAILS,
                )
            } else notBuiltYet(id)
            ModuleId.DEVICE -> if (!hasUsageAccess()) {
                ModuleStatus.Unavailable(
                    "Az appok használati statisztikájához engedély kell.",
                    FixAction.USAGE_ACCESS,
                )
            } else notBuiltYet(id)
            ModuleId.CONNECTION -> notBuiltYet(id)
        }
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

    private fun notBuiltYet(id: ModuleId) = ModuleStatus.Unavailable(
        "Az előfeltételek rendben. Maga a funkció a ${id.phase}. fázisban készül el.",
    )

    private fun hasNotificationAccess(): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(app).contains(app.packageName)

    private fun hasUsageAccess(): Boolean {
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
