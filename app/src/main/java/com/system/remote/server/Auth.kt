package com.system.remote.server

import android.content.Context
import com.system.remote.core.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pairing code shown on the phone -> long random session token for the browser.
 * Only SHA-256 hashes of tokens are stored. 5 wrong codes lock pairing for 5 minutes.
 */
object Auth {
    data class Session(
        val id: String,
        val hash: String,
        val name: String,
        val created: Long,
        var lastSeen: Long,
        var ip: String,
    )

    private val random = SecureRandom()
    private lateinit var file: File
    private lateinit var historyFile: File
    private val sessions = mutableListOf<Session>()
    private val history = mutableListOf<String>()
    private var failures = 0
    private var lockedUntil = 0L
    private var lastSave = 0L
    private val timeFormat = SimpleDateFormat("yyyy.MM.dd. HH:mm", Locale.ROOT)

    private val _code = MutableStateFlow("------")
    val code: StateFlow<String> = _code

    /** Bumped on every change so the UI can redraw. */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    var timeoutDays: Int = 30
        private set

    fun init(context: Context) {
        file = File(context.filesDir, "sessions.json")
        historyFile = File(context.filesDir, "connection-history.json")
        runCatching {
            val root = JSONObject(file.readText())
            timeoutDays = root.optInt("timeoutDays", 30)
            val arr = root.getJSONArray("sessions")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                sessions += Session(
                    o.getString("id"), o.getString("hash"), o.getString("name"),
                    o.getLong("created"), o.getLong("lastSeen"), o.optString("ip"),
                )
            }
        }
        runCatching {
            val arr = JSONArray(historyFile.readText())
            for (i in 0 until arr.length()) history += arr.getString(i)
        }
        newCode()
    }

    fun newCode() {
        _code.value = (0 until 6).map { random.nextInt(10) }.joinToString("")
    }

    @Synchronized
    fun pair(code: String, name: String, ip: String): String? {
        val now = System.currentTimeMillis()
        if (now < lockedUntil) {
            addHistory("Párosítás tiltva (zárolás), $ip")
            return null
        }
        if (code.trim() != _code.value) {
            failures++
            addHistory("Hibás párosító kód, $ip")
            if (failures >= 5) {
                failures = 0
                lockedUntil = now + 5 * 60_000
                AppLog.i("Kapcsolat", "5 hibás kód: a párosítás 5 percre zárolva")
            }
            return null
        }
        failures = 0
        val token = hex(32)
        sessions += Session(hex(6), sha256(token), name.take(60).ifBlank { "Böngésző" }, now, now, ip)
        save()
        newCode()
        addHistory("Új eszköz párosítva: ${name.take(40)}, $ip")
        AppLog.i("Kapcsolat", "Új eszköz párosítva ($ip)")
        return token
    }

    fun isLocked() = System.currentTimeMillis() < lockedUntil

    @Synchronized
    fun validate(token: String?, ip: String): Session? {
        if (token.isNullOrBlank()) return null
        pruneExpired()
        val h = sha256(token)
        val s = sessions.firstOrNull { it.hash == h } ?: return null
        val now = System.currentTimeMillis()
        if (s.ip != ip) addHistory("Kapcsolódás: ${s.name}, $ip")
        s.lastSeen = now
        s.ip = ip
        if (now - lastSave > 60_000) save()
        return s
    }

    @Synchronized
    fun revoke(id: String) {
        val removed = sessions.removeAll { it.id == id }
        if (removed) {
            addHistory("Munkamenet visszavonva ($id)")
            AppLog.i("Kapcsolat", "Munkamenet visszavonva")
            save()
        }
    }

    @Synchronized
    fun revokeAll() {
        sessions.clear()
        addHistory("Minden munkamenet visszavonva")
        AppLog.i("Kapcsolat", "Minden munkamenet visszavonva")
        save()
    }

    @Synchronized
    fun setTimeoutDays(days: Int) {
        timeoutDays = days
        save()
    }

    @Synchronized
    fun list(): List<Session> = sessions.map { it.copy() }

    @Synchronized
    fun history(): List<String> = history.toList()

    @Synchronized
    fun lastConnection(): Long = sessions.maxOfOrNull { it.lastSeen } ?: 0

    private fun pruneExpired() {
        val limit = System.currentTimeMillis() - timeoutDays * 86_400_000L
        if (sessions.removeAll { it.lastSeen < limit }) {
            addHistory("Lejárt munkamenet törölve")
            save()
        }
    }

    private fun addHistory(text: String) {
        history += "${timeFormat.format(Date())}  $text"
        while (history.size > 50) history.removeAt(0)
        runCatching { historyFile.writeText(JSONArray(history).toString()) }
        _version.value++
    }

    private fun save() {
        lastSave = System.currentTimeMillis()
        val arr = JSONArray()
        sessions.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id).put("hash", it.hash).put("name", it.name)
                    .put("created", it.created).put("lastSeen", it.lastSeen).put("ip", it.ip),
            )
        }
        runCatching {
            file.writeText(JSONObject().put("timeoutDays", timeoutDays).put("sessions", arr).toString())
        }
        _version.value++
    }

    private fun hex(bytes: Int): String {
        val b = ByteArray(bytes)
        random.nextBytes(b)
        return b.joinToString("") { "%02x".format(it) }
    }

    private fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
