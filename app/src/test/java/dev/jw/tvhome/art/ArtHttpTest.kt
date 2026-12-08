package dev.jw.tvhome.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress

class ArtHttpTest {
    private class Reply(val status: Int, val head: String, val body: ByteArray) {
        val text get() = String(body)
    }

    private val storeDir = tempDir()
    private val store = newStore(storeDir)
    private val http = ArtHttp(store, { "<html>picker</html>".toByteArray() }, maxUpload = 1024)
    private val host = "192.168.1.50:8765"
    private val sameSite = "Origin: http://$host"

    private fun call(
        method: String, target: String, vararg headers: String,
        body: ByteArray = ByteArray(0), from: String = "192.168.1.20", host: String = this.host,
        contentLength: Long? = body.size.toLong().takeIf { method == "POST" },
    ): Reply {
        val head = buildString {
            append("$method $target HTTP/1.1\r\nHost: $host\r\n")
            if (contentLength != null) append("Content-Length: $contentLength\r\n")
            headers.forEach { append(it).append("\r\n") }
            append("\r\n")
        }
        val out = ByteArrayOutputStream()
        http.serve(ByteArrayInputStream(head.toByteArray() + body), out, InetAddress.getByName(from))
        val raw = out.toByteArray()
        val split = String(raw, Charsets.ISO_8859_1).indexOf("\r\n\r\n")
        val headText = String(raw, 0, split, Charsets.ISO_8859_1)
        return Reply(headText.substringAfter(' ').substringBefore(' ').toInt(), headText, raw.copyOfRange(split + 4, raw.size))
    }

    // The list

    @Test fun `the page is served`() {
        val r = call("GET", "/")
        assertEquals(200, r.status)
        assertEquals("<html>picker</html>", r.text)
        assertTrue(r.head.contains("Content-Security-Policy"))
    }

    @Test fun `list JSON has every picture with its credit, the current one and the toggle`() {
        val r = call("GET", "/api/art")
        assertEquals(200, r.status)
        assertTrue(r.head.contains("application/json"))
        assertTrue(r.text.startsWith("""{"current":"church-el-rio-de-luz","rotation":true,"items":["""))
        assertTrue(r.text.contains(""""title":"El Rio de Luz (The River of Light)","artist":"Frederic Edwin Church","year":"1877""""))
        assertTrue(r.text.contains(""""licence":"CC0 1.0 (NGA Open Data Program)","builtIn":true"""))
        assertEquals(4, Regex(""""builtIn":""").findAll(r.text).count())
    }

    @Test fun `a thumbnail is served and an unknown one is not`() {
        assertEquals(200, call("GET", "/thumb/inness-tiber-perugia").status)
        assertEquals(404, call("GET", "/thumb/nope").status)
        assertEquals(404, call("GET", "/thumb/..%2Fsettings.properties").status)
        assertEquals(404, call("GET", "/thumb/../settings.properties").status)
    }

    // Changing things

    @Test fun `set current`() {
        val r = call("POST", "/api/current?id=bierstadt-lake-lucerne", sameSite)
        assertEquals(200, r.status)
        assertTrue(r.text.startsWith("""{"current":"bierstadt-lake-lucerne""""))
        assertEquals("bierstadt-lake-lucerne", store.current())
    }

    @Test fun `set current to something that does not exist`() {
        assertEquals(404, call("POST", "/api/current?id=nope", sameSite).status)
        assertEquals(BuiltIns.DEFAULT_ID, store.current())
    }

    @Test fun `toggle change once a day`() {
        assertTrue(call("POST", "/api/rotation?on=false", sameSite).text.contains(""""rotation":false"""))
        assertFalse(store.rotation())
        assertTrue(call("POST", "/api/rotation?on=true", sameSite).text.contains(""""rotation":true"""))
        assertTrue(store.rotation())
        assertEquals(400, call("POST", "/api/rotation?on=maybe", sameSite).status)
    }

    @Test fun `mat colour defaults, can be set, persists, and rejects junk`() {
        val first = call("GET", "/api/art", sameSite).text
        assertTrue(first.contains(""""matColor":"#EFE8DC""""))
        assertTrue(first.contains(""""matPresets":[{"name":"Warm cream","color":"#EFE8DC"}"""))
        assertTrue(call("POST", "/api/mat?color=3A3836", sameSite).text.contains(""""matColor":"#3A3836""""))
        assertEquals(0xFF3A3836.toInt(), store.matColor())
        assertEquals(0xFF3A3836.toInt(), newStore(storeDir).matColor()) // stored with the other settings
        assertEquals(400, call("POST", "/api/mat?color=nope", sameSite).status)
        assertEquals(403, call("POST", "/api/mat?color=FFFFFF").status) // same-origin rule applies
        assertEquals(0xFF3A3836.toInt(), store.matColor())
    }

    @Test fun `upload adds a picture, delete removes it, built-ins stay`() {
        val up = call("POST", "/api/upload", sameSite, body = "my photo".toByteArray())
        assertEquals(200, up.status)
        val id = store.list().last().id
        assertFalse(store.list().last().builtIn)
        assertEquals(200, call("POST", "/api/delete?id=$id", sameSite).status)
        assertEquals(4, store.list().size)
        assertEquals(403, call("POST", "/api/delete?id=church-el-rio-de-luz", sameSite).status)
        assertEquals(404, call("POST", "/api/delete?id=nope", sameSite).status)
        assertEquals(4, store.list().size)
    }

    @Test fun `an upload can carry its credit, which the picker then shows`() {
        val q = "title=Red%20School%20House&artist=George%20Henry%20Durrie&year=1858&source=The%20Met&licence=Public%20domain"
        val up = call("POST", "/api/upload?$q", sameSite, body = "durrie".toByteArray())
        assertEquals(200, up.status)
        assertTrue(up.text, up.text.contains("\"title\":\"Red School House\",\"artist\":\"George Henry Durrie\",\"year\":\"1858\""))
        assertTrue(up.text.contains("\"source\":\"The Met\""))
        val item = store.list().last()
        assertEquals("George Henry Durrie", item.artist)
        assertEquals("Red School House", newStore(storeDir).list().last().title) // kept on disk

        assertEquals(200, call("POST", "/api/upload", sameSite, body = "plain".toByteArray()).status)
        assertEquals("Your picture", store.list().last().title)
    }

    // Failures

    @Test fun `an oversize upload is refused before any of it is read, and nothing is saved`() {
        val r = call("POST", "/api/upload", sameSite, body = ByteArray(10), contentLength = 20L * 1024 * 1024)
        assertEquals(413, r.status)
        assertEquals(4, store.list().size)
    }

    @Test fun `an upload at the limit still goes through, one byte over does not`() {
        assertEquals(200, call("POST", "/api/upload", sameSite, body = ByteArray(1024) { 1 }).status)
        assertEquals(413, call("POST", "/api/upload", sameSite, body = ByteArray(1025) { 1 }).status)
    }

    @Test fun `something that is not a picture is refused`() {
        assertEquals(415, call("POST", "/api/upload", sameSite, body = "BAD bytes".toByteArray()).status)
        assertEquals(4, store.list().size)
    }

    @Test fun `an upload needs a Content-Length`() {
        assertEquals(411, call("POST", "/api/upload", sameSite, contentLength = null).status)
        assertEquals(411, call("POST", "/api/upload", sameSite, "Transfer-Encoding: chunked", contentLength = null).status)
    }

    @Test fun `a request from a public address is refused`() {
        assertEquals(403, call("GET", "/api/art", from = "8.8.8.8").status)
        assertEquals(403, call("POST", "/api/current?id=cole-view-of-florence", sameSite, from = "203.0.113.9").status)
        assertEquals(403, call("GET", "/", from = "2001:4860:4860::8888").status)
        assertEquals(BuiltIns.DEFAULT_ID, store.current())
    }

    @Test fun `requests from private IPv6 addresses are served`() {
        assertEquals(200, call("GET", "/api/art", from = "fd12::7").status)
        assertEquals(200, call("GET", "/api/art", from = "::1").status)
    }

    @Test fun `a POST from another site is refused`() {
        assertEquals(403, call("POST", "/api/current?id=cole-view-of-florence", "Origin: http://evil.example").status)
        assertEquals(403, call("POST", "/api/current?id=cole-view-of-florence", "Referer: http://evil.example/x").status)
        assertEquals(BuiltIns.DEFAULT_ID, store.current())
    }

    @Test fun `a POST with neither Origin nor Referer is refused`() {
        assertEquals(403, call("POST", "/api/current?id=cole-view-of-florence").status)
    }

    @Test fun `a request that names the TV by a hostname is refused`() {
        val h = "tv.attacker.example:8765"
        assertEquals(403, call("GET", "/api/art", host = h).status)
        assertEquals(403, call("POST", "/api/current?id=cole-view-of-florence", "Origin: http://$h", host = h).status)
    }

    @Test fun `other methods and paths`() {
        assertEquals(405, call("DELETE", "/api/delete?id=x", sameSite).status)
        assertEquals(404, call("GET", "/nope").status)
        assertEquals(404, call("POST", "/", sameSite).status)
    }
}
