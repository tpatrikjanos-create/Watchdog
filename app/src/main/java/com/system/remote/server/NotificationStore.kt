package com.system.remote.server

import android.app.Notification
import android.content.Context
import android.service.notification.StatusBarNotification
import com.system.remote.core.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Only what Android hands to the NotificationListenerService. Nothing is read from other apps' data. */
object NotificationStore {
    const val INSTAGRAM = "com.instagram.android"
    const val MESSENGER = "com.facebook.orca"

    data class Item(
        val key: String,
        val pkg: String,
        val app: String,
        val title: String,
        val text: String,
        val time: Long,
    )

    private lateinit var appContext: Context
    private lateinit var file: File
    private val items = ArrayDeque<Item>()

    private val _count = MutableStateFlow(0)
    val count: StateFlow<Int> = _count

    private val prefs get() = appContext.getSharedPreferences("notifications", Context.MODE_PRIVATE)

    var previews: Boolean
        get() = prefs.getBoolean("previews", true)
        set(v) = prefs.edit().putBoolean("previews", v).apply()

    var historyEnabled: Boolean
        get() = prefs.getBoolean("history", true)
        set(v) {
            prefs.edit().putBoolean("history", v).apply()
            if (!v) clear()
        }

    var retentionDays: Int
        get() = prefs.getInt("retention", 7)
        set(v) {
            prefs.edit().putInt("retention", v).apply()
            prune()
        }

    var allowed: Set<String>
        get() = prefs.getStringSet("allowed", setOf(INSTAGRAM, MESSENGER))!!.toSet()
        set(v) = prefs.edit().putStringSet("allowed", v).apply()

    fun init(context: Context) {
        appContext = context.applicationContext
        file = File(appContext.filesDir, "notifications.json")
        runCatching {
            val arr = JSONArray(file.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                items += Item(
                    o.getString("key"), o.getString("pkg"), o.getString("app"),
                    o.getString("title"), o.getString("text"), o.getLong("time"),
                )
            }
        }
        prune()
    }

    @Synchronized
    fun onPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in allowed) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = n.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        val appName = runCatching {
            val pm = appContext.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault(sbn.packageName)
        // Same notification updated (e.g. new message in a thread): replace the old copy.
        items.removeAll { it.key == sbn.key && it.text == text }
        items.addFirst(Item(sbn.key, sbn.packageName, appName, title, text, sbn.postTime))
        while (items.size > 1000) items.removeLast()
        save()
    }

    @Synchronized
    fun list(): JSONArray {
        prune()
        val arr = JSONArray()
        val showText = previews
        items.forEach {
            arr.put(
                JSONObject()
                    .put("app", it.app).put("pkg", it.pkg).put("time", it.time)
                    .put("title", if (showText) it.title else it.app)
                    .put("text", if (showText) it.text else "Új értesítés (az előnézet ki van kapcsolva)"),
            )
        }
        return arr
    }

    @Synchronized
    fun clear() {
        items.clear()
        save()
        AppLog.i("Értesítések", "Előzmények törölve")
    }

    @Synchronized
    private fun prune() {
        val limit = System.currentTimeMillis() - retentionDays * 86_400_000L
        items.removeAll { it.time < limit }
        _count.value = items.size
    }

    private fun save() {
        _count.value = items.size
        if (!historyEnabled) {
            // Keep only the last 50 in memory, nothing on disk.
            while (items.size > 50) items.removeLast()
            runCatching { file.delete() }
            return
        }
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject().put("key", it.key).put("pkg", it.pkg).put("app", it.app)
                    .put("title", it.title).put("text", it.text).put("time", it.time),
            )
        }
        runCatching { file.writeText(arr.toString()) }
    }

    fun configJson(): JSONObject = JSONObject()
        .put("previews", previews)
        .put("history", historyEnabled)
        .put("retentionDays", retentionDays)
        .put("allowed", JSONArray(allowed.toList()))
}
