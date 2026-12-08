package dev.jw.tvhome.voice

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import dev.jw.tvhome.search.JustWatchCatalog
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Posters and backdrops for the results screen: fetched from the catalog's image host only, kept on
 * disk (newest [KEEP_FILES]) and in memory, and decoded no larger than they are drawn.
 */
object Images {
    private const val KEEP_FILES = 300
    private const val TIMEOUT_MS = 4_000

    private val memory = object : LruCache<String, Bitmap>(40 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun cached(url: String): Bitmap? = memory.get(url)

    /** Blocking: call off the main thread. Null when the image can't be had (offline, not found). */
    fun load(cacheDir: File, url: String, width: Int): Bitmap? {
        memory.get(url)?.let { return it }
        if (!url.startsWith(JustWatchCatalog.IMAGES + "/")) return null
        val dir = File(cacheDir, "images").apply { mkdirs() }
        val file = File(dir, sha1(url) + ".jpg")
        if (file.length() == 0L && !download(url, file, dir)) return null
        file.setLastModified(System.currentTimeMillis())
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= width) sample *= 2
        val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        memory.put(url, bitmap)
        return bitmap
    }

    private fun download(url: String, file: File, dir: File): Boolean = runCatching {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = TIMEOUT_MS
        conn.readTimeout = TIMEOUT_MS
        try {
            if (conn.responseCode != 200) return false
            val tmp = File(dir, file.name + ".part")
            conn.inputStream.use { input -> tmp.outputStream().use { input.copyTo(it) } }
            tmp.renameTo(file)
        } finally {
            conn.disconnect()
        }
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(KEEP_FILES)?.forEach { it.delete() }
        true
    }.getOrElse {
        Log.i(Stt.TAG, "image $url: ${it.message}")
        false
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
