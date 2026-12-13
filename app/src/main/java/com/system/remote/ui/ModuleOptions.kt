@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.system.remote.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.system.remote.core.ModuleId
import com.system.remote.server.FilePerms
import com.system.remote.server.NotificationStore
import com.system.remote.server.ScreenStreamer

/** Extra settings shown under a module's main switch. */
@Composable
fun ModuleOptions(id: ModuleId) {
    when (id) {
        ModuleId.NOTIFICATIONS -> NotificationOptions()
        ModuleId.FILES -> FileOptions()
        ModuleId.SCREEN -> ScreenOptions()
        else -> {}
    }
}

@Composable
private fun SubSwitch(label: String, initial: Boolean, onChange: (Boolean) -> Unit) {
    var v by remember { mutableStateOf(initial) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = v, onCheckedChange = { v = it; onChange(it) })
    }
}

@Composable
private fun Chips(label: String, options: List<Pair<Int, String>>, initial: Int, onPick: (Int) -> Unit) {
    var sel by remember { mutableIntStateOf(initial) }
    Text(label, color = Muted, fontSize = 14.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (value, text) ->
            FilterChip(selected = sel == value, onClick = { sel = value; onPick(value) }, label = { Text(text) })
        }
    }
}

@Composable
private fun OptionsHeader() {
    Text("Részletek", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Muted)
}

@Composable
private fun NotificationOptions() {
    val count by NotificationStore.count.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OptionsHeader()
        SubSwitch("Instagram", NotificationStore.INSTAGRAM in NotificationStore.allowed) {
            NotificationStore.allowed = toggle(NotificationStore.allowed, NotificationStore.INSTAGRAM, it)
        }
        SubSwitch("Messenger", NotificationStore.MESSENGER in NotificationStore.allowed) {
            NotificationStore.allowed = toggle(NotificationStore.allowed, NotificationStore.MESSENGER, it)
        }
        Text("További appokat a böngészőben, az Értesítések fülön választhatsz.", color = Muted, fontSize = 13.sp)
        SubSwitch("Üzenet-előnézet", NotificationStore.previews) { NotificationStore.previews = it }
        SubSwitch("Előzmények mentése", NotificationStore.historyEnabled) { NotificationStore.historyEnabled = it }
        Chips("Megőrzés", listOf(1 to "1 nap", 7 to "7 nap", 30 to "30 nap"), NotificationStore.retentionDays) {
            NotificationStore.retentionDays = it
        }
        OutlinedButton(onClick = { NotificationStore.clear() }) { Text("Előzmények törlése ($count)") }
    }
}

private fun toggle(set: Set<String>, pkg: String, on: Boolean) = if (on) set + pkg else set - pkg

@Composable
private fun FileOptions() {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        OptionsHeader()
        FilePerms.ALL.forEach { (key, label) ->
            SubSwitch(label, FilePerms.allowed(key)) { FilePerms.set(key, it) }
        }
    }
}

@Composable
private fun ScreenOptions() {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OptionsHeader()
        Chips("Felbontás (hosszabbik oldal)", listOf(720 to "720", 1280 to "1280", 1920 to "1920"), ScreenStreamer.maxSize) {
            ScreenStreamer.maxSize = it
        }
        Chips("Képkocka / mp", listOf(15 to "15", 30 to "30", 60 to "60"), ScreenStreamer.maxFps) {
            ScreenStreamer.maxFps = it
        }
        Chips("Minőség (Mbit/s)", listOf(2 to "2", 4 to "4", 8 to "8"), ScreenStreamer.bitrateMbps) {
            ScreenStreamer.bitrateMbps = it
        }
        Text(
            "A közvetítés csak akkor fut, amikor valaki nézi. A MediaProjection tartalék nincs beépítve, " +
                "mert minden indításhoz érintés kellene a telefonon.",
            color = Muted,
            fontSize = 13.sp,
        )
    }
}
