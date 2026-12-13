package com.system.remote.server

import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import com.system.remote.SystemApp
import com.system.remote.core.DeviceInfo
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

object DeviceStatus {
    fun json(context: Context): JSONObject {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tempTenths = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val stat = StatFs(Environment.getExternalStorageDirectory().path)
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return JSONObject()
            .put("model", "${Build.MANUFACTURER} ${Build.MODEL}")
            .put("android", Build.VERSION.RELEASE)
            .put("battery", DeviceInfo.batteryPercent(context) ?: -1)
            .put("charging", DeviceInfo.isCharging(context))
            .put("batteryTemp", if (tempTenths == Int.MIN_VALUE) JSONObject.NULL else tempTenths / 10.0)
            .put("network", DeviceInfo.network(context))
            .put("tailscaleIp", DeviceInfo.tailscaleIp() ?: JSONObject.NULL)
            .put("storageTotal", stat.totalBytes)
            .put("storageFree", stat.availableBytes)
            .put("ramTotal", mem.totalMem)
            .put("ramFree", mem.availMem)
            .put("deviceUptime", SystemClock.elapsedRealtime())
            .put("appUptime", SystemClock.elapsedRealtime() - SystemApp.startedAt)
    }

    /** Launchable apps + today's foreground time (when usage access is granted). */
    fun apps(context: Context, usageAllowed: Boolean): JSONArray {
        val pm = context.packageManager
        val usage: Map<String, Long> = if (usageAllowed) {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val start = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
            }.timeInMillis
            runCatching {
                usm.queryAndAggregateUsageStats(start, System.currentTimeMillis())
                    .mapValues { it.value.totalTimeInForeground }
            }.getOrDefault(emptyMap())
        } else emptyMap()
        val arr = JSONArray()
        pm.getInstalledApplications(0)
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { it to pm.getApplicationLabel(it).toString() }
            .sortedBy { it.second.lowercase() }
            .forEach { (info, label) ->
                arr.put(
                    JSONObject()
                        .put("pkg", info.packageName)
                        .put("name", label)
                        .put("system", info.flags and ApplicationInfo.FLAG_SYSTEM != 0)
                        .put("todayMs", usage[info.packageName] ?: JSONObject.NULL),
                )
            }
        return arr
    }
}
