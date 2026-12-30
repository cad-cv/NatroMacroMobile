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
            val ending = if (listOf("last", "gone", "fading", "after").any { it in f.name }) maxOf(expected.haste, 1).let { if ("after" in f.name) 10 else it } else 0
            BuffReader.read(Frame(960, 540, px, 0), ending).let { if (it != expected) wrong += "${f.name} read as ${it.haste}" }
            val rows = px.copyOfRange(BuffReader.ROWS.first * 960, (BuffReader.ROWS.last + 1) * 960)
            val covered = f.nameWithoutExtension in setOf("0-hive", "0-tapbox", "0-stop", "0-logo1", "0-logo2")
            assertEquals(f.name, covered, BuffReader.covered(Frame(960, 540, px, 0)))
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

    @Test fun aCoveredRowStillShowsHasteOnTheLeft() {
        val clock = FakeClock()
        val tracker = BuffTracker(clock)
        val f = frame("0-stop")
        val haste = frame("10-made")
        for (y in BuffReader.ROWS) for (x in 0..26) f.pixels[y * 960 + x] = haste[495 + x, y]
        assertEquals(true, BuffReader.covered(f))
        assertEquals(10, tracker.read(f).haste)
        tracker.see(Buffs(haste = 10))
        clock.sleep(500)
        assertEquals(10, tracker.read(frame("0-stop")).haste)
        clock.sleep(21_000)
        assertEquals(0, tracker.read(frame("0-stop")).haste)
    }

    @Test fun dimmerIconRowsKeepTheirStacks() {
        for (file in File(javaClass.getResource("/buffs")!!.toURI()).listFiles()!!.sorted()) for (round in listOf(0.0, 0.5)) {
            val name = file.nameWithoutExtension
            if (listOf("last", "fading", "gone").any { it in name }) continue
            val f = frame(name)
            for (i in 80 * 960 until 107 * 960) {
                val p = f.pixels[i]
                f.pixels[i] = ((p.r * 0.927 + round).toInt() shl 16) or ((p.g * 0.927 + round).toInt() shl 8) or (p.b * 0.927 + round).toInt()
            }
            assertEquals(name, Buffs(haste = name.substringBefore('-').toInt()), BuffReader.read(f))
        }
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

    /** An icon that is used up counts for a moment after a clear one; grey rock in the same place does not. */
    @Test fun followsHasteToItsEnd() {
        val clock = FakeClock()
        val tracker = BuffTracker(clock)
        assertEquals(0, tracker.read(frame("6-last2")).haste)
        assertEquals(6, tracker.read(frame("6-made")).haste)
        clock.sleep(2000)
        assertEquals(6, tracker.read(frame("6-last2")).haste)
        assertEquals(0, tracker.read(frame("0-gone1")).haste)
        clock.sleep(1500)
        assertEquals(0, tracker.read(frame("6-last2")).haste)
    }

    @Test fun followsHasteToItsEndOverBubbles() {
        val clock = FakeClock()
        val tracker = BuffTracker(clock)
        assertEquals(10, tracker.read(frame("10-made")).haste)
        for (n in 1..4) { clock.sleep(400); assertEquals("10-fading$n", 10, tracker.read(frame("10-fading$n")).haste) }
        for (n in 1..2) assertEquals("0-after$n", 0, tracker.read(frame("0-after$n")).haste)
    }

    /** The icon is hidden long before haste ends, and at the hive a sign covers it for a minute: then the clock counts. */
    @Test fun hasteEndsByTheClock() {
        val clock = FakeClock()
        val tracker = BuffTracker(clock)
        fun look(name: String) { tracker.see(tracker.read(frame(name))); clock.sleep(25) }
        repeat(20) { look("10-made") }
        assertEquals(1.0, BuffReader.left(frame("10-made")), 0.3)
        val time = (BuffReader.left(frame("10-made")) * 20_000).toLong()
        assertEquals(true, time > 5000)
        clock.sleep(time - 2000)
        repeat(20) { look("0-gone1") }
        assertEquals("not over yet", 10, tracker.current.haste)
        clock.sleep(60_000)
        look("0-gone1")
        assertEquals("the first picture after a pause counts at once", 0, tracker.current.haste)
    }

    private fun frame(name: String): Frame {
        val strip = ImageIO.read(javaClass.getResource("/buffs/$name.png"))
        val px = IntArray(960 * 540)
        for (y in 0 until strip.height) for (x in 0 until strip.width) px[(y + 78) * 960 + x] = strip.getRGB(x, y)
        return Frame(960, 540, px, 0)
    }
}
