// The bag reader against strips of real screenshots; the file name is the fill in percent, or none if the game is not on screen.
package bss.engine

import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Test

class HudTest {
    /** Cut from film: the first slot after the key, after a tap, and untouched. */
    @Test fun seesThatTheSprinklerWasUsed() {
        val files = java.io.File(javaClass.getResource("/slots")!!.toURI()).listFiles()!!
        assertEquals(7, files.size)
        for (f in files) {
            val part = javax.imageio.ImageIO.read(f)
            val px = IntArray(960 * 540)
            for (y in 0 until part.height) for (x in 0 until part.width) px[(y + 440) * 960 + x + 262] = part.getRGB(x, y)
            assertEquals(f.name, f.name.startsWith("used"), Hud.slotUsed(Frame(960, 540, px, 0)))
        }
    }

    private fun frame(f: File): Frame {
        val strip = ImageIO.read(f)
        val px = IntArray(960 * 540)
        for (y in 0 until strip.height) for (x in 0 until strip.width) px[(y + 30) * 960 + x + 470] = strip.getRGB(x, y)
        return Frame(960, 540, px, 0)
    }

    @Test fun realScreens() {
        for (f in File(javaClass.getResource("/bars")!!.toURI()).listFiles()!!.sorted()) {
            val frame = frame(f)
            assertEquals(f.name, !f.name.startsWith("none"), Hud.visible(frame))
            if (Hud.visible(frame)) assertEquals(f.name, f.name.substringBefore('.').substringBefore('-').toDouble(), Hud.bag(frame) * 100, 1.0)
        }
    }

    /** Fill and color of the bar, from nm_backpackPercent in Natro's background.ahk. */
    private val colors = listOf(0 to 0x41FF86, 25 to 0x4BF280, 35 to 0x55E37A, 50 to 0x69C66D, 60 to 0x7BAD62, 65 to 0x859E5C, 70 to 0x908F55,
        75 to 0x9C7E4E, 80 to 0xA96C46, 90 to 0xC44637, 100 to 0xF70017)

    private fun color(percent: Int): Int {
        val (a, b) = colors.zipWithNext().first { percent <= it.second.first }
        fun mix(x: Int, y: Int) = x + (y - x) * (percent - a.first) / (b.first - a.first)
        return (0xFF shl 24) or (mix(a.second.r, b.second.r) shl 16) or (mix(a.second.g, b.second.g) shl 8) or mix(a.second.b, b.second.b)
    }

    /** The bar painted at every fill in Natro's colors. */
    @Test fun everyFill() {
        val base = frame(File(javaClass.getResource("/bars/0.png")!!.toURI()))
        for (percent in 0..100) {
            val px = base.pixels.copyOf()
            for (x in 533 until 533 + 185 * percent / 100) for (y in 33..56) px[y * 960 + x] = color(percent)
            val f = Frame(960, 540, px, 0)
            assertEquals(true, Hud.visible(f))
            assertEquals(percent / 100.0, Hud.bag(f), 0.015)
        }
    }

    @Test fun readsPastDamageButNotAcrossAnEmptyStretch() {
        val f = frame(File(javaClass.getResource("/bars/0.png")!!.toURI()))
        for (y in 54..56) for (x in 533..717) {
            if (y == 55 || x == 548 || x in 632..643) continue
            f.pixels[y * 960 + x] = color(55)
        }
        f.pixels[57 * 960 + 515] = 0
        assertEquals(true, Hud.visible(f))
        assertEquals(0.54, Hud.bag(f), 0.01)
        val rows = Hud.BAR_ROWS
        val strip = Frame(960, 540, f.pixels.copyOfRange(960 * rows.first, 960 * (rows.last + 1)), 0, rows.first)
        assertEquals(true, Hud.visible(strip))
        assertEquals(Hud.bag(f), Hud.bag(strip), 0.0)
        f.pixels.fill(0xFFBBBBBB.toInt())
        assertEquals(false, Hud.visible(f))
        for (y in 54..56) for (x in 533..717) f.pixels[y * 960 + x] = 0xFF2070FF.toInt()
        assertEquals(false, Hud.visible(f))
    }

    @Test fun redMessageBehindTheLastHotbarSlot() {
        val f = Frame(960, 540, IntArray(960 * 540), 0)
        fun paint(xs: IntRange, ys: IntRange) {
            for (y in ys) for (x in xs) f.pixels[y * 960 + x] = 0xFFC9291E.toInt()
        }
        paint(695..945, 500..501)
        assertEquals(false, Hud.refused(f))
        paint(695..945, 502..516)
        assertEquals(true, Hud.refused(f))
        paint(640..959, 430..520)
        assertEquals(false, Hud.refused(f))
    }

    @Test fun aFrozenOrCoveredPictureCannotConfirmAnAction() {
        val clock = FakeClock()
        val game = FakeBeeSwarm(clock)
        game.place = FakeBeeSwarm.Place.FIELD
        game.appear(0)
        val stale = object : Eyes by game { override fun ageMs() = 600L }
        assertEquals(null, stale.clearFrame(clock))
        assertEquals(false, Hud.waitFor(stale, clock, 200, Hud::visible))
        game.popup = true
        val popup = game.frame()
        popup.pixels[34 * 960 + 560] = -1
        assertEquals(true, Hud.popup(popup))
        assertEquals(null, game.clearFrame(clock))
        val until = clock.ms() + 300
        val stutter = object : Eyes by game { override fun ageMs() = if (clock.ms() < until) 600L else 10L }
        game.popup = false
        assertEquals(true, stutter.clearFrame(clock)?.let(Hud::visible))
    }

    @Test fun knowsWhenTheCameraLooksAwayFromTheHive() {
        for (f in java.io.File(javaClass.getResource("/hive")!!.toURI()).listFiles()!!) for (night in listOf(1, 3)) {
            val strip = javax.imageio.ImageIO.read(f)
            val px = IntArray(960 * 540)
            for (y in 0 until strip.height) for (x in 0 until strip.width) strip.getRGB(x, y).let {
                px[(y + 290) * 960 + x + 180] = (it.r / night shl 16) or (it.g / night shl 8) or it.b / night }
            if (f.name.startsWith("away")) assertEquals("${f.name} night $night", 0.0, Hud.comb(Frame(960, 540, px, 0)), 0.0)
        }
        // Clone 1 on 2026-12-31. Every 4th pixel, as the check samples them. In the first of these it walked the wrong way, into a shop.
        for (f in java.io.File(javaClass.getResource("/comb")!!.toURI()).listFiles()!!) for (night in listOf(1, 3)) {
            val im = javax.imageio.ImageIO.read(f)
            val px = IntArray(960 * 540)
            for (y in 0 until im.height) for (x in 0 until im.width) im.getRGB(x, y).let {
                px[(y * 4 + 150) * 960 + x * 4 + 130] = (it.r / night shl 16) or (it.g / night shl 8) or it.b / night }
            val comb = Hud.comb(Frame(960, 540, px, 0))
            println("${f.name} night $night: $comb")
            assertEquals("${f.name} night $night: $comb", f.name.startsWith("away"), Hud.facesAway(Frame(960, 540, px, 0)))
        }
    }

    @Test fun solidBlueAndRedScenesDoNotLookLikeButtonsOrCooldowns() {
        val f = Frame(960, 540, IntArray(960 * 540) { 0xFF253776.toInt() }, 0)
        assertEquals(false, Hud.menu(f))
        assertEquals(false, Hud.respawnQuestion(f))
        f.pixels.fill(0xFFC03020.toInt())
        assertEquals(false, Signs.cooldown(f))
    }

    @Test fun knowsRobloxsMenuAndTheRespawnQuestion() {
        for (f in java.io.File(javaClass.getResource("/menu")!!.toURI()).listFiles()!!) {
            val strip = javax.imageio.ImageIO.read(f)
            val px = IntArray(960 * 540)
            for (y in 0 until strip.height) for (x in 0 until strip.width) px[(y + 180) * 960 + x] = strip.getRGB(x, y)
            val frame = Frame(960, 540, px, 0)
            assertEquals(f.name, f.name.startsWith("menu") to f.name.startsWith("dialog"), Hud.menu(frame) to Hud.respawnQuestion(frame))
        }
    }
}
