package dev.jw.tvhome

import android.content.Context
import android.net.ConnectivityManager
import java.net.Inet4Address

/** The TV's address on the home Wi-Fi (or Ethernet), for the "change the picture from your phone" line. */
object NetAddress {
    fun lanIPv4(context: Context): String? {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val network = cm.activeNetwork ?: return null
        val link = cm.getLinkProperties(network) ?: return null
        return link.linkAddresses.map { it.address }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress && !it.isLinkLocalAddress }
            ?.hostAddress
    }

    fun pickerUrl(ip: String): String = "http://$ip:${ArtController.PORT}"
}
