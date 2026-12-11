package com.confettifolk.preview

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI

/** Asks whether the Astro dev server answers. Blocking: call it off the UI thread. */
object DevServer {
    /**
     * True when something accepts connections at [baseUrl]'s host and port. Tries every address
     * the host name has: on macOS `astro dev` often listens on `localhost` as IPv6 (::1) only,
     * and Java tries IPv4 (127.0.0.1) first. A plain socket also never goes through the IDE's proxy.
     */
    fun isUp(baseUrl: String): Boolean {
        val uri = try {
            URI.create(baseUrl.trim())
        } catch (e: IllegalArgumentException) {
            return false
        }
        val host = uri.host ?: return false
        val port = if (uri.port > 0) uri.port else if (uri.scheme == "https") 443 else 80
        val addresses = try {
            InetAddress.getAllByName(host)
        } catch (e: Exception) {
            return false
        }
        return addresses.any { address ->
            try {
                Socket().use { it.connect(InetSocketAddress(address, port), 1000) }
                true
            } catch (e: Exception) {
                false
            }
        }
    }
}
