package com.system.remote.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.system.remote.core.AppLog
import com.system.remote.core.FixAction
import com.system.remote.core.ModuleId
import com.system.remote.core.ModuleManager
import com.system.remote.core.ShizukuController

/** Opens the exact system screen that fixes a missing requirement. */
fun performFix(activity: Activity, fix: FixAction) {
    val pkgUri = Uri.parse("package:${activity.packageName}")
    val intent: Intent? = when (fix) {
        FixAction.INSTALL_SHIZUKU -> Intent(Intent.ACTION_VIEW, Uri.parse(ShizukuController.FORK_RELEASES))
        FixAction.OPEN_SHIZUKU -> activity.packageManager.getLaunchIntentForPackage(ShizukuController.PACKAGE)
        FixAction.REQUEST_SHIZUKU -> {
            ShizukuController.requestPermission()
            null
        }
        FixAction.ALL_FILES -> Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkgUri)
        FixAction.NOTIFICATION_ACCESS -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        FixAction.APP_DETAILS -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)
        FixAction.USAGE_ACCESS -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        FixAction.ENABLE_SHIZUKU_MODULE -> {
            ModuleManager.setEnabled(ModuleId.SHIZUKU, true)
            null
        }
        FixAction.ENABLE_CONNECTION -> {
            ModuleManager.setEnabled(ModuleId.CONNECTION, true)
            null
        }
        FixAction.OPEN_TAILSCALE -> activity.packageManager.getLaunchIntentForPackage("com.tailscale.ipn")
            ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.tailscale.ipn"))
        FixAction.BATTERY -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri)
    }
    if (intent == null) return
    runCatching { activity.startActivity(intent) }
        .onFailure { AppLog.i("UI", "Nem sikerült megnyitni (${fix.name}): ${it.message}") }
}
