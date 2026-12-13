package com.system.remote.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.system.remote.core.ShizukuController
import kotlinx.coroutines.delay
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build

val Accent = Color(0xFFFFB020)
val Good = Color(0xFF4ADE80)
val Warn = Color(0xFFFBBF24)
val Muted = Color(0xFF8A8F98)

private val SystemColors = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF1A1300),
    background = Color(0xFF0E0F13),
    surface = Color(0xFF0E0F13),
    surfaceVariant = Color(0xFF1A1C22),
    onSurface = Color(0xFFE8EAED),
    onSurfaceVariant = Color(0xFFB4B8C0),
)

private enum class Tab(val label: String, val icon: ImageVector) {
    OVERVIEW("Áttekintés", Icons.Filled.Home),
    MODULES("Modulok", Icons.Filled.Settings),
    CONNECTION("Kapcsolat", Icons.Filled.Share),
    SHIZUKU("Shizuku", Icons.Filled.Build),
    LOG("Napló", Icons.Filled.Info),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            // Needed so the "server running" notification is visible.
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        setContent {
            MaterialTheme(colorScheme = SystemColors) {
                var tab by rememberSaveable { mutableIntStateOf(0) }
                LaunchedEffect(Unit) {
                    // Tailscale, permissions and the server can change at any time.
                    while (true) {
                        ShizukuController.refresh()
                        delay(5000)
                    }
                }
                Scaffold(
                    containerColor = SystemColors.background,
                    bottomBar = {
                        NavigationBar(containerColor = SystemColors.surfaceVariant) {
                            Tab.entries.forEachIndexed { i, t ->
                                NavigationBarItem(
                                    selected = tab == i,
                                    onClick = { tab = i },
                                    icon = { Icon(t.icon, contentDescription = t.label) },
                                    label = { Text(t.label) },
                                )
                            }
                        }
                    },
                ) { padding ->
                    val m = Modifier.padding(padding)
                    when (Tab.entries[tab]) {
                        Tab.OVERVIEW -> OverviewScreen(m, this@MainActivity)
                        Tab.MODULES -> ModulesScreen(m, this@MainActivity)
                        Tab.CONNECTION -> ConnectionScreen(m, this@MainActivity)
                        Tab.SHIZUKU -> ShizukuScreen(m, this@MainActivity)
                        Tab.LOG -> LogScreen(m)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Permissions may have changed in system settings while we were away.
        ShizukuController.refresh()
    }
}
