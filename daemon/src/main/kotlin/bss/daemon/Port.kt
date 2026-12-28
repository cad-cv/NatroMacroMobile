// The dashboard's listening port, which opens itself again. When Tailscale reconnects, Android kills the port for good while the
// program goes on, and before Tailscale is up there is no address to listen on. Entry points: Port.accept, Port.watch.
package bss.daemon

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

class Port(private val number: Int, private val address: () -> InetAddress) : AutoCloseable {
    @Volatile internal var server: ServerSocket? = null
        private set
    @Volatile var isClosed = false
        private set
    private var before = false

    /** Waits for the next connection; null if there was none this time. */
    fun accept(): Socket? = runCatching { server?.accept() }.getOrNull() ?: null.also { Thread.sleep(200) } // a dead port fails at once, again and again

    /** Opens the port if it does not answer. Returns what to tell the user, or null if nothing changed. */
    @Synchronized fun check(): String? {
        if (isClosed || answers()) return null
        runCatching { server?.close() }
        server = null
        val a = address()
        server = ServerSocket().apply { reuseAddress = true; try { bind(InetSocketAddress(a, number), 16) } catch (e: java.io.IOException) { close(); throw e } }
        return (if (before) "the dashboard's port was gone; open again on" else "dashboard on") + " ${a.hostAddress}:${server!!.localPort}".also { before = true }
    }

    private fun answers(): Boolean {
        val s = server ?: return false
        return !s.isClosed && runCatching { Socket().use { it.connect(InetSocketAddress(s.inetAddress, s.localPort), 2000) } }.isSuccess
    }

    /** Looks every [everyMs]; the same trouble is only told once. */
    fun watch(everyMs: Long, tell: (String) -> Unit) {
        var trouble: String? = null
        while (!isClosed) {
            runCatching { check() }.onSuccess { trouble = null; it?.let(tell) }
                .onFailure { if (it.message != trouble) { trouble = it.message; tell("ERROR no dashboard for now: ${it.message}; trying again") } }
            Thread.sleep(everyMs)
        }
    }

    @Synchronized override fun close() { isClosed = true; runCatching { server?.close() } }
}
