package com.system.remote.server

import android.content.Context

/** Individual switches inside the File manager module. */
object FilePerms {
    val ALL = listOf(
        "browse" to "Böngészés",
        "download" to "Letöltés",
        "upload" to "Feltöltés",
        "delete" to "Törlés",
        "rename" to "Átnevezés",
        "copy" to "Másolás",
        "move" to "Áthelyezés",
        "mkdir" to "Mappa létrehozása",
    )
    private val defaultsOff = setOf("delete")
    private lateinit var appContext: Context

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private val prefs get() = appContext.getSharedPreferences("files", Context.MODE_PRIVATE)

    fun allowed(key: String): Boolean = prefs.getBoolean(key, key !in defaultsOff)

    fun set(key: String, value: Boolean) = prefs.edit().putBoolean(key, value).apply()
}
