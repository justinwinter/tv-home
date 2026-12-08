package dev.jw.tvhome.search

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Plain HttpURLConnection POST with short timeouts: a search should fail fast, not hang the screen. */
class HttpJsonPost(private val connectTimeoutMs: Int = 4000, private val readTimeoutMs: Int = 6000) : JsonPost {

    override fun post(url: String, body: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("User-Agent", "tvhome/1.0")
            conn.outputStream.use { it.write(body.toByteArray()) }
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
