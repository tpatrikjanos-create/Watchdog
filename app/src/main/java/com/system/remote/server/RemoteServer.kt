package com.system.remote.server

import android.content.Context
import com.system.remote.core.AppLog
import com.system.remote.core.ModuleId
import com.system.remote.core.ModuleManager
import com.system.remote.core.ModuleStatus
import com.system.remote.core.ShizukuController
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoWSD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Method
import fi.iki.elonen.NanoHTTPD.Response
import fi.iki.elonen.NanoWSD.WebSocket
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException

/**
 * HTTP + WebSocket server on the phone. Only Tailscale addresses (100.64.0.0/10, fd7a:115c:a1e0::/48)
 * and localhost may connect; everything except the login page needs a session token.
 */
class RemoteServer(private val context: Context) : NanoWSD(PORT) {

    companion object {
        const val PORT = 8080

        fun allowedIp(ip: String?): Boolean {
            if (ip == null) return false
            val v = ip.removePrefix("::ffff:")
            if (v == "127.0.0.1" || v == "::1" || v == "0:0:0:0:0:0:0:1") return true
            if (v.lowercase().startsWith("fd7a:115c:a1e0:")) return true
            val parts = v.split(".")
            if (parts.size != 4) return false
            val a = parts[0].toIntOrNull() ?: return false
            val b = parts[1].toIntOrNull() ?: return false
            return a == 100 && b in 64..127
        }
    }

    private val jsonMime = "application/json; charset=utf-8"

    override fun openWebSocket(handshake: IHTTPSession): WebSocket = ScreenSocket(handshake)

    override fun serveHttp(session: IHTTPSession): Response {
        val ip = session.remoteIpAddress
        if (!allowedIp(ip)) {
            return newFixedLengthResponse(Response.Status.FORBIDDEN, "text/plain; charset=utf-8", "Csak Tailscale-en keresztül érhető el.")
        }
        return try {
            route(session, ip)
        } catch (e: FileApi.Denied) {
            fail(Response.Status.FORBIDDEN, e.message ?: "Nem engedélyezett.")
        } catch (e: Exception) {
            AppLog.i("Kapcsolat", "Szerverhiba (${session.uri}): ${e.message}")
            fail(Response.Status.INTERNAL_ERROR, e.message ?: "Hiba")
        }
    }

    private fun route(s: IHTTPSession, ip: String): Response {
        val uri = s.uri
        val method = s.method

        if (method == Method.GET && (uri == "/" || uri == "/index.html")) {
            val html = context.assets.open("viewer.html").readBytes()
            return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", ByteArrayInputStream(html), html.size.toLong())
                .also { it.addHeader("Cache-Control", "no-store") }
        }
        if (uri == "/api/ping") return ok(JSONObject().put("ok", true).put("locked", Auth.isLocked()))
        if (uri == "/api/pair" && method == Method.POST) {
            val body = body(s)
            val token = Auth.pair(body.optString("code"), body.optString("name"), ip)
                ?: return fail(
                    Response.Status.UNAUTHORIZED,
                    if (Auth.isLocked()) "Túl sok hibás próbálkozás, várj 5 percet." else "Hibás kód.",
                )
            return ok(JSONObject().put("token", token))
        }

        val token = s.headers["authorization"]?.removePrefix("Bearer ")?.trim() ?: param(s, "t")
        val session = Auth.validate(token, ip)
            ?: return fail(Response.Status.UNAUTHORIZED, "Jelentkezz be újra.")

        return when {
            uri == "/api/status" -> ok(statusJson())
            uri == "/api/log" -> ok(JSONObject().put("lines", JSONArray(AppLog.entries.value.takeLast(300).map { it.line })))

            uri == "/api/modules" && method == Method.POST -> {
                val b = body(s)
                val id = ModuleId.valueOf(b.getString("id"))
                if (id == ModuleId.CONNECTION) return fail(Response.Status.FORBIDDEN, "A kapcsolatot csak a telefonon lehet kikapcsolni.")
                ModuleManager.setEnabled(id, b.getBoolean("enabled"))
                ok(JSONObject().put("ok", true))
            }

            uri == "/api/settings" && method == Method.POST -> {
                applySettings(body(s))
                ok(settingsJson())
            }
            uri == "/api/settings" -> ok(settingsJson())

            uri == "/api/sessions" -> {
                val arr = JSONArray()
                Auth.list().forEach {
                    arr.put(
                        JSONObject().put("id", it.id).put("name", it.name).put("ip", it.ip)
                            .put("created", it.created).put("lastSeen", it.lastSeen)
                            .put("current", it.id == session.id),
                    )
                }
                ok(JSONObject().put("sessions", arr).put("history", JSONArray(Auth.history().reversed())))
            }
            uri == "/api/sessions/revoke" && method == Method.POST -> {
                Auth.revoke(body(s).getString("id"))
                ok(JSONObject().put("ok", true))
            }
            uri == "/api/logout" && method == Method.POST -> {
                Auth.revoke(session.id)
                ok(JSONObject().put("ok", true))
            }

            uri.startsWith("/api/files") -> files(s, uri, method)

            uri == "/api/notifications" -> {
                need(ModuleId.NOTIFICATIONS)?.let { return it }
                ok(JSONObject().put("items", NotificationStore.list()))
            }
            uri == "/api/notifications/clear" && method == Method.POST -> {
                NotificationStore.clear()
                ok(JSONObject().put("ok", true))
            }

            uri == "/api/apps" -> {
                need(ModuleId.DEVICE)?.let { return it }
                ok(JSONObject().put("apps", DeviceStatus.apps(context, ModuleManager.hasUsageAccess())))
            }

            uri == "/api/screen/snapshot" -> {
                need(ModuleId.SCREEN)?.let { return it }
                val png = ScreenStreamer.snapshotPng()
                if (png.isEmpty()) return fail(Response.Status.INTERNAL_ERROR, "A screencap nem adott képet.")
                newFixedLengthResponse(Response.Status.OK, "image/png", ByteArrayInputStream(png), png.size.toLong())
                    .also { it.addHeader("Cache-Control", "no-store") }
            }
            uri == "/api/screen/wake" && method == Method.POST -> {
                need(ModuleId.SCREEN)?.let { return it }
                ScreenStreamer.wake()
                ok(JSONObject().put("ok", true))
            }

            else -> fail(Response.Status.NOT_FOUND, "Nincs ilyen: $uri")
        }
    }

    private fun files(s: IHTTPSession, uri: String, method: Method): Response {
        need(ModuleId.FILES)?.let { return it }
        fun perm(key: String) {
            if (!FilePerms.allowed(key)) {
                throw FileApi.Denied("Ez a művelet ki van kapcsolva: ${FilePerms.ALL.first { it.first == key }.second}.")
            }
        }
        return when {
            uri == "/api/files" -> {
                perm("browse")
                ok(FileApi.list(param(s, "path")))
            }
            uri == "/api/files/thumb" -> {
                perm("browse")
                val jpg = FileApi.thumbnail(param(s, "path"))
                newFixedLengthResponse(Response.Status.OK, "image/jpeg", ByteArrayInputStream(jpg), jpg.size.toLong())
                    .also { it.addHeader("Cache-Control", "max-age=3600") }
            }
            uri == "/api/files/download" -> {
                perm("download")
                val f = FileApi.resolve(param(s, "path"))
                if (!f.isFile) throw FileApi.Denied("Nem fájl.")
                val inline = param(s, "inline") == "1"
                newFixedLengthResponse(Response.Status.OK, FileApi.mime(f), FileInputStream(f), f.length()).also {
                    val disp = if (inline) "inline" else "attachment"
                    it.addHeader("Content-Disposition", "$disp; filename*=UTF-8''${java.net.URLEncoder.encode(f.name, "UTF-8").replace("+", "%20")}")
                }
            }
            uri == "/api/files/upload" && method == Method.PUT -> {
                perm("upload")
                val target = FileApi.uploadTarget(param(s, "dir"), param(s, "name"))
                if (target.exists()) throw FileApi.Denied("Már van ilyen nevű fájl.")
                val tmp = HashMap<String, String>()
                s.parseBody(tmp)
                val tmpPath = tmp["content"] ?: throw FileApi.Denied("Üres feltöltés.")
                File(tmpPath).copyTo(target)
                AppLog.i("Fájlok", "Feltöltve: ${FileApi.rel(target)}")
                ok(JSONObject().put("ok", true))
            }
            uri == "/api/files/op" && method == Method.POST -> {
                val b = body(s)
                val op = b.getString("op")
                perm(op)
                FileApi.op(b, allowDelete = FilePerms.allowed("delete"))
                AppLog.i("Fájlok", "$op: ${b.optString("path")}")
                ok(JSONObject().put("ok", true))
            }
            else -> fail(Response.Status.NOT_FOUND, "Nincs ilyen: $uri")
        }
    }

    // ---------- JSON helpers ----------

    private fun statusJson(): JSONObject {
        val modules = JSONArray()
        val enabled = ModuleManager.enabled.value
        ModuleId.entries.forEach { id ->
            val st = ModuleManager.statuses.value[id]
            modules.put(
                JSONObject()
                    .put("id", id.name).put("title", id.title).put("description", id.description)
                    .put("enabled", enabled[id] == true)
                    .put("state", when (st) { is ModuleStatus.Working -> "working"; is ModuleStatus.Unavailable -> "unavailable"; else -> "off" })
                    .put("detail", when (st) { is ModuleStatus.Working -> st.detail; is ModuleStatus.Unavailable -> st.reason; else -> "" }),
            )
        }
        val sh = ShizukuController.state.value
        return JSONObject()
            .put("device", DeviceStatus.json(context))
            .put("modules", modules)
            .put("shizuku", JSONObject().put("installed", sh.installed).put("running", sh.running)
                .put("granted", sh.granted).put("fork", sh.isFork).put("version", sh.versionName ?: JSONObject.NULL))
            .put("viewers", ScreenStreamer.viewers)
            .put("notificationCount", NotificationStore.count.value)
    }

    private fun settingsJson(): JSONObject {
        val files = JSONObject()
        FilePerms.ALL.forEach { (k, _) -> files.put(k, FilePerms.allowed(k)) }
        return JSONObject()
            .put("screen", JSONObject().put("maxSize", ScreenStreamer.maxSize).put("maxFps", ScreenStreamer.maxFps).put("bitrate", ScreenStreamer.bitrateMbps))
            .put("notifications", NotificationStore.configJson())
            .put("files", files)
            .put("sessionTimeoutDays", Auth.timeoutDays)
    }

    private fun applySettings(b: JSONObject) {
        b.optJSONObject("screen")?.let {
            if (it.has("maxSize")) ScreenStreamer.maxSize = it.getInt("maxSize").coerceIn(480, 2340)
            if (it.has("maxFps")) ScreenStreamer.maxFps = it.getInt("maxFps").coerceIn(5, 60)
            if (it.has("bitrate")) ScreenStreamer.bitrateMbps = it.getInt("bitrate").coerceIn(1, 16)
        }
        b.optJSONObject("notifications")?.let {
            if (it.has("previews")) NotificationStore.previews = it.getBoolean("previews")
            if (it.has("history")) NotificationStore.historyEnabled = it.getBoolean("history")
            if (it.has("retentionDays")) NotificationStore.retentionDays = it.getInt("retentionDays").coerceIn(1, 90)
            it.optJSONArray("allowed")?.let { arr ->
                NotificationStore.allowed = (0 until arr.length()).map { i -> arr.getString(i) }.toSet()
            }
        }
        b.optJSONObject("files")?.let { f ->
            FilePerms.ALL.forEach { (k, _) -> if (f.has(k)) FilePerms.set(k, f.getBoolean(k)) }
        }
        if (b.has("sessionTimeoutDays")) Auth.setTimeoutDays(b.getInt("sessionTimeoutDays").coerceIn(1, 365))
        AppLog.i("Beállítás", "Beállítások módosítva a böngészőből")
    }

    private fun need(id: ModuleId): Response? {
        val st = ModuleManager.statuses.value[id]
        return when (st) {
            is ModuleStatus.Working -> null
            is ModuleStatus.Unavailable -> fail(Response.Status.FORBIDDEN, "${id.title}: ${st.reason}")
            else -> fail(Response.Status.FORBIDDEN, "${id.title}: a modul ki van kapcsolva.")
        }
    }

    private fun param(s: IHTTPSession, name: String): String? = s.parameters[name]?.firstOrNull()

    private fun body(s: IHTTPSession): JSONObject {
        val files = HashMap<String, String>()
        s.parseBody(files)
        return JSONObject(files["postData"] ?: "{}")
    }

    private fun ok(o: JSONObject): Response =
        newFixedLengthResponse(Response.Status.OK, jsonMime, o.toString()).also { it.addHeader("Cache-Control", "no-store") }

    private fun fail(status: Response.Status, msg: String): Response =
        newFixedLengthResponse(status, jsonMime, JSONObject().put("error", msg).toString())

    // ---------- screen WebSocket ----------

    private inner class ScreenSocket(handshake: IHTTPSession) : WebSocket(handshake), ScreenStreamer.Sink {
        private val ip: String? = handshake.remoteIpAddress
        private val token: String? = handshake.parameters["t"]?.firstOrNull()
        @Volatile private var subscribed = false

        override fun onOpen() {
            if (!allowedIp(ip) || Auth.validate(token, ip ?: "") == null) {
                runCatching { send("""{"type":"end","reason":"Jelentkezz be újra."}""") }
                close(NanoWSD.WebSocketFrame.CloseCode.PolicyViolation, "auth", false)
                return
            }
            val st = ModuleManager.statuses.value[ModuleId.SCREEN]
            if (st !is ModuleStatus.Working) {
                val reason = (st as? ModuleStatus.Unavailable)?.reason ?: "A képernyő modul ki van kapcsolva."
                runCatching { send(JSONObject().put("type", "end").put("reason", reason).toString()) }
                close(NanoWSD.WebSocketFrame.CloseCode.NormalClosure, "off", false)
                return
            }
            subscribed = true
            AppLog.i("Képernyő", "Néző csatlakozott ($ip)")
            ScreenStreamer.subscribe(this)
        }

        override fun onClose(code: NanoWSD.WebSocketFrame.CloseCode?, reason: String?, initiatedByRemote: Boolean) {
            leave()
        }

        override fun onMessage(message: NanoWSD.WebSocketFrame?) {
            // Browser sends a keep-alive text every few seconds; nothing else to do.
        }

        override fun onPong(pong: NanoWSD.WebSocketFrame?) {}

        override fun onException(exception: IOException?) {
            leave()
        }

        private fun leave() {
            if (subscribed) {
                subscribed = false
                ScreenStreamer.unsubscribe(this)
                AppLog.i("Képernyő", "Néző lecsatlakozott")
            }
        }

        @Synchronized
        override fun onMeta(json: String) {
            send(json)
        }

        @Synchronized
        override fun onPacket(frame: ByteArray) {
            send(frame)
        }

        override fun onEnd(reason: String) {
            subscribed = false
            runCatching {
                synchronized(this) { send(JSONObject().put("type", "end").put("reason", reason).toString()) }
                close(NanoWSD.WebSocketFrame.CloseCode.NormalClosure, "end", false)
            }
        }
    }
}
