@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.system.remote.ui

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.system.remote.core.DeviceInfo
import com.system.remote.core.FixAction
import com.system.remote.core.ModuleId
import com.system.remote.core.ModuleManager
import com.system.remote.server.Auth
import com.system.remote.server.RemoteServer
import com.system.remote.server.RemoteService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun Panel(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            content()
        }
    }
}

@Composable
fun ConnectionScreen(modifier: Modifier, activity: Activity) {
    val enabled by ModuleManager.enabled.collectAsStateWithLifecycle()
    val running by RemoteService.running.collectAsStateWithLifecycle()
    val code by Auth.code.collectAsStateWithLifecycle()
    val version by Auth.version.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val ip = DeviceInfo.tailscaleIp()
    val url = ip?.let { "http://$it:${RemoteServer.PORT}" }
    val fmt = remember { SimpleDateFormat("MM.dd. HH:mm", Locale.ROOT) }
    var timeout by remember { mutableIntStateOf(Auth.timeoutDays) }
    val sessions = remember(version) { Auth.list() }
    val history = remember(version) { Auth.history().reversed().take(20) }

    LazyColumn(
        modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Spacer(Modifier.padding(4.dp)) }
        item {
            Panel("Szerver") {
                if (enabled[ModuleId.CONNECTION] != true) {
                    Text("A Távoli kapcsolat modul ki van kapcsolva.", color = Warn)
                    Button(onClick = { performFix(activity, FixAction.ENABLE_CONNECTION) }) { Text("Bekapcsolás") }
                } else {
                    Text(if (running) "Fut" else "Nem fut", color = if (running) Good else Warn, fontWeight = FontWeight.Bold)
                    if (url != null) {
                        Text("Ezt nyisd meg a munkahelyi gépen:", color = Muted)
                        Text(url, fontFamily = FontFamily.Monospace, fontSize = 18.sp, color = Accent)
                        OutlinedButton(onClick = { clipboard.setText(AnnotatedString(url)) }) { Text("Cím másolása") }
                    } else {
                        Text("Nem látok Tailscale címet. Kapcsold be a Tailscale appot ezen a telefonon.", color = Warn)
                        Button(onClick = { performFix(activity, FixAction.OPEN_TAILSCALE) }) { Text("Tailscale megnyitása") }
                    }
                }
            }
        }
        item {
            Panel("Párosító kód") {
                Text("Az első belépéskor ezt kéri a böngésző. Egyszer használható.", color = Muted)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(code.chunked(3).joinToString(" "), fontSize = 38.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Monospace)
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(onClick = { Auth.newCode() }) { Text("Új kód") }
                }
            }
        }
        item {
            Panel("Chrome beállítás (egyszer, a munkahelyi gépen)") {
                Text(
                    "Az élő képhez a Chrome-nak biztonságosnak kell tekintenie a címet:\n" +
                        "1. Írd a címsorba: chrome://flags/#unsafely-treat-insecure-origin-as-secure\n" +
                        "2. A mezőbe írd be: ${url ?: "http://<telefon-tailscale-címe>:8080"}\n" +
                        "3. Állítsd Enabled-re, majd Relaunch.\n" +
                        "Ha a céges gépen ez tiltva van, a nézet magától gyorskép módra vált.",
                    color = Muted,
                    fontSize = 14.sp,
                )
            }
        }
        item {
            Panel("Bejelentkezett eszközök") {
                if (sessions.isEmpty()) Text("Még nincs párosított eszköz.", color = Muted)
                sessions.forEach { s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.name, fontWeight = FontWeight.Medium)
                            Text("${s.ip} · utoljára ${fmt.format(Date(s.lastSeen))}", color = Muted, fontSize = 13.sp)
                        }
                        OutlinedButton(onClick = { Auth.revoke(s.id) }) { Text("Kiléptetés") }
                    }
                }
                if (sessions.isNotEmpty()) {
                    Button(onClick = { Auth.revokeAll() }) { Text("Mindenki kiléptetése") }
                }
                Text("Munkamenet lejárata (használat nélkül):", color = Muted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 7, 30, 90).forEach { d ->
                        FilterChip(
                            selected = timeout == d,
                            onClick = { timeout = d; Auth.setTimeoutDays(d) },
                            label = { Text("$d nap") },
                        )
                    }
                }
            }
        }
        item {
            Panel("Kapcsolati előzmények") {
                if (history.isEmpty()) Text("Még üres.", color = Muted)
                history.forEach { Text(it, fontFamily = FontFamily.Monospace, fontSize = 12.sp) }
            }
        }
        item { Spacer(Modifier.padding(8.dp)) }
    }
}
