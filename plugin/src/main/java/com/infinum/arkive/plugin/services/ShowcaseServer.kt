package com.infinum.arkive.plugin.services

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.io.IOException
import java.net.BindException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Static file server for the generated web showcase. Built on the JDK's own HttpServer:
 * `SimpleFileServer` would do the same but needs JDK 18, and Arkive's floor is 17.
 * Binds loopback only — the catalogue is never exposed on the network.
 */
internal class ShowcaseServer(
    root: File,
    private val port: Int,
) {

    private val root: File = root.canonicalFile
    private var server: HttpServer? = null
    private var executor: ExecutorService? = null

    /** Starts serving and returns the bound port (an ephemeral one when [port] is 0). */
    fun start(): Int {
        if (port != 0 && listenerExists(port)) {
            throw BindException("Port $port is already in use")
        }
        val httpServer = HttpServer.create(InetSocketAddress(HOST, port), 0)
        val pool = Executors.newFixedThreadPool(THREADS) { runnable ->
            Thread(runnable, "arkive-showcase-server").apply { isDaemon = true }
        }
        httpServer.executor = pool
        httpServer.createContext("/") { exchange -> exchange.use { handle(it) } }
        httpServer.start()
        server = httpServer
        executor = pool
        return httpServer.address.port
    }

    fun stop() {
        server?.stop(0)
        executor?.shutdownNow()
        server = null
        executor = null
    }

    private fun handle(exchange: HttpExchange) {
        exchange.responseHeaders.set("Cache-Control", "no-store")
        val method = exchange.requestMethod
        val file = resolve(exchange.requestURI.path.orEmpty())
        when {
            !isLoopbackHost(exchange.requestHeaders.getFirst("Host")) ->
                exchange.sendResponseHeaders(STATUS_FORBIDDEN, NO_BODY)
            method != "GET" && method != "HEAD" ->
                exchange.sendResponseHeaders(STATUS_METHOD_NOT_ALLOWED, NO_BODY)
            file == null ->
                exchange.sendResponseHeaders(STATUS_NOT_FOUND, NO_BODY)
            else -> sendFile(exchange, file, withBody = method == "GET")
        }
    }

    private fun sendFile(exchange: HttpExchange, file: File, withBody: Boolean) {
        exchange.responseHeaders.set("Content-Type", contentType(file.name))
        val length = file.length()
        if (withBody && length > 0L) {
            exchange.sendResponseHeaders(STATUS_OK, length)
            file.inputStream().use { it.copyTo(exchange.responseBody) }
        } else {
            exchange.sendResponseHeaders(STATUS_OK, NO_BODY)
        }
    }

    /** The file a decoded request path names, or null when missing or outside [root]. */
    private fun resolve(path: String): File? {
        val target = File(root, path).canonicalFile
        val inside = target == root || target.path.startsWith(root.path + File.separator)
        val file = if (target.isDirectory) File(target, "index.html") else target
        return file.takeIf { inside && it.isFile }
    }

    /**
     * DNS-rebinding guard: a hostile page whose name was re-pointed at 127.0.0.1 still sends
     * its own Host header. A missing header (HTTP/1.0) is allowed — browsers always send one.
     */
    private fun isLoopbackHost(header: String?): Boolean {
        val host = header?.trim()?.lowercase() ?: return true
        val name = if (host.startsWith("[")) host.substringBefore("]") + "]" else host.substringBefore(':')
        return name in LOOPBACK_NAMES
    }

    private fun contentType(name: String): String =
        when (name.substringAfterLast('.', "").lowercase()) {
            "html" -> "text/html; charset=utf-8"
            "js" -> "text/javascript; charset=utf-8"
            "css" -> "text/css; charset=utf-8"
            "json" -> "application/json; charset=utf-8"
            "png" -> "image/png"
            "svg" -> "image/svg+xml"
            else -> "application/octet-stream"
        }

    companion object {
        const val HOST = "127.0.0.1"

        private val LOOPBACK_NAMES = setOf("localhost", "127.0.0.1", "[::1]")
        private const val PROBE_TIMEOUT_MILLIS = 200
        private const val THREADS = 4
        private const val NO_BODY = -1L
        private const val STATUS_OK = 200
        private const val STATUS_FORBIDDEN = 403
        private const val STATUS_NOT_FOUND = 404
        private const val STATUS_METHOD_NOT_ALLOWED = 405

        /**
         * macOS and Windows let our 127.0.0.1 bind coexist with another app's wildcard or
         * ::1 listener on the same port, and `localhost` would then reach that app. A
         * connect probe catches it (and, unlike a wildcard bind, ignores TIME_WAIT sockets).
         */
        private fun listenerExists(port: Int): Boolean =
            listOf(HOST, "::1").any { address ->
                try {
                    Socket().use { it.connect(InetSocketAddress(address, port), PROBE_TIMEOUT_MILLIS) }
                    true
                } catch (_: IOException) {
                    false
                }
            }
    }
}
