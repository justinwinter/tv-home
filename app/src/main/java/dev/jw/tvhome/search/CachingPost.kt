package dev.jw.tvhome.search

import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Keeps catalog answers on disk for a day: repeat searches are instant, the unofficial endpoint
 * sees fewer calls, and a stale answer is used if the network is down.
 */
class CachingPost(
    private val inner: JsonPost,
    private val dir: File,
    private val ttlMs: Long = 24 * 60 * 60 * 1000L,
    private val now: () -> Long = System::currentTimeMillis,
) : JsonPost {

    override fun post(url: String, body: String): String {
        val file = File(dir, key(url + "\n" + body))
        if (file.exists() && now() - file.lastModified() < ttlMs) return file.readText()
        return try {
            inner.post(url, body).also { fresh ->
                dir.mkdirs()
                val tmp = File(dir, file.name + ".tmp")
                tmp.writeText(fresh)
                tmp.renameTo(file)
                file.setLastModified(now())
            }
        } catch (e: IOException) {
            if (file.exists()) file.readText() else throw e
        }
    }

    private fun key(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
