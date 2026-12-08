package dev.jw.tvhome.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanGuardTest {
    private fun ok(ip: String) = assertTrue("$ip should be allowed", LanGuard.isPrivateLiteral(ip))
    private fun no(ip: String) = assertFalse("$ip should be refused", LanGuard.isPrivateLiteral(ip))

    @Test fun `private IPv4 ranges are allowed`() {
        listOf("10.0.0.20", "10.255.255.255", "172.16.0.1", "172.31.255.254", "192.168.1.20", "169.254.10.10", "127.0.0.1", "127.9.9.9")
            .forEach(::ok)
    }

    @Test fun `public IPv4 is refused, including the edges just outside the private ranges`() {
        listOf("8.8.8.8", "1.1.1.1", "172.15.255.255", "172.32.0.1", "192.167.1.1", "192.169.1.1", "11.0.0.1", "169.253.1.1", "100.64.0.1")
            .forEach(::no)
    }

    @Test fun `IPv6 loopback, unique local and link-local are allowed`() {
        listOf("::1", "fc00::1", "fd12:3456:789a::1", "fe80::1", "fe80::abcd:1%wlan0", "febf::1").forEach(::ok)
    }

    @Test fun `public IPv6 is refused`() {
        listOf("2001:4860:4860::8888", "2606:4700::1111", "::", "fec0::1", "fe00::1", "ff02::1", "fb00::1", "fe40::1").forEach(::no)
    }

    @Test fun `IPv4 mapped into IPv6 follows the IPv4 rule`() {
        ok("::ffff:192.168.1.5")
        ok("::ffff:10.0.0.9")
        no("::ffff:8.8.8.8")
    }

    @Test fun `a name is never treated as an address`() {
        no("example.com")
        no("localhost")
        no("999.1.1.1")
    }

    // Origin and Host

    private val host = "10.0.0.20:8765"

    @Test fun `same Origin as Host is allowed`() {
        assertTrue(LanGuard.sameOrigin(host, "http://10.0.0.20:8765", null))
    }

    @Test fun `Referer is used when there is no Origin`() {
        assertTrue(LanGuard.sameOrigin(host, null, "http://10.0.0.20:8765/"))
        assertFalse(LanGuard.sameOrigin(host, null, "http://10.0.0.99:8765/"))
    }

    @Test fun `another site's Origin is refused`() {
        assertFalse(LanGuard.sameOrigin(host, "http://evil.example", null))
        assertFalse(LanGuard.sameOrigin(host, "http://10.0.0.20:9999", null))
        assertFalse(LanGuard.sameOrigin(host, "http://10.0.0.21:8765", null))
        assertFalse(LanGuard.sameOrigin(host, "https://10.0.0.20:8765", null))
        assertFalse(LanGuard.sameOrigin(host, "null", null))
    }

    @Test fun `if both are sent both must match`() {
        assertFalse(LanGuard.sameOrigin(host, "http://10.0.0.20:8765", "http://evil.example/page"))
    }

    @Test fun `neither Origin nor Referer is refused`() {
        assertFalse(LanGuard.sameOrigin(host, null, null))
    }

    @Test fun `a Host that is a name is refused even when the Origin matches it (DNS rebinding)`() {
        assertFalse(LanGuard.sameOrigin("tv.attacker.example:8765", "http://tv.attacker.example:8765", null))
    }

    @Test fun `localhost and IPv6 hosts work`() {
        assertTrue(LanGuard.sameOrigin("127.0.0.1:8765", "http://127.0.0.1:8765", null))
        assertTrue(LanGuard.sameOrigin("localhost:8765", "http://localhost:8765", null))
        assertTrue(LanGuard.sameOrigin("[fd00::5]:8765", "http://[fd00::5]:8765", null))
        assertEquals(false, LanGuard.hostAllowed("fd00::5:8765"))
        assertEquals(false, LanGuard.hostAllowed(""))
    }
}
