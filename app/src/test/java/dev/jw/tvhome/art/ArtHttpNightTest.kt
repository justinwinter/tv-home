package dev.jw.tvhome.art

import dev.jw.tvhome.night.MemoryNightConfig
import dev.jw.tvhome.night.NightSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress

/** The phone page's night settings: the real HTTP handler against an in-memory config. */
class ArtHttpNightTest {
    private val config = MemoryNightConfig()
    private val host = "192.168.1.50:8765"
    private fun http(withNight: Boolean = true) = ArtHttp(newStore(), { "<html/>".toByteArray() }, night = config.takeIf { withNight })

    private fun call(h: ArtHttp, method: String, target: String, from: String = "192.168.1.20", origin: String? = "http://$host"): Pair<Int, String> {
        val head = buildString {
            append("$method $target HTTP/1.1\r\nHost: $host\r\n")
            if (method == "POST") append("Content-Length: 0\r\n")
            if (origin != null) append("Origin: $origin\r\n")
            append("\r\n")
        }
        val out = ByteArrayOutputStream()
        h.serve(ByteArrayInputStream(head.toByteArray()), out, InetAddress.getByName(from))
        val raw = String(out.toByteArray(), Charsets.ISO_8859_1)
        return raw.substringAfter(' ').substringBefore(' ').toInt() to raw.substringAfter("\r\n\r\n")
    }

    @Test fun `the defaults are the decided ones`() {
        val (status, body) = call(http(), "GET", "/api/night")
        assertEquals(200, status)
        assertEquals("""{"offStart":"23:00","offEnd":"09:00","quietStart":"22:00","quietEnd":"09:00","cap":25}""", body)
    }

    @Test fun `saving changes what the keeper reads`() {
        val (status, body) = call(http(), "POST", "/api/night?offStart=00:30&offEnd=07:00&quietStart=21:30&quietEnd=08:00&cap=40")
        assertEquals(200, status)
        assertTrue(""""cap":40""" in body)
        assertEquals(NightSettings(30, 7 * 60, 21 * 60 + 30, 8 * 60, 40), config.get())
    }

    @Test fun `a bad time or cap is a 400 and changes nothing`() {
        for (q in listOf(
            "offStart=25:00&offEnd=09:00&quietStart=22:00&quietEnd=09:00&cap=25",
            "offStart=23:00&offEnd=09:00&quietStart=22:00&quietEnd=nine&cap=25",
            "offStart=23:00&offEnd=09:00&quietStart=22:00&quietEnd=09:00&cap=0",
            "offStart=23:00&offEnd=09:00&quietStart=22:00&quietEnd=09:00&cap=250",
            "offStart=23:00",
        )) {
            assertEquals(q, 400, call(http(), "POST", "/api/night?$q").first)
        }
        assertEquals(NightSettings(), config.get())
    }

    @Test fun `only the home network may change it, and only from the page itself`() {
        assertEquals(403, call(http(), "POST", "/api/night?cap=30", from = "8.8.8.8").first)
        assertEquals(403, call(http(), "POST", "/api/night?cap=30", origin = "http://evil.example").first)
        assertEquals(NightSettings(), config.get())
    }

    @Test fun `without a night config the routes do not exist`() {
        assertEquals(404, call(http(withNight = false), "GET", "/api/night").first)
    }
}
