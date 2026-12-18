package com.infinum.arkive.plugin.services

import java.io.File
import java.net.BindException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ShowcaseServerTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var root: File
    private lateinit var server: ShowcaseServer
    private var port = 0

    private val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x00, 0x01)

    @Before
    fun setUp() {
        root = folder.newFolder("showcase")
        File(root, "index.html").writeText("<html>arkive</html>")
        File(root, "arkive-showcase.json").writeText("{}")
        File(root, "app.js").writeText("console.log('arkive')")
        File(root, "sample/images").mkdirs()
        File(root, "sample/images/shot.png").writeBytes(pngBytes)
        File(root, "a b.png").writeBytes(pngBytes)
        File(folder.root, "secret.txt").writeText("secret")

        server = ShowcaseServer(root, 0)
        port = server.start()
    }

    @After
    fun tearDown() {
        server.stop()
    }

    @Test
    fun rootServesIndex() {
        val connection = get("/")
        assertEquals(200, connection.responseCode)
        assertEquals("<html>arkive</html>", connection.inputStream.readBytes().decodeToString())
        assertTrue(connection.contentType.startsWith("text/html"))
    }

    @Test
    fun jsonHasJsonContentType() {
        val connection = get("/arkive-showcase.json")
        assertEquals(200, connection.responseCode)
        assertTrue(connection.contentType.startsWith("application/json"))
    }

    @Test
    fun nestedPngIsServed() {
        val connection = get("/sample/images/shot.png")
        assertEquals(200, connection.responseCode)
        assertEquals("image/png", connection.contentType)
        assertArrayEquals(pngBytes, connection.inputStream.readBytes())
    }

    @Test
    fun jsHasJavascriptContentType() {
        assertTrue(get("/app.js").contentType.startsWith("text/javascript"))
    }

    @Test
    fun missingFileIs404() {
        assertEquals(404, get("/nope.json").responseCode)
    }

    @Test
    fun traversalIsRejected() {
        // Raw socket: HTTP clients normalise `..` before sending, which would test nothing.
        assertTrue(rawStatusLine("/../secret.txt").contains(" 404 "))
        assertTrue(rawStatusLine("/%2e%2e/secret.txt").contains(" 404 "))
    }

    @Test
    fun queryStringIsIgnored() {
        val connection = get("/index.html?v=2")
        assertEquals(200, connection.responseCode)
        assertEquals("<html>arkive</html>", connection.inputStream.readBytes().decodeToString())
    }

    @Test
    fun encodedPathIsDecoded() {
        assertEquals(200, get("/a%20b.png").responseCode)
    }

    @Test
    fun responsesAreNotCached() {
        assertEquals("no-store", get("/").getHeaderField("Cache-Control"))
    }

    @Test
    fun postIsRejected() {
        val connection = open("/")
        connection.requestMethod = "POST"
        assertEquals(405, connection.responseCode)
    }

    @Test
    fun secondServerOnSamePortFailsToBind() {
        assertThrows(BindException::class.java) {
            ShowcaseServer(root, port).start()
        }
    }

    @Test
    fun stopReleasesThePort() {
        server.stop()
        val again = ShowcaseServer(root, port)
        try {
            assertEquals(port, again.start())
        } finally {
            again.stop()
        }
    }

    @Test
    fun portHeldByAWildcardListenerIsRefused() {
        // macOS/Windows let a specific-address bind coexist with another app's wildcard
        // listener, so `localhost` would silently reach the other app.
        ServerSocket().use { other ->
            other.bind(InetSocketAddress(0))
            assertThrows(BindException::class.java) {
                ShowcaseServer(root, other.localPort).start()
            }
        }
    }

    @Test
    fun foreignHostIsRejected() {
        // DNS rebinding: a page on evil.example resolved to 127.0.0.1 sends its own Host.
        assertTrue(rawStatusLine("/", host = "evil.example").contains(" 403 "))
        assertTrue(rawStatusLine("/", host = "evil.example:$port").contains(" 403 "))
    }

    @Test
    fun loopbackHostsAreAccepted() {
        assertTrue(rawStatusLine("/", host = "localhost:$port").contains(" 200 "))
        assertTrue(rawStatusLine("/", host = "127.0.0.1").contains(" 200 "))
        assertTrue(rawStatusLine("/", host = "[::1]:$port").contains(" 200 "))
    }

    private fun open(path: String): HttpURLConnection =
        URL("http://${ShowcaseServer.HOST}:$port$path").openConnection() as HttpURLConnection

    private fun get(path: String): HttpURLConnection =
        open(path)

    private fun rawStatusLine(path: String, host: String = "localhost"): String =
        Socket(ShowcaseServer.HOST, port).use { socket ->
            socket.getOutputStream().write("GET $path HTTP/1.1\r\nHost: $host\r\nConnection: close\r\n\r\n".toByteArray())
            socket.getInputStream().bufferedReader().readLine()
        }
}
