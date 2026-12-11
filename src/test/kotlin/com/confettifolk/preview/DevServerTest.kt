package com.confettifolk.preview

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNoException
import org.junit.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import com.sun.net.httpserver.HttpServer
import org.junit.Assert.assertEquals

class DevServerTest {
    @Test
    fun findsAServerOnIpv4() {
        ServerSocket().use { server ->
            server.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0))
            assertTrue(DevServer.isUp("http://localhost:${server.localPort}"))
        }
    }

    @Test
    fun findsAServerListeningOnIpv6Only() {
        val server = ServerSocket()
        try {
            server.bind(InetSocketAddress(InetAddress.getByName("::1"), 0))
        } catch (e: Exception) {
            server.close()
            assumeNoException("No IPv6 loopback here", e)
        }
        server.use { assertTrue(DevServer.isUp("http://localhost:${it.localPort}/")) }
    }

    @Test
    fun nothingListening() {
        val port = ServerSocket(0).use { it.localPort }
        assertFalse(DevServer.isUp("http://localhost:$port"))
    }

    @Test
    fun badAddress() {
        assertFalse(DevServer.isUp("not a url"))
    }

    @Test
    fun getsAPage() {
        val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
        server.createContext("/admin/components/ui/Button") { exchange ->
            val body = "hello ${exchange.requestURI.query}".toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val base = "http://localhost:${server.address.port}"
            assertEquals("hello panel", DevServer.get(base, "/admin/components/ui/Button?panel"))
            assertEquals(null, DevServer.get(base, "/missing"))
        } finally {
            server.stop(0)
        }
    }
}
