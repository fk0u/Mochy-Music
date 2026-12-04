package com.mochyy.mochymusic.desktop.playback

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Tiny loopback HTTP proxy on 127.0.0.1 so macOS AVPlayer receives a clean `.m4a` URL
 * with proper Content-Type & Accept-Ranges while OkHttp handles all YouTube googlevideo
 * headers (User-Agent, Referer, Origin) and Range seeking reliably.
 */
class LocalAudioProxy(private val okHttp: OkHttpClient) {
    private data class Upstream(
        val url: String,
        val headers: Map<String, String>,
        val contentType: String,
    )

    private val entries = ConcurrentHashMap<String, Upstream>()
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = Executors.newCachedThreadPool { r ->
            Thread(r, "mochy-audio-proxy").apply { isDaemon = true }
        }
        createContext("/stream/") { exchange -> handle(exchange) }
        start()
    }

    val port: Int get() = server.address.port

    fun register(url: String, headers: Map<String, String>, mimeType: String?): String {
        entries.clear()
        val token = UUID.randomUUID().toString().replace("-", "")
        val ct = mimeType?.substringBefore(';')?.trim()?.takeIf { it.isNotBlank() } ?: "audio/mp4"
        val ext = if (ct.contains("webm", ignoreCase = true)) "webm" else "m4a"
        entries[token] = Upstream(url = url, headers = headers, contentType = ct)
        return "http://127.0.0.1:$port/stream/$token.$ext"
    }

    private fun handle(exchange: HttpExchange) {
        try {
            val fileName = exchange.requestURI.path.substringAfterLast('/')
            val token = fileName.substringBefore('.')
            val upstream = entries[token]
            if (upstream == null) {
                exchange.sendResponseHeaders(404, -1)
                exchange.close()
                return
            }

            val reqBuilder = Request.Builder().url(upstream.url)
            upstream.headers.forEach { (k, v) -> reqBuilder.header(k, v) }
            val range = exchange.requestHeaders.getFirst("Range")
            if (!range.isNullOrBlank()) {
                reqBuilder.header("Range", range)
            }
            if (exchange.requestMethod.equals("HEAD", ignoreCase = true)) {
                reqBuilder.head()
            } else {
                reqBuilder.get()
            }

            okHttp.newCall(reqBuilder.build()).execute().use { resp ->
                val respHeaders = exchange.responseHeaders
                respHeaders.set("Content-Type", upstream.contentType)
                respHeaders.set("Accept-Ranges", "bytes")
                resp.header("Content-Range")?.let { respHeaders.set("Content-Range", it) }

                val contentLen = resp.header("Content-Length")?.toLongOrNull()
                if (exchange.requestMethod.equals("HEAD", ignoreCase = true)) {
                    if (contentLen != null) respHeaders.set("Content-Length", contentLen.toString())
                    exchange.sendResponseHeaders(resp.code, -1)
                } else {
                    val lengthArg = if (contentLen != null && contentLen >= 0L) contentLen else 0L
                    exchange.sendResponseHeaders(resp.code, lengthArg)
                    resp.body?.byteStream()?.use { input ->
                        exchange.responseBody.use { output ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                output.write(buf, 0, n)
                            }
                            output.flush()
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Client (AVPlayer) often closes range sockets early while probing/seeking — ignore cleanly
        } finally {
            runCatching { exchange.close() }
        }
    }

    fun stop() {
        runCatching { server.stop(0) }
    }
}
