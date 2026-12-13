package com.system.remote.core

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

/** Persistent settings. DataStore lives in the app's private storage, so it survives restarts and reboots. */
class SettingsStore(private val context: Context) {

    private fun moduleKey(id: ModuleId) = booleanPreferencesKey("module_${id.name}")

    private val lastInterruptKey = longPreferencesKey("shizuku_last_interrupt")
    private val interruptsKey = intPreferencesKey("shizuku_interrupts")
    private val recoveriesKey = intPreferencesKey("shizuku_recoveries")
    private val lastRecoveryKey = longPreferencesKey("shizuku_last_recovery")

    val enabled: Flow<Map<ModuleId, Boolean>> = context.dataStore.data.map { prefs ->
        ModuleId.entries.associateWith { prefs[moduleKey(it)] ?: false }
    }

    suspend fun setEnabled(id: ModuleId, value: Boolean) {
        context.dataStore.edit { it[moduleKey(id)] = value }
    }

    val shizukuStats: Flow<ShizukuStats> = context.dataStore.data.map { p ->
        ShizukuStats(
            lastInterruption = p[lastInterruptKey] ?: 0,
            interruptions = p[interruptsKey] ?: 0,
            recoveries = p[recoveriesKey] ?: 0,
            lastRecovery = p[lastRecoveryKey] ?: 0,
        )
    }

    suspend fun recordInterruption() {
        context.dataStore.edit {
            it[lastInterruptKey] = System.currentTimeMillis()
            it[interruptsKey] = (it[interruptsKey] ?: 0) + 1
        }
    }

    suspend fun recordRecovery() {
        context.dataStore.edit {
            it[lastRecoveryKey] = System.currentTimeMillis()
            it[recoveriesKey] = (it[recoveriesKey] ?: 0) + 1
        }
    }
}
