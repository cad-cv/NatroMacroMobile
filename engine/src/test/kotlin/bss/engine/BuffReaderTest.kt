// The haste reader against real buff rows; the file name starts with the stacks. "made" = a real icon with a real counter pasted on.
package bss.engine

import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Test

class BuffReaderTest {
    @Test fun realRows() {
        val wrong = ArrayList<String>()
        for (f in File(javaClass.getResource("/buffs")!!.toURI()).listFiles()!!.sorted()) {
            val strip = ImageIO.read(f)
            val px = IntArray(960 * 540)
            for (y in 0 until strip.height) for (x in 0 until strip.width) px[(y + 78) * 960 + x] = strip.getRGB(x, y)
            val expected = Buffs(haste = f.name.substringBefore('-').toInt())
            BuffReader.read(Frame(960, 540, px, 0)).let { if (it != expected) wrong += "${f.name} read as ${it.haste}" }
            val rows = px.copyOfRange(BuffReader.ROWS.first * 960, (BuffReader.ROWS.last + 1) * 960)
            assertEquals(f.name, false, BuffReader.covered(Frame(960, 540, px, 0)))
            assertEquals(f.name, BuffReader.read(Frame(960, 540, px, 0)), BuffReader.read(Frame(960, 540, rows, 0, BuffReader.ROWS.first)))
        }
        assertEquals(emptyList<String>(), wrong)
    }

    /** A sign lies over the icons; the haste from before it counts. */
    @Test fun aSignHidesTheIcons() {
        val strip = ImageIO.read(javaClass.getResource("/buffs-covered.png"))
        val px = IntArray(960 * 540)
        for (y in 0 until strip.height) for (x in 0 until strip.width) px[(y + 78) * 960 + x] = strip.getRGB(x, y)
        assertEquals(true, BuffReader.covered(Frame(960, 540, px, 0)))
    }

    @Test fun ignoresBouncingIcons() {
        val clock = FakeClock()
        val tracker = BuffTracker(clock)
        fun see(haste: Int, ms: Long) = (0 until ms step 25).count { clock.sleep(25); tracker.see(Buffs(haste = haste)) }
        assertEquals(1, see(1, 500))
        assertEquals(0, see(0, 100) + see(1, 200) + see(0, 250) + see(1, 50) + see(2, 100))
        assertEquals(1, tracker.current.haste)
        assertEquals(1, see(2, 400))
        assertEquals(1, see(0, 400))
        assertEquals(0, tracker.current.haste)
    }
}
