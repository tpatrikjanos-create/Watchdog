package com.system.remote.core

import android.content.pm.PackageManager
import rikka.shizuku.Shizuku

/** Runs commands as the shell user through Shizuku. */
object ShizukuShell {
    fun available(): Boolean = runCatching {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    /** Shizuku.newProcess is not public in API 13; reflection is the common workaround. */
    fun newProcess(vararg cmd: String): Process {
        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java,
        )
        method.isAccessible = true
        return method.invoke(null, arrayOf(*cmd), null, null) as Process
    }

    fun sh(script: String): Process = newProcess("sh", "-c", script)

    /** Runs a short command and returns stdout as text. */
    fun run(script: String): String {
        val p = sh(script)
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        return out
    }

    /** Runs a command and returns stdout as raw bytes (e.g. screencap). */
    fun runBytes(script: String): ByteArray {
        val p = sh(script)
        val out = p.inputStream.readBytes()
        p.waitFor()
        return out
    }
}
