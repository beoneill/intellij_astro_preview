package com.confettifolk.preview

import java.net.HttpURLConnection
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URI

/** Talks to the Astro dev server. Blocking: call it off the UI thread. */
object DevServer {
    /** True when something accepts connections at [baseUrl]'s host and port. */
    fun isUp(baseUrl: String): Boolean = address(baseUrl) != null

    /**
     * The address that answers for [baseUrl], trying every address its host name has: on macOS
     * `astro dev` often listens on `localhost` as IPv6 (::1) only, and Java tries IPv4
     * (127.0.0.1) first. A plain socket also never goes through the IDE's proxy.
     */
    fun address(baseUrl: String): InetSocketAddress? {
        val uri = parse(baseUrl) ?: return null
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else if (uri.scheme == "https") 443 else 80
        val addresses = try {
            InetAddress.getAllByName(host)
        } catch (e: Exception) {
            return null
        }
        return addresses.map { InetSocketAddress(it, port) }.firstOrNull { address ->
            try {
                Socket().use { it.connect(address, 1000) }
                true
            } catch (e: Exception) {
                false
            }
        }
    }

    /** The body of [path] (e.g. `/admin/components/ui/Button?panel`), or null if it fails. */
    fun get(baseUrl: String, path: String): String? {
        val address = address(baseUrl) ?: return null
        val ip = address.address
        val host = if (ip is Inet6Address) "[${ip.hostAddress.substringBefore('%')}]" else ip.hostAddress
        return try {
            val connection = URI("http://$host:${address.port}$path").toURL().openConnection(Proxy.NO_PROXY) as HttpURLConnection
            connection.connectTimeout = 2000
            connection.readTimeout = 10000
            try {
                if (connection.responseCode != 200) null else connection.inputStream.use { String(it.readAllBytes()) }
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun parse(url: String): URI? = try {
        URI.create(url.trim())
    } catch (e: IllegalArgumentException) {
        null
    }
}
