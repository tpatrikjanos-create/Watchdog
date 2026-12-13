package com.system.remote.server

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ThumbnailUtils
import android.os.Environment
import android.util.Size
import android.webkit.MimeTypeMap
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/** Shared storage only (/storage/emulated/0). Android/data and Android/obb are refused. */
object FileApi {
    val root: File by lazy { Environment.getExternalStorageDirectory().canonicalFile }

    class Denied(msg: String) : Exception(msg)

    fun resolve(rel: String?): File {
        val clean = (rel ?: "").replace('\\', '/').trimStart('/')
        val f = File(root, clean).canonicalFile
        val rp = root.path
        if (f.path != rp && !f.path.startsWith("$rp/")) throw Denied("Ezen a mappán kívül nem lehet.")
        val sub = f.path.removePrefix(rp).trimStart('/')
        if (sub == "Android/data" || sub.startsWith("Android/data/") ||
            sub == "Android/obb" || sub.startsWith("Android/obb/")
        ) throw Denied("Az Android/data és Android/obb mappát az Android 16 nem engedi.")
        return f
    }

    fun rel(f: File): String = f.path.removePrefix(root.path).ifEmpty { "/" }

    fun list(path: String?): JSONObject {
        val dir = resolve(path)
        if (!dir.isDirectory) throw Denied("Nem mappa.")
        val arr = JSONArray()
        (dir.listFiles() ?: emptyArray())
            .sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
            .forEach {
                arr.put(
                    JSONObject()
                        .put("name", it.name)
                        .put("path", rel(it))
                        .put("dir", it.isDirectory)
                        .put("size", if (it.isFile) it.length() else 0)
                        .put("modified", it.lastModified())
                        .put("mime", mime(it)),
                )
            }
        return JSONObject().put("path", rel(dir)).put("items", arr)
    }

    fun mime(f: File): String {
        if (f.isDirectory) return "inode/directory"
        val ext = f.extension.lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    fun thumbnail(path: String?): ByteArray {
        val f = resolve(path)
        val m = mime(f)
        val bmp: Bitmap? = when {
            m.startsWith("image/") -> {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.path, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= 256 && bounds.outHeight / (sample * 2) >= 256) sample *= 2
                BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
            }
            m.startsWith("video/") -> runCatching {
                ThumbnailUtils.createVideoThumbnail(f, Size(256, 256), null)
            }.getOrNull()
            else -> null
        }
        bmp ?: throw Denied("Nincs előnézet.")
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 70, out)
        bmp.recycle()
        return out.toByteArray()
    }

    fun op(body: JSONObject, allowDelete: Boolean) {
        val src = resolve(body.optString("path"))
        when (body.getString("op")) {
            "mkdir" -> {
                val d = File(src, safeName(body.getString("name")))
                resolve(rel(d))
                if (!d.mkdirs()) throw Denied("Nem sikerült létrehozni.")
            }
            "rename" -> {
                val target = File(src.parentFile, safeName(body.getString("name")))
                resolve(rel(target))
                if (target.exists()) throw Denied("Már létezik ilyen nevű.")
                if (!src.renameTo(target)) throw Denied("Nem sikerült átnevezni.")
            }
            "copy", "move" -> {
                val destDir = resolve(body.getString("target"))
                if (!destDir.isDirectory) throw Denied("A cél nem mappa.")
                val target = File(destDir, src.name)
                if (target.exists()) throw Denied("A célban már van ilyen nevű.")
                if (target.path.startsWith(src.path + "/")) throw Denied("Mappát önmagába nem lehet.")
                if (body.getString("op") == "move" && src.renameTo(target)) return
                if (!src.copyRecursively(target)) throw Denied("Nem sikerült másolni.")
                if (body.getString("op") == "move") src.deleteRecursively()
            }
            "delete" -> {
                if (!allowDelete) throw Denied("A törlés ki van kapcsolva.")
                if (src == root) throw Denied("A gyökeret nem lehet törölni.")
                if (!src.deleteRecursively()) throw Denied("Nem sikerült törölni.")
            }
            else -> throw Denied("Ismeretlen művelet.")
        }
    }

    fun uploadTarget(dir: String?, name: String?): File {
        val d = resolve(dir)
        if (!d.isDirectory) throw Denied("A cél nem mappa.")
        val f = File(d, safeName(name ?: "feltoltes"))
        resolve(rel(f))
        return f
    }

    private fun safeName(name: String): String {
        val n = name.trim().replace("/", "_")
        if (n.isEmpty() || n == "." || n == "..") throw Denied("Érvénytelen név.")
        return n
    }
}
