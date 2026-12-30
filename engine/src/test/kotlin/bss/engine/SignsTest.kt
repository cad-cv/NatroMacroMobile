// The sign reader against strips cut from real screenshots of the phone; the file name says what is on it.
package bss.engine

import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SignsTest {
    private val files = File(javaClass.getResource("/screens")!!.toURI()).listFiles()!!.sorted()

    /** Puts the strip back where it was on the 960x540 screen, on [background]. */
    private fun frame(f: File, background: Int = 0): Frame {
        val strip = ImageIO.read(f)
        val px = IntArray(960 * 540) { background }
        for (y in 0 until strip.height) for (x in 0 until strip.width) px[(y + 76) * 960 + x + 310] = strip.getRGB(x, y)
        return Frame(960, 540, px, 0)
    }

    @Test fun everyScreenshotIsReadRight() {
        assertTrue(files.size >= 11)
        for (f in files) {
            val expected = f.name.substringBefore('-').let { if (it == "none") emptySet() else setOf(Sign.valueOf(it)) }
            println(f.name + Sign.entries.joinToString("") { " %s=%.2f".format(it, Signs.score(frame(f), it)) })
            val full = frame(f)
            val rows = Signs.ROWS
            val strip = Frame(960, 540, full.pixels.copyOfRange(rows.first * 960, (rows.last + 1) * 960), 0, rows.first)
            assertEquals(f.name, expected, Signs.read(full))
            assertEquals(f.name, expected, Sign.entries.filter { Signs.sees(strip, it) }.toSet())
            assertEquals(f.name, Signs.prompt(full), Signs.prompt(strip))
            assertEquals(f.name, expected, Sign.entries.filter { Signs.score(frame(f), it) >= 0.85 }.toSet())
        }
    }

    /** Includes the blue cannon while the sign is still sliding in. */
    @Test fun theTapBoxMeansThereIsSomethingToPress() {
        for (f in files) for (background in listOf(0, -1)) {
            val action = listOf("CLAIM_HIVE", "RED_CANNON", "BLUE_CANNON", "MAKE_HONEY", "STOP_MAKING").any(f.name::startsWith)
            assertEquals(f.name, action, Signs.prompt(frame(f, background)))
        }
    }

    @Test fun settledSignsCoverTheBuffRow() {
        for (file in files) {
            val sign = !file.name.startsWith("none") || file.name == "none-cooldown.png"
            assertEquals(file.name, sign, BuffReader.covered(frame(file)))
        }
    }

    @Test fun redSignWithoutTapBoxIsACooldown() {
        for (f in files) for (background in listOf(0, -1)) assertEquals(f.name, f.name == "none-cooldown.png", Signs.cooldown(frame(f, background)))
    }

    @Test fun popupIsRecognized() {
        for (f in files) for (background in listOf(0, -1, 0xFF272930.toInt())) { // the strips start below the top of the pop-up
            val above = frame(f, background)
            assertEquals(f.name, f.name == "none-popup.png" && background == 0xFF272930.toInt(), Hud.popup(above))
        }
    }

    @Test fun plainScreensHaveNoSigns() {
        for (c in listOf(0, -1, 0xFF4B87C9.toInt())) assertEquals(emptySet<Sign>(), Signs.read(Frame(960, 540, IntArray(960 * 540) { c }, 0)))
        for (c in listOf(0, -1, 0xFF909095.toInt())) assertEquals(false, Signs.prompt(Frame(960, 540, IntArray(960 * 540) { c }, 0)))
    }
}
