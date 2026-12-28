// The honey counter and the buff icons against strips of real screenshots, and the sums behind the hourly report.
package bss.engine

import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HourlyTest {
    private fun frame(f: File, left: Int, top: Int): Frame {
        val part = ImageIO.read(f)
        val px = IntArray(960 * 540)
        for (y in 0 until part.height) for (x in 0 until part.width) px[(y + top) * 960 + x + left] = part.getRGB(x, y)
        return Frame(960, 540, px, 0)
    }
    private fun files(dir: String) = File(javaClass.getResource(dir)!!.toURI()).listFiles()!!.sorted()

    /** The first digit is under Roblox's button in all of them. The file name is the number, read by eye with the contrast turned up. */
    @Test fun readsTheHoneyUnderTheHeadphones() {
        assertEquals(11, files("/honey").size)
        for (f in files("/honey")) assertEquals(f.name, f.name.removeSuffix(".png").toLongOrNull(), Honey.read(frame(f, 262, 36)))
    }

    @Test fun aStripIsEnough() {
        val whole = frame(files("/honey").first(), 262, 36)
        val rows = Honey.ROWS
        assertEquals(174_469_922_137, Honey.read(Frame(960, rows.count(), whole.pixels.copyOfRange(rows.first * 960, (rows.last + 1) * 960), 0, rows.first)))
        assertTrue(Honey.agree(174_469_922_137, 174_600_000_000)); assertFalse(Honey.agree(174_469_922_137, 114_469_922_137))
    }

    @Test fun seesTheBuffs() {
        val found = files("/icons").map { BuffIcons.read(frame(it, 0, 80)).toSortedMap().toString() }
        assertEquals(ICONS.joinToString("\n"), found.joinToString("\n"))
    }

    private val t0 = 1_800_000_000L / 3600 * 3600

    @Test fun anHour() {
        val h = Hourly(t0)
        h.status(t0, "gathering in Pine Tree")
        h.status(t0 + 1800, "making honey")
        h.status(t0 + 1900, "making honey from the balloon")
        h.status(t0 + 2400, "harvested the Tacky Planter")
        h.status(t0 + 2500, "used the Glue Dispenser")
        h.status(t0 + 2600, "used the Blue Field Booster")
        h.honey(t0, 1_000_000_000); h.honey(t0 + 1800, 1_600_000_000); h.honey(t0 + 1860, 60_000_000) // a lost digit
        h.honey(t0 + 3599, 4_600_000_000)
        h.sample(t0 + 60, 0.5, mapOf("focus" to 10), null); h.sample(t0 + 66, null, null, null); h.sample(t0 + 1806, 0.1, emptyMap(), null)
        assertFalse(h.over(t0 + 3599)); assertTrue(h.over(t0 + 3600))
        val r = h.finish(t0 + 3600)
        assertEquals(61, r.honey!!.size)
        assertEquals(1.3e9, r.honey!![15], 1.0); assertEquals(3.1e9, r.honey!![45], 1.0)
        assertEquals(3.6e9, r.earned!!, 1.0); assertEquals(3.6e9, r.average!!, 1.0); assertNull(r.change)
        assertEquals("all of it is in the graph", 3.6e9, r.perSecond.sum() * 60, 1.0)
        assertEquals(listOf(1800, 600, 1200), Doing.entries.map(r::time))
        assertEquals("a covered icon keeps its number", 10.0, r.mean("focus"), 0.0)
        assertEquals(mapOf("Planters" to 1, "Boosters" to 1, "Deaths" to 0, "Problems" to 0, "Joins" to 0), r.stats.associate { it.name to it.total })

        h.honey(t0 + 7000, 5_600_000_000)
        val next = h.finish(t0 + 7200)
        assertEquals(1e9, next.earned!!, 1.0); assertFalse(next.up); assertEquals(-37, next.change); assertEquals(4.6e9, next.sessionHoney!!, 1.0)
        assertEquals(0, next.stats[0].lately); assertEquals(1, next.stats[0].total)
        assertEquals("the graph of 12 hours moves on", 4.6e9, next.half[165]!!, 1.0)
        assertEquals("still busy with the last thing of the hour before", 3600, next.time(Doing.OTHER))
    }

    @Test fun aLookInTheMiddleChangesNothing() {
        val h = Hourly(t0 + 600); h.honey(t0 + 660, 5_000_000_000); h.honey(t0 + 1200, 6_000_000_000)
        val a = h.finish(t0 + 1200, next = false)
        val b = h.finish(t0 + 1200, next = false)
        assertEquals(a.earned!!, b.earned!!, 0.0); assertEquals(600, a.sessionSeconds); assertEquals(600, a.time(Doing.OTHER))
        val late = Hourly(t0 + 3400); late.honey(t0 + 3410, 1_000_000_000); late.honey(t0 + 3590, 1_000_001_000); late.finish(t0 + 3600); late.honey(t0 + 7100, 2_000_000_000)
        assertNull("nothing to compare with after 200 seconds", late.finish(t0 + 7200).change)
        assertNull("no honey was ever read", Hourly(t0).finish(t0 + 3600).earned)
    }

    @Test fun theWebhookLinkIsCheckedAndSecret() {
        val o = Options.find("WebhookLink") { null }
        for (good in listOf("https://discord.com/api/webhooks/123/a-B_c", "https://ptb.discord.com/api/v10/webhooks/1/x", "https://discordapp.com/api/webhooks/1/x")) assertEquals(good, o.check(good))
        for (bad in listOf("https://discord.com.evil.net/api/webhooks/1/secretcode", "http://discord.com/api/webhooks/1/secretcode", "https://discord.com/api/webhooks/1/secretcode?x=1 2"))
            assertFalse("an error must not repeat the link", "secretcode" in runCatching { o.check(bad) }.exceptionOrNull()!!.message!!)
        assertTrue(o.secret && Options.secret("webhooklink") && Options.secret("ServerLink") && !Options.secret("HiveSlot"))
        assertFalse("WebhookLink" in Options.copy { null } || "DiscordName" in Options.copy { null })
    }

    @Test fun numbersAsNatroWritesThem() {
        for ((n, s) in listOf(0.0 to "0", 999_949.0 to "999,949", 999_950.0 to "1.000 M", 1_234_567.0 to "1.235 M", 48_170_316_472.0 to "48.17 B", 265_359_583_758.0 to "265.4 B", 999_960_000_000.0 to "1.000 T", -2.5e9 to "-2.500 B"))
            assertEquals(s, Hourly.short(n))
        assertEquals("59m 59s", Hourly.duration(3599)); assertEquals("2h 05m", Hourly.duration(7500))
    }

    /** Read by eye. */
    private companion object { val ICONS = listOf(
        "{babylove=1, balloonaura=2, blessing=1, bloat=1, blueboost=10, bombcombo=1, clock=5, focus=7, melody=1}",
        "{babylove=1, balloonaura=1, blessing=1, bloat=1, blueboost=10, bombcombo=3, clock=5, focus=1}",
        "{blessing=1, blueboost=10, bombcombo=7, clock=5, focus=5, redboost=2}",
        "{babylove=1, balloonaura=2, blessing=1, blueboost=10, bombcombo=10, clock=5, focus=8, melody=1}",
        "{babylove=1, balloonaura=1, blessing=1, blueboost=5, bombcombo=3, clock=5, inspire=1}",
        "{babylove=1, balloonaura=2, blessing=1, blueboost=10, bombcombo=10, clock=5, focus=2, melody=1}",
        "{bloat=1, blueboost=10, bombcombo=10}",
        "{babylove=1, balloonaura=1, bloat=1, blueboost=10}", // really x3, but its number cannot be read while the icon bounces
        "{babylove=1, balloonaura=1, blessing=1, bloat=1, bombcombo=10}") } // the boost is just bouncing, so it is smaller; Reporter looks twice
}
