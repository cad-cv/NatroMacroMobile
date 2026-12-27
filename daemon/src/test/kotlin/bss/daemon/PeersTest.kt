// PC tests for accounts on other phones: the peers file. The rest needs Android's JSON and runs in scripts/level2.py.
package bss.daemon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PeersTest {
    @Test fun readsThePeersFile() {
        val l = Peer.parse("# my phone\n100.64.1.2:8720 abc 1\n\n100.64.1.2:8720 abc 2\n", 3)
        assertEquals(listOf(3 to 1, 4 to 2), l.map { it.id to it.there })
        assertEquals(emptyList<Peer>(), Peer.parse("", 3))
        for (bad in listOf("100.64.1.2:8720 abc", "8.8.8.8:80 abc 1", "100.64.1.2 abc 1", "100.64.1.2:8720 abc 0", "example.com:80 abc 1"))
            assertThrows(bad, IllegalArgumentException::class.java) { Peer.parse(bad, 3) }
    }
}
