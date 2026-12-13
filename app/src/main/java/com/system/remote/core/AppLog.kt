package com.system.remote.core

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Diagnostics log: kept in memory for the UI and appended to a file so it survives restarts. */
object AppLog {
    data class Entry(val line: String, val tag: String)

    private const val MAX_ENTRIES = 500
    private const val MAX_FILE_BYTES = 512 * 1024L

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries

    private var file: File? = null
    private val timeFormat = SimpleDateFormat("MM-dd HH:mm:ss", Locale.ROOT)

    fun init(context: Context) {
        val f = File(context.filesDir, "system-log.txt")
        if (f.exists() && f.length() > MAX_FILE_BYTES) f.delete()
        file = f
        val previous = runCatching { f.readLines() }.getOrDefault(emptyList())
            .takeLast(200)
            .map { Entry(it, tagOf(it)) }
        _entries.value = previous
    }

    fun i(tag: String, message: String) {
        val line = "${timeFormat.format(Date())} [$tag] $message"
        _entries.update { (it + Entry(line, tag)).takeLast(MAX_ENTRIES) }
        Log.i("System/$tag", message)
        runCatching { file?.appendText(line + "\n") }
    }

    fun clear() {
        _entries.value = emptyList()
        runCatching { file?.writeText("") }
    }

    private fun tagOf(line: String): String =
        line.substringAfter("[", "").substringBefore("]", "")
}
