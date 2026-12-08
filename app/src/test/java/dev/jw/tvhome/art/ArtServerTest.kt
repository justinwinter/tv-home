package dev.jw.tvhome.art

import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.Socket

/** One run over a real loopback socket. */
class ArtServerTest {
    private val http = ArtHttp(newStore(), { "page".toByteArray() })
    private val server = ArtServer(0, http, InetAddress.getByName("127.0.0.1"))

    @After fun stop() = server.stop()

    private fun send(request: String): String {
        Socket("127.0.0.1", server.boundPort).use { s ->
            s.soTimeout = 5000
            s.getOutputStream().write(request.toByteArray())
            return s.getInputStream().readBytes().toString(Charsets.ISO_8859_1)
        }
    }

    @Test fun `answers a request, refuses a cross-site POST, and starts only once`() {
        assertTrue(server.start())
        assertTrue(server.start())
        val ok = send("GET /api/art HTTP/1.1\r\nHost: 127.0.0.1:${server.boundPort}\r\n\r\n")
        assertTrue(ok, ok.startsWith("HTTP/1.1 200 OK"))
        val bad = send(
            "POST /api/current?id=cole-view-of-florence HTTP/1.1\r\nHost: 127.0.0.1:${server.boundPort}\r\n" +
                "Origin: http://evil.example\r\nContent-Length: 0\r\n\r\n",
        )
        assertTrue(bad, bad.startsWith("HTTP/1.1 403"))
    }

    @Test fun `a taken port is reported, not thrown`() {
        assertTrue(server.start())
        val second = ArtServer(server.boundPort, http, InetAddress.getByName("127.0.0.1"))
        assertTrue(!second.start())
    }
}
