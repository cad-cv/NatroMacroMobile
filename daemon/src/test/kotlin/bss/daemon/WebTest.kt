// PC tests for the dashboard's request parser and address rules.
package bss.daemon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class WebTest {
    private fun read(s: String) = readRequest(s.byteInputStream())

    @Test fun requests() {
        val r = read("POST /cmd?id=1&w=480 HTTP/1.1\r\nx-ToKeN: abc\r\nContent-Length: 5\r\n\r\nhello")!!
        assertEquals(listOf("POST", "/cmd", "480", "abc", "hello"), listOf(r.method, r.path, r.query["w"], r.token, r.body))
        assertNull(read(""))
        for (bad in listOf("GET /\r\n\r\n", "GET / HTTP/1.1\r\nA: b", "POST / HTTP/1.1\r\nContent-Length: 99999\r\n\r\n",
            "POST / HTTP/1.1\r\nContent-Length: -1\r\n\r\n", "POST / HTTP/1.1\r\nContent-Length: 9\r\n\r\nabc", "GET /" + "a".repeat(5000)))
            assertThrows(bad.take(40), IllegalStateException::class.java) { read(bad) }
    }

    @Test fun everyFileOfThePageIsServed() {
        fun text(path: String) = checkNotNull(javaClass.getResource(FILES.getValue(path).resource)) { path }.readText()
        for (path in FILES.keys) text(path)
        val used = Regex("(?:src=\"|href=\"|url\\()(/[\\w.]+)").findAll(text("/") + text("/style.css")).map { it.groupValues[1] }.toSet()
        assertEquals(FILES.keys - "/", used)
    }

    @Test fun commandsOfTheDashboard() {
        assertTrue("panel" in WebServer.ALLOWED)
        assertFalse(listOf("stop", "shot", "code", "play").any { it in WebServer.ALLOWED })
    }

    @Test fun addresses() {
        fun ip(a: Int, b: Int) = byteArrayOf(a.toByte(), b.toByte(), 1, 1)
        assertTrue(isTailscale(ip(100, 64)) && isTailscale(ip(100, 127)))
        assertFalse(isTailscale(ip(100, 63)) || isTailscale(ip(100, 128)) || isTailscale(ip(192, 168)))
        for (ok in listOf("tailscale", "127.0.0.1", "192.168.1.5", "100.111.1.2")) Options(listOf("a.b", "c.d", "--web", ok))
        for (bad in listOf("0.0.0.0", "8.8.8.8", "::", "example.com", "10.1.2"))
            assertThrows(bad, IllegalArgumentException::class.java) { Options(listOf("a.b", "c.d", "--web", bad)) }
    }
}
