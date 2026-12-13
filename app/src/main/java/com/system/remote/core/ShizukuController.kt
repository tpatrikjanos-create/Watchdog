package com.system.remote.core

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/** Tracks the real Shizuku state through its official API listeners. No invented Watchdog API. */
object ShizukuController {
    const val PACKAGE = "moe.shizuku.privileged.api"
    const val FORK_RELEASES = "https://github.com/thedjchi/Shizuku/releases"
    private const val REQUEST_CODE = 4711

    data class State(
        val installed: Boolean = false,
        val versionName: String? = null,
        /** Guessed from the version name (thedjchi builds are tagged "-thedjchi"). */
        val isFork: Boolean = false,
        val running: Boolean = false,
        val granted: Boolean = false,
        val serverVersion: Int? = null,
        val uid: Int? = null,
        val testResult: String? = null,
        val testRunning: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private lateinit var app: Context
    private lateinit var settings: SettingsStore
    private lateinit var scope: CoroutineScope
    private var hadDeath = false

    private val binderReceived = Shizuku.OnBinderReceivedListener {
        AppLog.i("Shizuku", "Kapcsolódva a Shizuku szolgáltatáshoz")
        if (hadDeath) {
            hadDeath = false
            scope.launch { settings.recordRecovery() }
            AppLog.i("Shizuku", "A Shizuku újra fut (visszaállás rögzítve)")
        }
        refresh()
    }

    private val binderDead = Shizuku.OnBinderDeadListener {
        AppLog.i("Shizuku", "A Shizuku leállt")
        hadDeath = true
        scope.launch { settings.recordInterruption() }
        refresh()
    }

    private val permissionResult = Shizuku.OnRequestPermissionResultListener { code, result ->
        if (code == REQUEST_CODE) {
            val ok = result == PackageManager.PERMISSION_GRANTED
            AppLog.i("Shizuku", if (ok) "Engedély megadva" else "Engedély elutasítva")
            refresh()
        }
    }

    fun init(context: Context, settingsStore: SettingsStore, appScope: CoroutineScope) {
        app = context.applicationContext
        settings = settingsStore
        scope = appScope
        Shizuku.addBinderReceivedListenerSticky(binderReceived)
        Shizuku.addBinderDeadListener(binderDead)
        Shizuku.addRequestPermissionResultListener(permissionResult)
        refresh()
    }

    fun refresh() {
        if (!::app.isInitialized) return
        val info = runCatching { app.packageManager.getPackageInfo(PACKAGE, 0) }.getOrNull()
        val running = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val granted = running && runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        val serverVersion = if (running) runCatching { Shizuku.getVersion() }.getOrNull() else null
        val uid = if (running) runCatching { Shizuku.getUid() }.getOrNull() else null
        _state.update {
            it.copy(
                installed = info != null,
                versionName = info?.versionName,
                isFork = info?.versionName?.contains("thedjchi", ignoreCase = true) == true,
                running = running,
                granted = granted,
                serverVersion = serverVersion,
                uid = uid,
            )
        }
        ModuleManager.refresh()
    }

    fun requestPermission() {
        if (!runCatching { Shizuku.pingBinder() }.getOrDefault(false)) {
            AppLog.i("Shizuku", "Engedélykérés sikertelen: a Shizuku nem fut")
            return
        }
        if (Shizuku.isPreV11()) {
            AppLog.i("Shizuku", "Túl régi Shizuku verzió, frissíts")
            return
        }
        AppLog.i("Shizuku", "Engedély kérése…")
        Shizuku.requestPermission(REQUEST_CODE)
    }

    /** Runs `id` through Shizuku to prove privileged commands really work. */
    fun runPrivilegedTest() {
        _state.update { it.copy(testRunning = true) }
        scope.launch {
            val result = withContext(Dispatchers.IO) { execId() }
            AppLog.i("Shizuku", "Teszt: $result")
            _state.update { it.copy(testRunning = false, testResult = result) }
        }
    }

    private fun execId(): String = try {
        when {
            !Shizuku.pingBinder() -> "A Shizuku nem fut."
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> "Nincs engedély."
            else -> {
                // newProcess is not public in API 13; reflection is the documented community workaround.
                val method = Shizuku::class.java.getDeclaredMethod(
                    "newProcess",
                    Array<String>::class.java,
                    Array<String>::class.java,
                    String::class.java,
                )
                method.isAccessible = true
                val process = method.invoke(null, arrayOf("id"), null, null) as Process
                val output = process.inputStream.bufferedReader().readText().trim()
                process.waitFor()
                if (output.isNotEmpty()) "Sikeres: $output" else "Lefutott, de nem adott kimenetet."
            }
        }
    } catch (t: Throwable) {
        "Hiba: ${t.cause?.message ?: t.message ?: t.javaClass.simpleName}"
    }
}
