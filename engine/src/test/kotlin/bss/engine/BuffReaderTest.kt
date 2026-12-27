// The haste reader against real buff rows; the file name starts with the stacks. "made" = a real icon with a real counter pasted on.
package bss.engine

import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Test

class BuffReaderTest {
    @Test fun realRows() {
        for (f in File(javaClass.getResource("/buffs")!!.toURI()).listFiles()!!.sorted()) {
            val strip = ImageIO.read(f)
            val px = IntArray(960 * 540)
            for (y in 0 until strip.height) for (x in 0 until strip.width) px[(y + 78) * 960 + x] = strip.getRGB(x, y)
            val expected = Buffs(haste = f.name.substringBefore('-').toInt())
            assertEquals(f.name, expected, BuffReader.read(Frame(960, 540, px, 0)))
            val rows = px.copyOfRange(BuffReader.ROWS.first * 960, (BuffReader.ROWS.last + 1) * 960)
            assertEquals(f.name, expected, BuffReader.read(Frame(960, 540, rows, 0, BuffReader.ROWS.first)))
        }
    }
}
