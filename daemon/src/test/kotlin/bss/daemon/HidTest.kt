// PC tests for the byte layouts the kernel expects and for option checks.
package bss.daemon

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class HidTest {
    private fun report(vararg keys: String) = HidReport.of(keys.map { Keys.hid(Keys.canonical(it)) }).map { it.toInt() and 0xFF }

    @Test fun reports() {
        assertEquals(listOf(0, 0, 0x1A, 0, 0, 0, 0, 0), report("w"))
        assertEquals(listOf(2, 0, 0x04, 0x07, 0, 0, 0, 0), report("a", "SHIFT", "d"))
        assertEquals(listOf(0, 0, 0x36, 0x37, 0, 0, 0, 0), report(",", "."))
        assertEquals(List(8) { 0 }, report())
        assertThrows(IllegalArgumentException::class.java) { report("1", "2", "3", "4", "5", "6", "7") }
        assertThrows(IllegalArgumentException::class.java) { Keys.canonical("nope") }
    }

    @Test fun uhidCreate2() {
        val e = Uhid.create2("kbd", "port:1", byteArrayOf(9, 8, 7))
        assertEquals(283, e.size)
        assertEquals("kbd", String(e, 4, 3))
        assertEquals("port:1", String(e, 132, 6))
        assertArrayEquals(byteArrayOf(3, 0, 6, 0), e.copyOfRange(260, 264)) // little endian: size, bus
        assertArrayEquals(byteArrayOf(9, 8, 7), e.copyOfRange(280, 283))
    }

    @Test fun options() {
        val o = Options("a.one a.two --hold-ms 500 --inject --no-walk".split(" "))
        assertEquals(listOf("a.one", "a.two"), o.packages)
        assertEquals(500, o.holdMs)
        assertEquals(listOf("a.one"), Options(listOf("a.one")).packages)
        for (bad in listOf("a.one a.two a.three", "a.one a.one", "a.one a.two --nope", "a.one a.two --out /sdcard", "a.one a.two --dpi x"))
            assertThrows(bad, IllegalArgumentException::class.java) { Options(bad.split(" ")) }
    }

    @Test fun heldKeysArePressedAgain() {
        val file = java.io.File.createTempFile("sent", ".log").apply { deleteOnExit() }
        val got = ArrayList<String>()
        val k = object : Keyboard(SentLog(file), 1) {
            override fun send(key: String, down: Boolean, held: Set<String>) { got += "$key $down" }
            override fun close() = Unit
        }
        k.pressAgain()
        k.set("W", true); k.set("SHIFT", true); got.clear()
        k.pressAgain()
        assertEquals(listOf("W false", "SHIFT false", "W true", "SHIFT true"), got)
        assertEquals(listOf("W", "SHIFT"), k.heldKeys())
    }

    @Test fun stickPointsWhereTheKeysDo() {
        assertEquals(0f to -70f, Stick.offset(setOf("W"), 70f))
        assertEquals(70f to 0f, Stick.offset(setOf("D"), 70f))
        assertEquals(0f to 0f, Stick.offset(setOf("A", "D"), 70f))
        val (x, y) = Stick.offset(setOf("A", "S"), 70f)
        assertEquals(70.0, Math.hypot(x.toDouble(), y.toDouble()), 0.1)
        assertEquals(-x, y, 0f)
    }
}
