package com.videoflow.pro.work

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.videoflow.pro.net.LocalProxy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** Thumbnails are fetched over the allowed network only and cached on disk. */
class Thumbs(private val context: Context, private val proxy: LocalProxy) {
    private val dir get() = File(context.cacheDir, "thumbs").apply { mkdirs() }

    fun fileFor(url: String): File {
        val h = MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dir, "$h.img")
    }

    suspend fun fetch(url: String?): File? = withContext(Dispatchers.IO) {
        if (url.isNullOrBlank() || !url.startsWith("http")) return@withContext null
        val f = fileFor(url)
        if (f.exists() && f.length() > 0) return@withContext f
        val c = try { proxy.openConnection(url) } catch (e: Exception) { null } ?: return@withContext null
        try {
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36")
            if (c.responseCode !in 200..299) return@withContext null
            val len = c.contentLengthLong
            if (len > 8_000_000) return@withContext null
            val tmp = File(f.parentFile, f.name + ".tmp")
            c.inputStream.use { inp -> tmp.outputStream().use { out -> inp.copyTo(out) } }
            // Only keep it if it really is an image.
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tmp.absolutePath, o)
            if (o.outWidth <= 0) { tmp.delete(); return@withContext null }
            tmp.renameTo(f); f
        } catch (e: Exception) { null } finally { c.disconnect() }
    }

    fun decode(path: String?, maxW: Int = 640): Bitmap? {
        if (path == null) return null
        val f = File(path); if (!f.exists()) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        var s = 1; while (o.outWidth / (s * 2) >= maxW) s *= 2
        return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s })
    }

    fun clear() { dir.deleteRecursively() }
}
