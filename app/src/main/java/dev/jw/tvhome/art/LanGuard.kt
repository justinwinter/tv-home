package dev.jw.tvhome.art

import java.net.Inet4Address
import java.net.InetAddress

/** Who may talk to the picker: only machines on the home network. */
object LanGuard {
    /**
     * Private, link-local or loopback: 10/8, 172.16/12, 192.168/16, 169.254/16, 127/8, fc00::/7, fe80::/10, ::1.
     * Java's own isSiteLocalAddress is not used: for IPv6 it means the long-deprecated fec0::/10.
     */
    fun isPrivate(address: InetAddress): Boolean {
        val b = address.address
        return when (b.size) {
            4 -> privateV4(b[0].toInt() and 0xFF, b[1].toInt() and 0xFF)
            16 -> when {
                // ::ffff:a.b.c.d is an IPv4 address in IPv6 clothes
                (0 until 10).all { b[it].toInt() == 0 } && b[10] == 0xFF.toByte() && b[11] == 0xFF.toByte() ->
                    privateV4(b[12].toInt() and 0xFF, b[13].toInt() and 0xFF)
                (0 until 15).all { b[it].toInt() == 0 } && b[15].toInt() == 1 -> true // ::1
                (b[0].toInt() and 0xFE) == 0xFC -> true // fc00::/7
                (b[0].toInt() and 0xFF) == 0xFE && (b[1].toInt() and 0xC0) == 0x80 -> true // fe80::/10
                else -> false
            }
            else -> false
        }
    }

    private fun privateV4(a: Int, b: Int): Boolean =
        a == 10 || a == 127 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 169 && b == 254)

    /** For tests and logs: a literal only (never a name, so no DNS lookup). */
    fun isPrivateLiteral(text: String): Boolean {
        val bare = text.substringBefore('%').removeSurrounding("[", "]")
        if (!isIpLiteral(bare)) return false
        return isPrivate(InetAddress.getByName(bare))
    }

    private val V4 = Regex("""(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})""")

    fun isIpLiteral(text: String): Boolean {
        V4.matchEntire(text)?.let { m -> return m.groupValues.drop(1).all { it.toInt() in 0..255 } }
        return text.contains(':') && text.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
    }

    /**
     * A state-changing request must come from a page served by this server itself. The Origin (or, if
     * there is none, the Referer) must name the same host:port as the Host header, so a web page on
     * another site cannot make a visitor's browser change the picture. A request with neither header is
     * refused. The Host must be an IP address or "localhost": a made-up name pointed at the TV (DNS
     * rebinding) would otherwise match its own Origin.
     */
    fun sameOrigin(host: String?, origin: String?, referer: String?): Boolean {
        if (host == null || !hostAllowed(host)) return false
        val claims = listOfNotNull(origin, referer)
        if (claims.isEmpty()) return false
        return claims.all { authorityOf(it)?.equals(host, ignoreCase = true) == true }
    }

    /** True when the Host header is an IPv4 or IPv6 address (with an optional port) or localhost. */
    fun hostAllowed(host: String): Boolean {
        val name = if (host.startsWith("[")) host.substringBefore(']').removePrefix("[") else host.substringBeforeLast(':', host)
        if (name.equals("localhost", ignoreCase = true)) return true
        if (host.startsWith("[")) return isIpLiteral(name) && name.contains(':')
        // An unbracketed IPv6 address is not a valid Host header.
        if (host.count { it == ':' } > 1) return false
        return V4.matchEntire(name) != null && isIpLiteral(name)
    }

    private fun authorityOf(url: String): String? {
        if (!url.startsWith("http://")) return null // "null" (sandboxed pages) and https: never match this plain-http server
        val rest = url.removePrefix("http://")
        return rest.substringBefore('/').substringBefore('?').ifEmpty { null }
    }
}
