// The phone must feed the model exactly what it learned from: the numbers here come from scripts/tokens/net.py for the same picture.
package bss.engine

import java.io.File
import java.nio.FloatBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TokenPictureTest {
    @Test fun shrinksLikeTheTraining() {
        val f = Frame(960, 540, IntArray(960 * 540) { (it * 7919 and 0xFFFFFF) or (0xFF shl 24) }, 0)
        val to = FloatBuffer.allocate(640 * 288 * 3)
        TokenPicture.shrink(f, to)
        assertEquals(0, to.remaining())
        fun at(y: Int, x: Int) = FloatArray(3) { to[(y * 640 + x) * 3 + it] }
        for ((place, color) in mapOf((0 to 0) to floatArrayOf(205f, 34.5625f, 59.75f), (0 to 1) to floatArrayOf(205f, 80.5f, 178.25f), (1 to 0) to floatArrayOf(187f, 34.75f, 107.75f),
            (17 to 33) to floatArrayOf(161f, 36f, 98.25f), (287 to 639) to floatArrayOf(147f, 96f, 69.25f))) assertArrayEquals("$place", color, at(place.first, place.second), 1e-3f)
        assertEquals(70475522.4375, (0 until to.capacity()).sumOf { to[it].toDouble() }, 0.01)
    }

    @Test fun findsLikeTheTraining() {
        val h = FloatArray(36 * 80 * 5) { if (it % 5 >= 3) 0.5f else 0f }
        fun set(y: Int, x: Int, k: Int, v: Float) { h[(y * 80 + x) * 5 + k] = v }
        set(4, 10, 1, .9f); set(4, 11, 1, .7f); set(5, 30, 2, .6f); set(5, 30, 0, .4f); set(35, 79, 0, .8f); set(20, 20, 2, .2f); set(4, 10, 3, .25f); set(4, 10, 4, .75f)
        assertEquals(listOf("B 0.9 123.0 165.0", "C 0.6 366.0 174.0", "A 0.8 954.0 534.0"),
            TokenPicture.find(FloatBuffer.wrap(h), listOf("A", "B", "C")).map { "${it.kind} ${"%.1f".format(java.util.Locale.ROOT, it.score)} ${it.x} ${it.y}" })
    }

    @Test fun readsMeasuredViews() {
        val views = View.read("# tilt, shift lock, pitch, distance, focus, side\n0 0 32.0 24.0 2.5 0.0\n\n4 1 60 20 2.5 1.75 # Kettle\n")
        assertEquals(setOf(0 to false, 4 to true), views.keys)
        assertEquals(0.0, View(32.0, 24.0, 2.5).ground(480.0, 200.0)!!.second - views.getValue(0 to false).ground(480.0, 200.0)!!.second, 1e-9)
        for (bad in listOf("0 0 32 24 2.5", "0 0 x 24 2.5 0", "0 0 0 24 2.5 0")) assertThrows(bad, IllegalArgumentException::class.java) { View.read(bad) }
    }

    @Test fun theLabelPageKnowsEveryKind() {
        val page = File(System.getProperty("natro")).resolve("../../scripts/tokens/label.html").readText()
        assertEquals(TokenKind.all.keys.toList(), page.substringAfter("const KINDS = [").substringBefore("]").split(",").map { it.trim(' ', '\'') })
    }
}
