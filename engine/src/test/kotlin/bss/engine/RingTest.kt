package bss.engine

import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Test

class RingTest {
    /** Real pictures of the bottom left corner (x from 0, y from 230). */
    private fun corner(f: File): Frame {
        val part = ImageIO.read(f)
        val px = IntArray(960 * 540)
        for (y in 0 until part.height) for (x in 0 until part.width) px[(y + 230) * 960 + x] = part.getRGB(x, y)
        return Frame(960, 540, px, 0)
    }

    @Test fun findsBothSticks() {
        val files = File(javaClass.getResource("/stick")!!.toURI()).listFiles()!!.sorted()
        assertEquals(7, files.size)
        for (f in files) assertEquals(f.name, when (f.name.substringBefore('-')) { "big" -> Ring.BIG; "small" -> Ring.SMALL; else -> null }, Ring.find(corner(f)))
    }
}
