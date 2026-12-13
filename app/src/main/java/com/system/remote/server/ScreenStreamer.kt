package com.system.remote.server

import android.content.Context
import com.system.remote.BuildConfig
import com.system.remote.core.AppLog
import com.system.remote.core.ShizukuShell
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.security.SecureRandom
import java.util.concurrent.CopyOnWriteArraySet

/**
 * View-only screen stream: scrcpy-server runs as the shell user through Shizuku (no MediaProjection
 * consent needed), a relay process (also shell) forwards its video socket to us over a pipe,
 * and we fan the H.264 packets out to every connected browser.
 * The session runs only while at least one browser watches.
 */
object ScreenStreamer {
    interface Sink {
        fun onMeta(json: String)
        fun onPacket(frame: ByteArray)
        fun onEnd(reason: String)
    }

    private const val JAR = "/data/local/tmp/system-scrcpy.jar"
    private const val VERSION_FILE = "/data/local/tmp/system-scrcpy.version"
    private const val LOG = "/data/local/tmp/system-scrcpy.log"
    private const val FLAG_CONFIG = 1L shl 63
    private const val FLAG_KEY = 1L shl 62

    private lateinit var app: Context
    private val sinks = CopyOnWriteArraySet<Sink>()
    @Volatile private var process: Process? = null
    @Volatile private var running = false
    @Volatile private var stopping = false
    @Volatile private var lastMeta: String? = null
    @Volatile private var lastConfig: ByteArray? = null

    fun init(context: Context) {
        app = context.applicationContext
    }

    private val prefs get() = app.getSharedPreferences("screen", Context.MODE_PRIVATE)
    var maxSize: Int
        get() = prefs.getInt("maxSize", 1280)
        set(v) { prefs.edit().putInt("maxSize", v).apply(); restart() }
    var maxFps: Int
        get() = prefs.getInt("maxFps", 30)
        set(v) { prefs.edit().putInt("maxFps", v).apply(); restart() }
    var bitrateMbps: Int
        get() = prefs.getInt("bitrate", 4)
        set(v) { prefs.edit().putInt("bitrate", v).apply(); restart() }

    val viewers: Int get() = sinks.size

    @Synchronized
    fun subscribe(sink: Sink) {
        sinks += sink
        if (!running) {
            start()
        } else {
            lastMeta?.let { sink.onMeta(it) }
            lastConfig?.let { sink.onPacket(it) }
        }
    }

    @Synchronized
    fun unsubscribe(sink: Sink) {
        sinks -= sink
        if (sinks.isEmpty()) stop()
    }

    @Synchronized
    fun stopAll() {
        val all = sinks.toList()
        sinks.clear()
        stop()
        all.forEach { runCatching { it.onEnd("A képernyő modul leállt.") } }
    }

    @Synchronized
    private fun restart() {
        if (!running) return
        stop()
        if (sinks.isNotEmpty()) start()
    }

    private fun start() {
        running = true
        stopping = false
        lastMeta = null
        lastConfig = null
        Thread({ runSession() }, "screen-session").apply { isDaemon = true }.start()
    }

    private fun stop() {
        if (!running) return
        stopping = true
        running = false
        process?.destroy()
        process = null
        Thread({ runCatching { killLeftovers() } }, "screen-cleanup").start()
        AppLog.i("Képernyő", "Közvetítés leállítva")
    }

    private fun killLeftovers() {
        // [r]/[y] stops pkill from matching its own command line.
        ShizukuShell.run(
            "pkill -f 'com.genymobile.scrcpy.Serve[r]'; pkill -f 'com.system.remote.relay.ScreenRela[y]'; true",
        )
    }

    private fun ensureJar() {
        val wanted = BuildConfig.SCRCPY_VERSION
        val have = ShizukuShell.run("cat $VERSION_FILE 2>/dev/null").trim()
        if (have == wanted) return
        AppLog.i("Képernyő", "scrcpy-server $wanted másolása…")
        val p = ShizukuShell.sh("cat > $JAR")
        p.outputStream.use { out -> app.assets.open("scrcpy-server.jar").use { it.copyTo(out) } }
        p.waitFor()
        ShizukuShell.run("echo $wanted > $VERSION_FILE")
    }

    private fun runSession() {
        try {
            if (!ShizukuShell.available()) throw IllegalStateException("A Shizuku nem fut vagy nincs engedély.")
            ensureJar()
            killLeftovers()
            val scid = SecureRandom().nextInt() and 0x7fffffff
            val scidHex = "%08x".format(scid)
            val apk = app.applicationInfo.sourceDir
            val bitrate = bitrateMbps * 1_000_000
            val script = """
                CLASSPATH=$JAR app_process / com.genymobile.scrcpy.Server ${BuildConfig.SCRCPY_VERSION} \
                  scid=$scidHex log_level=info video=true audio=false control=false \
                  tunnel_forward=true send_device_meta=false send_dummy_byte=false \
                  send_codec_meta=true send_frame_meta=true video_codec=h264 \
                  max_size=$maxSize max_fps=$maxFps video_bit_rate=$bitrate cleanup=false \
                  > $LOG 2>&1 &
                S=${'$'}!
                CLASSPATH=$apk app_process / com.system.remote.relay.ScreenRelay scrcpy_$scidHex 2>>$LOG
                kill ${'$'}S 2>/dev/null
            """.trimIndent()
            AppLog.i("Képernyő", "Közvetítés indítása (${maxSize}px, $maxFps fps, $bitrateMbps Mbit/s)")
            val p = ShizukuShell.sh(script)
            process = p
            val input = DataInputStream(BufferedInputStream(p.inputStream, 256 * 1024))
            val codec = input.readInt()
            val width = input.readInt()
            val height = input.readInt()
            if (codec != 0x68323634) throw IllegalStateException("Váratlan kodek: ${Integer.toHexString(codec)}")
            val meta = """{"type":"meta","codec":"h264","width":$width,"height":$height}"""
            lastMeta = meta
            sinks.forEach { runCatching { it.onMeta(meta) } }
            AppLog.i("Képernyő", "Közvetítés fut: ${width}x$height")
            while (true) {
                val ptsFlags = input.readLong()
                val size = input.readInt()
                if (size <= 0 || size > 16 * 1024 * 1024) throw IllegalStateException("Hibás csomag ($size bájt)")
                val config = ptsFlags and FLAG_CONFIG != 0L
                val key = ptsFlags and FLAG_KEY != 0L
                val pts = ptsFlags and (FLAG_CONFIG or FLAG_KEY).inv()
                // Frame for the browser: 1 byte flags, 8 bytes pts, then Annex-B data.
                val frame = ByteArray(9 + size)
                frame[0] = ((if (config) 1 else 0) or (if (key) 2 else 0)).toByte()
                for (i in 0 until 8) frame[1 + i] = (pts shr (56 - 8 * i)).toByte()
                input.readFully(frame, 9, size)
                if (config) lastConfig = frame
                sinks.forEach { runCatching { it.onPacket(frame) } }
            }
        } catch (t: Throwable) {
            if (!stopping) {
                val tail = runCatching { ShizukuShell.run("tail -n 5 $LOG 2>/dev/null") }.getOrDefault("").trim()
                val reason = (t.message ?: t.javaClass.simpleName) + if (tail.isNotEmpty()) "\n$tail" else ""
                AppLog.i("Képernyő", "Közvetítés hiba: $reason")
                synchronized(this) {
                    running = false
                    process = null
                    val all = sinks.toList()
                    sinks.clear()
                    all.forEach { runCatching { it.onEnd(reason) } }
                }
                runCatching { killLeftovers() }
            }
        }
    }

    fun snapshotPng(): ByteArray = ShizukuShell.runBytes("screencap -p")

    fun wake() {
        ShizukuShell.run("input keyevent KEYCODE_WAKEUP")
        AppLog.i("Képernyő", "Képernyő felébresztve")
    }
}
