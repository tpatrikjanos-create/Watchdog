package com.system.remote.relay

import android.net.LocalSocket
import android.net.LocalSocketAddress
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.IOException

/**
 * Started with app_process as the SHELL user (through Shizuku), not inside the app.
 * SELinux blocks app <-> shell abstract-socket connections, so this process connects
 * to the scrcpy server's socket and copies the video stream to stdout, which Shizuku
 * hands back to the app as a pipe.
 */
object ScreenRelay {
    @JvmStatic
    fun main(args: Array<String>) {
        val name = args.firstOrNull() ?: run {
            System.err.println("usage: ScreenRelay <socket-name>")
            return
        }
        var socket: LocalSocket? = null
        for (attempt in 0 until 100) {
            try {
                val s = LocalSocket()
                s.connect(LocalSocketAddress(name, LocalSocketAddress.Namespace.ABSTRACT))
                socket = s
                break
            } catch (e: IOException) {
                Thread.sleep(100)
            }
        }
        val s = socket ?: run {
            System.err.println("relay: could not connect to $name")
            return
        }
        val input = s.inputStream
        val out = FileOutputStream(FileDescriptor.out)
        val buf = ByteArray(64 * 1024)
        try {
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                out.flush()
            }
        } catch (e: IOException) {
            System.err.println("relay: ${e.message}")
        } finally {
            runCatching { s.close() }
        }
    }
}
