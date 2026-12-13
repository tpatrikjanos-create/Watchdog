package com.system.remote.ui

import android.app.Activity
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.system.remote.SystemApp
import com.system.remote.core.AppLog
import com.system.remote.server.Auth
import com.system.remote.core.DeviceInfo
import com.system.remote.core.FixAction
import com.system.remote.core.ModuleId
import com.system.remote.core.ModuleManager
import com.system.remote.core.ModuleStatus
import com.system.remote.core.ShizukuController
import com.system.remote.core.ShizukuStats
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------- shared pieces ----------

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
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
private fun InfoRow(label: String, value: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Muted)
        Spacer(Modifier.width(12.dp))
        Text(value, color = color, fontWeight = FontWeight.Medium)
    }
}

private fun statusColor(s: ModuleStatus?): Color = when (s) {
    is ModuleStatus.Working -> Good
    is ModuleStatus.Unavailable -> Warn
    else -> Muted
}

@Composable
private fun FixButtons(activity: Activity, vararg fixes: FixAction?) {
    val list = fixes.filterNotNull()
    if (list.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        list.forEachIndexed { i, f ->
            if (i == 0) Button(onClick = { performFix(activity, f) }) { Text(f.label) }
            else OutlinedButton(onClick = { performFix(activity, f) }) { Text(f.label) }
        }
    }
}

private val dateFormat = SimpleDateFormat("yyyy.MM.dd. HH:mm", Locale.ROOT)
private fun formatTime(t: Long) = if (t == 0L) "még nem volt" else dateFormat.format(Date(t))

private fun yesNo(b: Boolean) = if (b) "Igen" else "Nem"

// ---------- Overview ----------

@Composable
fun OverviewScreen(modifier: Modifier, activity: Activity) {
    val statuses by ModuleManager.statuses.collectAsStateWithLifecycle()
    val shizuku by ShizukuController.state.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = SystemClock.elapsedRealtime()
        }
    }
    val battery = DeviceInfo.batteryPercent(activity)
    val charging = DeviceInfo.isCharging(activity)
    val batteryOk = DeviceInfo.ignoresBatteryOptimizations(activity)

    LazyColumn(
        modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("!", color = Accent, fontSize = 40.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("System", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text("Galaxy S24 távoli nézet", color = Muted)
                }
            }
        }
        item {
            Section("Telefon") {
                InfoRow("Akkumulátor", (battery?.let { "$it%" } ?: "?") + if (charging) " (tölt)" else "")
                InfoRow("Hálózat", DeviceInfo.network(activity))
                InfoRow("Az app fut", DeviceInfo.formatDuration(now - SystemApp.startedAt))
                InfoRow("Utolsó távoli kapcsolat", formatTime(Auth.lastConnection()))
            }
        }
        item {
            Section("Modulok") {
                ModuleId.entries.forEach { id ->
                    val s = statuses[id]
                    InfoRow(id.title, ModuleManager.label(s), statusColor(s))
                }
            }
        }
        item {
            Section("Shizuku és watchdog") {
                InfoRow("Fut", yesNo(shizuku.running), if (shizuku.running) Good else Warn)
                InfoRow(
                    "Watchdogos fork",
                    when {
                        !shizuku.installed -> "Nincs telepítve"
                        shizuku.isFork -> "Igen (verziónév alapján)"
                        else -> "Nem ismerhető fel"
                    },
                )
            }
        }
        item {
            Section("Háttérben futás (Samsung)") {
                InfoRow(
                    "Akku-optimalizálás kikapcsolva",
                    yesNo(batteryOk),
                    if (batteryOk) Good else Warn,
                )
                if (!batteryOk) FixButtons(activity, FixAction.BATTERY)
                Text(
                    "Ezeket kézzel ellenőrizd, az app nem tudja kiolvasni:\n" +
                        "• Beállítások → Akkumulátor → Háttérhasználat korlátai: a System ne legyen az alvó appok között.\n" +
                        "• Beállítások → Eszközkarbantartás → Automatikus optimalizálás → " +
                        "„Újraindítás szükség esetén”: KI. Újraindítás után a PIN-t be kell írni, addig semmi nem fut.",
                    color = Muted,
                    fontSize = 14.sp,
                )
            }
        }
        item { Spacer(Modifier.padding(8.dp)) }
    }
}

// ---------- Modules (settings) ----------

@Composable
fun ModulesScreen(modifier: Modifier, activity: Activity) {
    val enabled by ModuleManager.enabled.collectAsStateWithLifecycle()
    val statuses by ModuleManager.statuses.collectAsStateWithLifecycle()

    LazyColumn(
        modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                "Minden funkciót külön kapcsolhatsz. A kapcsoló alatt látod, hogy ténylegesen működik-e. " +
                    "A távoli funkciókhoz a Távoli kapcsolat modul is kell.",
                color = Muted,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
        items(ModuleId.entries) { id ->
            val s = statuses[id]
            Section(id.title) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(id.description, color = Muted, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = enabled[id] == true,
                        onCheckedChange = { ModuleManager.setEnabled(id, it) },
                    )
                }
                Text(ModuleManager.label(s), color = statusColor(s), fontWeight = FontWeight.Bold)
                when (s) {
                    is ModuleStatus.Working -> Text(s.detail, color = Muted)
                    is ModuleStatus.Unavailable -> {
                        Text(s.reason)
                        FixButtons(activity, s.fix, s.secondFix)
                    }
                    else -> {}
                }
                if (id == ModuleId.DEVICE && enabled[id] == true && !ModuleManager.hasUsageAccess()) {
                    OutlinedButton(onClick = { performFix(activity, FixAction.USAGE_ACCESS) }) {
                        Text("Használati statisztika engedélyezése")
                    }
                }
                if (enabled[id] == true) ModuleOptions(id)
            }
        }
        item { Spacer(Modifier.padding(8.dp)) }
    }
}

// ---------- Shizuku ----------

@Composable
fun ShizukuScreen(modifier: Modifier, activity: Activity) {
    val s by ShizukuController.state.collectAsStateWithLifecycle()
    val app = activity.application as SystemApp
    val stats by app.settings.shizukuStats.collectAsStateWithLifecycle(initialValue = ShizukuStats())
    val log by AppLog.entries.collectAsStateWithLifecycle()

    LazyColumn(
        modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Spacer(Modifier.padding(4.dp)) }
        item {
            Section("Állapot") {
                InfoRow("Telepítve", if (s.installed) (s.versionName ?: "igen") else "Nem", if (s.installed) Good else Warn)
                InfoRow("Watchdogos fork", if (s.isFork) "Igen" else "Nem ismerhető fel")
                InfoRow("Fut", yesNo(s.running), if (s.running) Good else Warn)
                InfoRow("Engedély", if (s.granted) "Megadva" else "Nincs", if (s.granted) Good else Warn)
                InfoRow("Szerver verzió", s.serverVersion?.toString() ?: "–")
                InfoRow("Jogosultság", when (s.uid) { 2000 -> "shell (adb)"; 0 -> "root"; null -> "–"; else -> "uid ${s.uid}" })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!s.installed) Button(onClick = { performFix(activity, FixAction.INSTALL_SHIZUKU) }) { Text("Letöltés") }
                    if (s.installed) OutlinedButton(onClick = { performFix(activity, FixAction.OPEN_SHIZUKU) }) { Text("Shizuku megnyitása") }
                    if (s.running && !s.granted) Button(onClick = { ShizukuController.requestPermission() }) { Text("Engedély kérése") }
                }
            }
        }
        item {
            Section("Emelt jogú teszt") {
                Text("Lefuttatja az „id” parancsot a Shizukun keresztül.", color = Muted)
                Button(
                    onClick = { ShizukuController.runPrivilegedTest() },
                    enabled = s.granted && !s.testRunning,
                ) { Text(if (s.testRunning) "Fut…" else "Teszt indítása") }
                s.testResult?.let { Text(it, fontFamily = FontFamily.Monospace, fontSize = 13.sp) }
            }
        }
        item {
            Section("Leállások és visszaállások") {
                InfoRow("Utolsó leállás", formatTime(stats.lastInterruption))
                InfoRow("Leállások száma", stats.interruptions.toString())
                InfoRow("Visszaállások száma", stats.recoveries.toString())
                InfoRow("Utolsó visszaállás", formatTime(stats.lastRecovery))
                Text(
                    "Az automatikus újraindítást a Shizuku fork végzi (a Shizuku app beállításaiban). " +
                        "A System csak figyeli és rögzíti, mikor állt le és mikor indult újra.",
                    color = Muted,
                    fontSize = 14.sp,
                )
            }
        }
        item {
            Section("Shizuku napló") {
                val lines = log.filter { it.tag == "Shizuku" }.takeLast(30).reversed()
                if (lines.isEmpty()) Text("Még nincs bejegyzés.", color = Muted)
                lines.forEach { Text(it.line, fontFamily = FontFamily.Monospace, fontSize = 12.sp) }
            }
        }
        item { Spacer(Modifier.padding(8.dp)) }
    }
}

// ---------- Log ----------

@Composable
fun LogScreen(modifier: Modifier) {
    val log by AppLog.entries.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                clipboard.setText(AnnotatedString(log.joinToString("\n") { it.line }))
            }) { Text("Másolás") }
            OutlinedButton(onClick = { AppLog.clear() }) { Text("Törlés") }
        }
        if (log.isEmpty()) Text("A napló üres.", color = Muted)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(log.reversed()) {
                Text(it.line, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            }
        }
    }
}
