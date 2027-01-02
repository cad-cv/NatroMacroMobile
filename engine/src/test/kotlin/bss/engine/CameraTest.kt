// The camera row of Roblox's menu in real screenshots, and the steps that set it to Classic.
package bss.engine

import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraTest {
    private fun menu(name: String, down: Int = 0): Frame {
        val strip = ImageIO.read(javaClass.getResource("/camera/$name.png"))
        val px = IntArray(960 * 540) { 0xFF141618.toInt() }
        for (y in 0 until strip.height) for (x in 0 until strip.width) if (y + 150 + down in 150..539) px[(y + 150 + down) * 960 + x + 60] = strip.getRGB(x, y)
        return Frame(960, 540, px, 0)
    }
    private val game = Frame(960, 540, IntArray(960 * 540) { i ->
        val x = i % 960; val y = i / 960
        if (y in 33..60 && x in 475..532) 0xFFF0F0F0.toInt() else if (y in 33..57 && x in 533..717) 0xFF6E6E6E.toInt() else 0xFF101010.toInt() }, 0)

    @Test fun readsRealMenus() {
        for (down in listOf(0, 40, -30)) {
            assertEquals(Camera.Mode.FOLLOW, Camera.read(menu("follow", down))!!.mode)
            assertEquals(Camera.Mode.CLASSIC, Camera.read(menu("classic", down))!!.mode)
            assertEquals(364.0 + down, Camera.read(menu("follow", down))!!.y.toDouble(), 1.0)
        }
        for (down in listOf(0, 40, -30)) {
            assertEquals(Camera.Mode.FOLLOW, Camera.read(menu("follow-english", down))!!.mode)
            assertEquals(Camera.Mode.CLASSIC, Camera.read(menu("classic-english", down))!!.mode)
            assertEquals(325.0 + down, Camera.read(menu("follow-english", down))!!.y.toDouble(), 1.0)
        }
        for (name in listOf("other-rows", "keyboard-rows", "other-rows-english")) assertNull(name, Camera.read(menu(name)))
        assertNull(Camera.read(game))
    }

    @Test fun knowsWhichTabIsOpen() {
        fun tab(name: String) = ImageIO.read(javaClass.getResource("/camera/tab-$name.png")).let { p ->
            Frame(960, 540, IntArray(960 * 540) { i -> if (i / 960 in 146..159) p.getRGB(i % 960, i / 960 - 146) else 0 }, 0) }
        assertTrue(Camera.settingsTab(tab("settings")))
        assertFalse(Camera.settingsTab(tab("people")))
        assertFalse(Camera.settingsTab(game))
    }

    /** Roblox with its menu: [rows] drags until the camera row shows; [mode] 0 Default, 1 Classic, 2 Follow. */
    private inner class Roblox(var mode: Int, val rows: Int, val opens: Boolean = true, val flings: Boolean = false, var missTabs: Int = 0, var lost: Int = 0) : Input, Eyes {
        private var message = 0 // looks for which a message still hides the bar, as while it slides in
        var open = false
        var drags = 0
        override fun click(x: Int, y: Int) {
            if (x == 52 && lost > 0) { lost--; message = 3; return }
            if (x == 52 && opens) open = !open
            if (open && x == 306 && missTabs-- <= 0) tab = true
            if (open && shown && y in 360..368) { if (x == 417 && mode > 0) mode--; if (x == 879 && mode < 2) mode++ }
        }
        override fun drag(x1: Int, y1: Int, x2: Int, y2: Int, ms: Long) { check(open); check(tab) { "scrolled the wrong page" }; if (y2 < y1) drags++ else ups++ }
        private var ups = 0
        private var tab = false
        private val shown get() = if (flings) ups in 2..3 else drags >= rows // flings: went past the row on the way down
        override fun key(key: String, down: Boolean) = error("a key press hides the touch setting")
        override fun wheel(x: Int, y: Int, notches: Int) = error("no mouse")
        override fun hold(x: Int, y: Int, down: Boolean) = Unit
        override fun releaseAll() = Unit
        override fun ageMs() = 0L
        override fun frame() = if (!open) { if (message-- > 0) Frame(960, 540, IntArray(960 * 540), 0) else game } else menu(if (!shown) "other-rows" else if (mode == 1) "classic" else "follow").also { f ->
            for (y in 150..156) for (x in 46..393) f.pixels[y * 960 + x] = if (y in 152..154 && x in (if (tab) 221..393 else 46..217)) -1 else 0xFF141618.toInt()
            if (shown && mode == 0) for (y in 350..380) for (x in 560..740) f.pixels[y * 960 + x] = 0xFF141618.toInt() }
    }

    @Test fun setsClassicAndClosesTheMenu() {
        for (mode in 0..2) Roblox(mode, 4).let { r ->
            val said = ArrayList<String>()
            assertTrue("from $mode", Camera(FakeClock(), r, r) { said += it }.setClassic())
            assertEquals(1, r.mode)
            assertFalse(r.open)
            assertEquals("quiet if nothing is wrong", mode == 1, said.isEmpty())
        }
    }

    @Test fun goesBackUpWhenItScrolledPastTheRow() {
        val r = Roblox(2, 4, flings = true)
        assertTrue(Camera(FakeClock(), r, r) { }.setClassic())
        assertEquals(1, r.mode)
    }

    @Test fun tapsTheTabAgain() {
        val r = Roblox(2, 4, missTabs = 4)
        assertTrue(Camera(FakeClock(), r, r) { }.setClassic())
        assertEquals(1, r.mode)
    }

    /** Clone 3, 2027-01-02: a message hid the bar for a moment, the menu had not opened, and the camera stayed on Follow. */
    @Test fun aMessageIsNotTheMenu() {
        for (lost in 1..3) {
            val r = Roblox(2, 4, lost = lost)
            assertTrue("$lost", Camera(FakeClock(), r, r) { }.setClassic())
            assertEquals(1 to false, r.mode to r.open)
        }
    }

    @Test fun givesUpWithoutHarm() {
        val lost = Roblox(2, 100)
        assertFalse(Camera(FakeClock(), lost, lost) { }.setClassic())
        assertFalse("the menu is closed again", lost.open)
        val wrongTab = Roblox(2, 4, missTabs = 10)
        assertFalse(Camera(FakeClock(), wrongTab, wrongTab) { }.setClassic())
        assertEquals(0, wrongTab.drags)
        assertFalse(wrongTab.open)
        val shut = Roblox(2, 4, opens = false)
        assertFalse(Camera(FakeClock(), shut, shut) { }.setClassic())
        assertEquals(0, shut.drags)
    }
}
