package com.confettifolk.preview

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** Asks whether the Astro dev server answers. Blocking: call it off the UI thread. */
object DevServer {
    private val client: HttpClient = HttpClient.newBuilder()
        // The dev server is on this machine: never send this through the IDE's proxy.
        .proxy(HttpClient.Builder.NO_PROXY)
        .connectTimeout(Duration.ofSeconds(1))
        .build()

    fun isUp(baseUrl: String): Boolean = try {
        val request = HttpRequest.newBuilder(URI.create(baseUrl.trimEnd('/') + "/admin/components"))
            .timeout(Duration.ofSeconds(2))
            .GET()
            .build()
        client.send(request, HttpResponse.BodyHandlers.discarding())
        true
    } catch (e: Exception) {
        false
    }
}
