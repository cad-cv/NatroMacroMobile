// PC test for reading rows straight out of a screen buffer.
package bss.daemon

import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenTest {
    @Test fun rowsAfterSomeoneElseReadTheBuffer() {
        val stride = 5 * 4 // three pixels and two of padding
        val b = ByteBuffer.allocateDirect(stride * 4)
        for (y in 0 until 4) for (x in 0 until 5) b.put(byteArrayOf(y.toByte(), x.toByte(), 0x77, -1)) // R, G, B, A
        assertEquals(0, b.remaining()) // as copyPixelsFromBuffer leaves it
        val expected = IntArray(6) { i -> (0xFF shl 24) or ((2 + i / 3) shl 16) or ((i % 3) shl 8) or 0x77 }
        repeat(2) { assertArrayEquals(expected, readRows(b, stride, 3, 2..3)) }
        assertEquals(b.limit(), b.position()) // and leaves it alone
    }
}
