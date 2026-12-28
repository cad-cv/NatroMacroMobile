// Finds adbd's ports on this phone: wireless debugging picks a new one every time. Entry point: Ports.open.
package bss.viewer

import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

object Ports {
    const val HOME = "127.0.0.1"

    fun answers(host: String, port: Int, ms: Int) = runCatching { Socket().use { it.connect(InetSocketAddress(host, port), ms) } }.isSuccess

    /** Every open port in [range] on this phone. A closed port refuses at once, so this takes a few seconds. */
    fun open(range: IntRange = 30000..60999): List<Int> {
        val pool = Executors.newFixedThreadPool(32)
        try {
            return range.chunked(500).map { part -> pool.submit<List<Int>> { part.filter { answers(HOME, it, 200) } } }.flatMap { it.get() }
        } finally { pool.shutdown(); pool.awaitTermination(1, TimeUnit.SECONDS) }
    }
}
