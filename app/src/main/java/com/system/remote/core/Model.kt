package com.system.remote.core

/** Every feature is an independent module with its own persistent ON/OFF switch. */
enum class ModuleId(val title: String, val description: String, val phase: Int) {
    SHIZUKU(
        "Shizuku",
        "Emelt szintű (shell) hozzáférés. Ez kell a képernyő nézéséhez.",
        2,
    ),
    CONNECTION(
        "Távoli kapcsolat",
        "A böngészős nézet Tailscale-en keresztül éri el a telefont.",
        3,
    ),
    FILES(
        "Fájlkezelő",
        "DCIM, Képek, Letöltések és a többi közös mappa távolról.",
        4,
    ),
    NOTIFICATIONS(
        "Értesítések",
        "A kiválasztott appok értesítései megjelennek a böngészőben.",
        4,
    ),
    DEVICE(
        "Eszközállapot",
        "Akku, tárhely, memória, hálózat, futásidő, appok listája.",
        4,
    ),
    SCREEN(
        "Képernyő",
        "A telefon képernyőjének nézése a böngészőből (csak nézés).",
        4,
    ),
}

/** What the user can tap to fix a missing requirement. */
enum class FixAction(val label: String) {
    INSTALL_SHIZUKU("Shizuku letöltése"),
    OPEN_SHIZUKU("Shizuku megnyitása"),
    REQUEST_SHIZUKU("Engedély kérése"),
    ALL_FILES("Engedély megadása"),
    NOTIFICATION_ACCESS("Engedély megadása"),
    APP_DETAILS("App adatlap"),
    USAGE_ACCESS("Engedély megadása"),
    ENABLE_SHIZUKU_MODULE("Shizuku bekapcsolása"),
    BATTERY("Beállítás"),
    ENABLE_CONNECTION("Kapcsolat bekapcsolása"),
    OPEN_TAILSCALE("Tailscale megnyitása"),
}

/**
 * Three visible states, so "switched on" and "actually working" are never confused.
 */
sealed interface ModuleStatus {
    data object Off : ModuleStatus
    data class Working(val detail: String) : ModuleStatus
    data class Unavailable(
        val reason: String,
        val fix: FixAction? = null,
        val secondFix: FixAction? = null,
    ) : ModuleStatus
}

data class ShizukuStats(
    val lastInterruption: Long = 0,
    val interruptions: Int = 0,
    val recoveries: Int = 0,
    val lastRecovery: Long = 0,
)
