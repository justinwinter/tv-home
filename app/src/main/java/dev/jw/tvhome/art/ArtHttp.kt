package dev.jw.tvhome.art

import dev.jw.tvhome.night.Minutes
import dev.jw.tvhome.night.NightConfig
import dev.jw.tvhome.night.NightSettings
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.URLDecoder

/**
 * The picker's HTTP, with no sockets and no Android: reads one request from [InputStream], writes one
 * response to [OutputStream]. The accept loop ([ArtServer]) and the tests both drive it this way.
 *
 *   GET  /                      the page
 *   GET  /api/art               pictures, credits, current, rotation (JSON)
 *   GET  /thumb/<id>            ~480 px JPEG
 *   POST /api/current?id=       show this one now
 *   POST /api/rotation?on=      change once a day: true or false
 *   POST /api/mat?color=        mat colour as RRGGBB hex (with or without #)
 *   POST /api/upload            body: the picture's bytes (JPEG, PNG or WebP, up to 15 MB)
 *                               optional ?title=&artist=&year=&source=&licence= credit (URL-encoded)
 *   POST /api/delete?id=        remove an uploaded picture
 *   GET  /api/night             screen-off and quiet-volume windows and the volume cap (JSON)
 *   POST /api/night?offStart=&offEnd=&quietStart=&quietEnd=&cap=   HH:MM times and a percent; 400 if any is bad
 */
class ArtHttp(
    private val store: ArtStore,
    private val page: () -> ByteArray,
    private val maxUpload: Int = MAX_UPLOAD,
    private val night: NightConfig? = null,
) {
    private class Response(
        val status: Int,
        val type: String,
        val body: ByteArray,
        val extra: List<String> = emptyList(),
    )

    private class Request(val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>)

    fun serve(input: InputStream, output: OutputStream, remote: InetAddress) {
        val response = try {
            answer(input, remote)
        } catch (e: BadRequest) {
            text(400, e.message ?: "Bad request")
        }
        write(output, response)
    }

    private class BadRequest(message: String) : Exception(message)

    private fun answer(input: InputStream, remote: InetAddress): Response {
        if (!LanGuard.isPrivate(remote)) return text(403, "This picker only answers devices on your home network.")
        val request = readHead(input)
        if (!LanGuard.hostAllowed(request.headers["host"].orEmpty())) {
            return text(403, "Open the picker by the TV's IP address.")
        }
        val post = request.method == "POST"
        if (request.method != "GET" && !post) return text(405, "Method not allowed")
        if (post && !LanGuard.sameOrigin(request.headers["host"], request.headers["origin"], request.headers["referer"])) {
            return text(403, "Cross-site request refused.")
        }
        val route = request.path
        return when {
            !post && route == "/" -> Response(200, "text/html; charset=utf-8", page(), listOf(CSP, "Cache-Control: no-store"))
            !post && route == "/api/art" -> json(200, stateJson())
            !post && route.startsWith("/thumb/") -> {
                val bytes = store.thumbnail(route.removePrefix("/thumb/"))
                if (bytes == null) text(404, "No such picture") else Response(200, "image/jpeg", bytes, listOf("Cache-Control: max-age=3600"))
            }
            post && route == "/api/current" ->
                if (store.setCurrent(request.query["id"].orEmpty())) json(200, stateJson()) else text(404, "No such picture")
            post && route == "/api/rotation" -> {
                val on = request.query["on"]
                if (on != "true" && on != "false") text(400, "on must be true or false") else {
                    store.setRotation(on == "true")
                    json(200, stateJson())
                }
            }
            post && route == "/api/mat" -> {
                val color = MatShading.parseHex(request.query["color"].orEmpty())
                if (color == null) text(400, "color must be a hex colour like EFE8DC") else {
                    store.setMatColor(color)
                    json(200, stateJson())
                }
            }
            post && route == "/api/delete" -> {
                val id = request.query["id"].orEmpty()
                val item = store.list().firstOrNull { it.id == id }
                when {
                    item == null -> text(404, "No such picture")
                    item.builtIn -> text(403, "The built-in pictures cannot be removed.")
                    store.delete(id) -> json(200, stateJson())
                    else -> text(404, "No such picture")
                }
            }
            night != null && !post && route == "/api/night" -> json(200, nightJson(night.get()))
            night != null && post && route == "/api/night" -> {
                val q = request.query
                val parsed = NightSettings.parse(
                    q["offStart"].orEmpty(), q["offEnd"].orEmpty(), q["quietStart"].orEmpty(), q["quietEnd"].orEmpty(), q["cap"].orEmpty(),
                )
                parsed.fold(
                    onSuccess = { night.set(it); json(200, nightJson(it)) },
                    onFailure = { text(400, it.message.orEmpty()) },
                )
            }
            post && route == "/api/upload" -> upload(request, input)
            else -> text(404, "Not found")
        }
    }

    private fun upload(request: Request, input: InputStream): Response {
        if ("chunked" in request.headers["transfer-encoding"].orEmpty().lowercase()) return text(411, "Send a Content-Length")
        val length = request.headers["content-length"]?.trim()?.toLongOrNull() ?: return text(411, "Send a Content-Length")
        if (length <= 0) return text(400, "Empty upload")
        // Refused before reading a byte of the body.
        if (length > maxUpload) return text(413, "That picture is over ${maxUpload / (1024 * 1024)} MB.")
        val body = ByteArrayOutputStream(length.toInt())
        val buffer = ByteArray(16 * 1024)
        var left = length.toInt()
        while (left > 0) {
            val n = input.read(buffer, 0, minOf(buffer.size, left))
            if (n < 0) throw BadRequest("The upload stopped early")
            body.write(buffer, 0, n)
            left -= n
        }
        val q = request.query
        val credit = Credit(q["title"].orEmpty(), q["artist"].orEmpty(), q["year"].orEmpty(), q["source"].orEmpty(), q["licence"].orEmpty())
        return when (val result = store.addUpload(body.toByteArray(), credit.takeUnless { it.isEmpty })) {
            is UploadResult.Added -> json(200, stateJson())
            UploadResult.BadImage -> text(415, "That is not a JPEG, PNG or WebP picture.")
            UploadResult.TooMany -> text(409, "There are too many uploaded pictures. Remove one first.")
        }
    }

    private fun stateJson(): String {
        val items = store.list().joinToString(",") { i ->
            """{"id":${q(i.id)},"title":${q(i.title)},"artist":${q(i.artist)},"year":${q(i.year)},""" +
                """"source":${q(i.source)},"licence":${q(i.licence)},"builtIn":${i.builtIn}}"""
        }
        val presets = Mat.PRESETS.joinToString(",") { """{"name":${q(it.name)},"color":${q(MatShading.hex(it.color))}}""" }
        return """{"current":${q(store.current())},"rotation":${store.rotation()},"items":[$items],""" +
            """"matColor":${q(MatShading.hex(store.matColor()))},"matPresets":[$presets]}"""
    }

    private fun nightJson(n: NightSettings) =
        """{"offStart":"${Minutes.format(n.offStart)}","offEnd":"${Minutes.format(n.offEnd)}",""" +
            """"quietStart":"${Minutes.format(n.quietStart)}","quietEnd":"${Minutes.format(n.quietEnd)}","cap":${n.capPercent}}"""

    private fun json(status: Int, body: String) = Response(status, "application/json; charset=utf-8", body.toByteArray(), listOf("Cache-Control: no-store"))

    private fun text(status: Int, message: String) = Response(status, "text/plain; charset=utf-8", message.toByteArray())

    /** A JSON string literal. */
    private fun q(s: String): String = buildString {
        append('"')
        for (c in s) when {
            c == '"' -> append("\\\"")
            c == '\\' -> append("\\\\")
            c < ' ' -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
        append('"')
    }

    private fun readHead(input: InputStream): Request {
        val raw = ByteArrayOutputStream()
        var lastFour = 0
        while (true) {
            val b = input.read()
            if (b < 0) throw BadRequest("No request")
            raw.write(b)
            lastFour = (lastFour shl 8) or b
            if (raw.size() > MAX_HEAD) throw BadRequest("Request too large")
            if (lastFour == CRLF_CRLF || (lastFour and 0xFFFF) == LF_LF) break
        }
        val lines = String(raw.toByteArray(), Charsets.ISO_8859_1).split("\n").map { it.trimEnd('\r') }.filter { it.isNotEmpty() }
        val first = lines.firstOrNull()?.split(" ") ?: throw BadRequest("No request")
        if (first.size != 3 || !first[2].startsWith("HTTP/1.")) throw BadRequest("Bad request line")
        val headers = lines.drop(1).mapNotNull { line ->
            val i = line.indexOf(':')
            if (i <= 0) null else line.substring(0, i).trim().lowercase() to line.substring(i + 1).trim()
        }.toMap()
        val target = first[1]
        val path = target.substringBefore('?')
        val query = target.substringAfter('?', "").split('&').filter { it.isNotEmpty() }.associate {
            val k = it.substringBefore('=')
            val v = it.substringAfter('=', "")
            runCatching { URLDecoder.decode(k, "UTF-8") to URLDecoder.decode(v, "UTF-8") }.getOrDefault(k to v)
        }
        return Request(first[0], path, query, headers)
    }

    private fun write(output: OutputStream, r: Response) {
        val reason = when (r.status) {
            200 -> "OK"; 400 -> "Bad Request"; 403 -> "Forbidden"; 404 -> "Not Found"; 405 -> "Method Not Allowed"
            409 -> "Conflict"; 411 -> "Length Required"; 413 -> "Payload Too Large"; 415 -> "Unsupported Media Type"
            else -> "Error"
        }
        val head = buildString {
            append("HTTP/1.1 ${r.status} $reason\r\n")
            append("Content-Type: ${r.type}\r\n")
            append("Content-Length: ${r.body.size}\r\n")
            append("Connection: close\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Referrer-Policy: no-referrer\r\n")
            r.extra.forEach { append(it).append("\r\n") }
            append("\r\n")
        }
        output.write(head.toByteArray(Charsets.ISO_8859_1))
        output.write(r.body)
        output.flush()
    }

    companion object {
        const val MAX_UPLOAD = 15 * 1024 * 1024
        private const val MAX_HEAD = 16 * 1024
        private const val CRLF_CRLF = 0x0D0A0D0A
        private const val LF_LF = 0x0A0A
        private const val CSP = "Content-Security-Policy: default-src 'none'; img-src 'self'; style-src 'unsafe-inline'; " +
            "script-src 'unsafe-inline'; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'"
    }
}
