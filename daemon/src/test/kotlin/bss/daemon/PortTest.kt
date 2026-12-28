// PC tests for the dashboard's port: it must come back after Android killed it, and wait for an address.
package bss.daemon

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.concurrent.thread

class PortTest {
    private val home = InetAddress.getByName("127.0.0.1")
    private fun freePort() = java.net.ServerSocket(0).use { it.localPort }
    private fun reaches(port: Int) = runCatching { Socket().use { it.connect(InetSocketAddress(home, port), 500) } }.isSuccess

    @Test fun opensAgainAfterItsPortDied() {
        val n = freePort()
        Port(n) { home }.use { p ->
            assertEquals("dashboard on 127.0.0.1:$n", p.check())
            assertNull(p.check()) // it answers, so nothing to do
            p.server!!.close()
            assertTrue(!reaches(n))
            assertTrue(p.check()!!.startsWith("the dashboard's port was gone"))
            assertTrue(reaches(n))
        }
    }

    @Test fun waitsForAnAddressAndServesAfterwards() {
        val n = freePort()
        var there = false
        val told = java.util.Collections.synchronizedList(ArrayList<String>())
        val p = Port(n) { if (there) home else error("Tailscale is not connected") }
        val watcher = thread { p.watch(50) { told += it } }
        Thread.sleep(400)
        assertEquals(1, told.size) // told once, not every time
        there = true
        val end = System.nanoTime() + 5_000_000_000
        while (!reaches(n) && System.nanoTime() < end) Thread.sleep(50)
        assertTrue(reaches(n))
        assertNotNull(p.accept())
        p.close()
        watcher.join(2000)
        assertTrue(!watcher.isAlive && !reaches(n))
    }
}
