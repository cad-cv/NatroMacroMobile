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
        assertEquals(13, files("/honey").size)
        for (f in files("/honey")) assertEquals(f.name, f.name.removeSuffix(".png").toLongOrNull(), Honey.read(frame(f, 262, 36)))
    }

    /** A counter as Roblox draws it, made from the letter shapes: the more digits, the smaller, with the button over the first one. [light]: what shines through the button. */
    private fun drawn(number: String, size: Double, commas: Boolean, light: Int): Frame {
        val shapes = javaClass.getResourceAsStream("/honey.txt")!!.reader().readLines().drop(1).chunked(11).map { r -> List(10) { y -> List(15) { r[y + 1][it].digitToInt(16) / 15.0 } } }
        val sum = Array(540) { DoubleArray(960) }
        val fine = 8
        for (py in 41 * fine until 57 * fine) for (px in 278 * fine until 400 * fine) {
            val x = (px + 0.5) / fine; val y = (py + 0.5) / fine
            var left = 278.1
            for ((i, c) in number.withIndex()) {
                if (i > 0 && (number.length - i) % 3 == 0) {
                    if (commas && x in left + 1.2 * size..left + 3.0 * size && y in 41.6 + 7.5 * size..41.6 + 11 * size) sum[y.toInt()][x.toInt()] += 1.0 / (fine * fine)
                    left += 4.4 * size
                }
                val gx = (x - left) / (7.5 * size) * 15; val gy = (y - 41.6) / (9 * size) * 10
                if (gx >= 0 && gx < 15 && gy >= 0 && gy < 10) sum[y.toInt()][x.toInt()] += shapes[c.digitToInt()][gy.toInt()][gx.toInt()] / (fine * fine)
                left += 7.5 * size
            }
        }
        val pixels = IntArray(960 * 540) { i ->
            val x = i % 960; val ink = sum[i / 960][x]
            val yellow = if (x <= 283) -3 + 11 * ink + light else 110 * ink
            val red = (100 + yellow.toInt()).coerceIn(0, 255)
            if (x <= 283) ((20 + yellow.toInt()) shl 16) or (20 shl 8) or 20 else (red shl 16) or (100 shl 8) or 100
        }
        return Frame(960, 540, pixels, 0)
    }

    /** Spending honey changes the count of digits at any time. No real picture has 13 digits or fewer than 11 yet, so these are drawn. */
    @Test fun readsAnyCountOfDigits() {
        val random = java.util.Random(7)
        for (digits in 4..15) for (size in if (digits <= 10) listOf(1.11, 1.2) else listOf(106.2 / (digits * 7.5 + (digits - 1) / 3 * 4.4)).let { it + it[0] * 0.96 }) repeat(4) {
            val number = (1 + random.nextInt(9)).toString() + (1 until digits).joinToString("") { random.nextInt(10).toString() }
            // Without commas a part of the number has a gap behind it and must not pass for the whole.
            for (commas in listOf(true, false)) { val look = Honey.look(drawn(number, size, commas, random.nextInt(40))); assertEquals("$digits digits, size $size: ${look.why}", number.toLong(), look.number) }
        }
    }

    @Test fun aBigChangeHasToBeSeenThreeTimes() {
        val c = HoneyCheck()
        assertFalse(c.believe(3_511_000_000_000)); assertTrue(c.believe(3_511_200_000_000))
        assertTrue("usual", c.believe(3_530_000_000_000))
        assertFalse("one wrong digit", c.believe(8_530_000_000_000)); assertTrue(c.believe(3_531_000_000_000))
        assertFalse(c.believe(8_530_000_000_000)); assertFalse("another wrong digit", c.believe(351_000_000_000)); assertTrue(c.believe(3_532_000_000_000))
        assertFalse("honey spent", c.believe(32_000_000_000)); assertFalse(c.believe(33_500_000_000)); assertTrue(c.believe(35_000_000_000))
        assertEquals(35_000_000_000, c.last)
    }

    @Test fun whatWasNotReadIsAGap() {
        val h = Hourly(t0); h.status(t0, "gathering in Pine Tree")
        h.honey(t0, 3_426_000_000_000); h.honey(t0 + 420, 3_511_000_000_000)
        val r = h.finish(t0 + 425, next = false)
        assertEquals(2, r.known); assertTrue("no made-up flat line", r.perSecond.all { it == null }); assertEquals(8.5e10, r.earned!!, 1.0)
        h.honey(t0 + 480, 3_517_000_000_000); h.honey(t0 + 540, 20_000_000_000) // spent
        val s = h.finish(t0 + 3600)
        assertEquals(mapOf(7 to 1e8, 8 to -3_497_000_000_000 / 60.0), s.perSecond.withIndex().filter { it.value != null }.associate { it.index to it.value })
        assertEquals("the truth after spending is kept", 2e10, s.honey!!.last(), 0.0)
        h.honey(t0 + 3660, 30_000_000_000)
        assertNull("the hour before ended without a reading", h.finish(t0 + 3700, next = false).perSecond[0])
    }

    @Test fun everyMinuteGetsOneReading() {
        val h = Hourly(t0 + 31); h.status(t0 + 31, "gathering in Pine Tree")
        var before: Int? = null
        for (t in 0 until 3600 step 6) { val m = h.minute(t0 + 31 + t); if (m != before) { h.honey(t0 + 31 + t, 1_000_000_000L + t); before = m } }
        assertEquals((0..60).toSet(), h.finish(t0 + 3631).read)
        h.status(t0 + 3700, "joining the game"); assertNull(h.minute(t0 + 3710))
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

    /** Real rows; the file name says which field was boosted and how often it was extended. */
    @Test fun seesWhichFieldIsBoosted() {
        val all = files("/boosted")
        assertEquals(5, all.size)
        for (f in all) {
            val (field, times) = f.name.removeSuffix(".png").split("-")
            val expected = if (field == "none") emptyMap() else mapOf(BuffIcons.ofField(field) to times.take(1).toDouble())
            assertEquals(f.name, expected, BuffIcons.read(frame(f, 0, 80)).filterKeys { it in BuffIcons.FIELDS })
        }
    }

    /** Every field, new and nearly over, with the gold as light and as dark as in the game, over a bright and a dark meadow. */
    @Test fun tellsAllFieldsApart() {
        val rows = javaClass.getResource("/fields_boosted.txt")!!.readText().trim().lines().drop(1).chunked(28)
        assertEquals(Field.all.values.map { BuffIcons.ofField(it.name) }.toSet(), rows.map { BuffIcons.ofField(it[0]) }.toSet())
        for (full in listOf(0, 14, 24)) for (shift in listOf(-20, 0, 20)) for (meadow in listOf(0x50b43c, 0x0a1e12, 0xffffff)) for (r in rows) {
            val px = IntArray(960 * 540) { meadow }
            for (y in 0 until 27) for (x in 0 until 27) {
                val p = r[1 + y].substring(x * 6, x * 6 + 6).toIntOrNull(16) ?: if (y >= full) 0xccb94e else continue
                fun c(v: Int) = (v + shift).coerceIn(0, 255)
                px[(80 + y) * 960 + 300 + x] = (c(p.r) shl 16) or (c(p.g) shl 8) or c(p.b)
            }
            assertEquals("${r[0]} $full $shift ${meadow.toString(16)}", mapOf(BuffIcons.ofField(r[0]) to 1.0), BuffIcons.read(Frame(960, 540, px, 0)))
        }
    }

    @Test fun theReportListsBoostedFields() {
        val h = Hourly(t0)
        h.status(t0, "gathering in Pine Tree")
        for (t in 0 until 3600 step 6) h.sample(t0 + t, 0.5, if (t in 600..1500) mapOf("field-bamboo" to if (t < 1200) 1.0 else 2.0) else if (t > 3000) mapOf("field-pinetree" to 1.0) else emptyMap(), null)
        val r = h.finish(t0 + 3600, next = false)
        assertEquals(listOf("Bamboo", "Pine Tree"), r.boosted)
        assertEquals(151, r.buffs.getValue("field-bamboo").values.count { it > 0 })
        assertTrue(Hourly(t0).finish(t0 + 3600).boosted.isEmpty())
    }

    /** Solid while it charges, faded with a red time otherwise; the others next to it look much alike. */
    @Test fun seesThePopStarCharging() {
        assertEquals(5, files("/star").size)
        for (f in files("/star")) assertEquals(f.name, f.name.startsWith("charging"), BuffIcons.popStarCharging(frame(f, 262, 420)))
    }

    private val t0 = 1_800_000_000L / 3600 * 3600

    @Test fun anHour() {
        val h = Hourly(t0)
        h.status(t0, "joining the game")
        h.status(t0, "gathering in Pine Tree")
        h.status(t0 + 1800, "making honey")
        h.status(t0 + 1900, "making honey from the balloon")
        h.status(t0 + 2400, "harvested the Tacky Planter")
        h.status(t0 + 2500, "used the Glue Dispenser")
        h.status(t0 + 2600, "used the Blue Field Booster")
        h.honey(t0, 1_000_000_000); h.honey(t0 + 1800, 1_600_000_000)
        h.honey(t0 + 3599, 4_600_000_000)
        h.sample(t0 + 60, 0.5, mapOf("focus" to 10.0), null); h.sample(t0 + 66, null, null, null); h.sample(t0 + 1806, 0.1, emptyMap(), null)
        assertFalse(h.over(t0 + 3599)); assertTrue(h.over(t0 + 3600))
        val r = h.finish(t0 + 3600)
        assertEquals(61, r.honey!!.size)
        assertEquals(1.3e9, r.honey!![15], 1.0); assertEquals(3.1e9, r.honey!![45], 1.0)
        assertEquals(3.6e9, r.earned!!, 1.0); assertEquals(3.6e9, r.average!!, 1.0); assertNull(r.change)
        assertEquals(listOf(1800, 600, 1200), Doing.entries.map(r::time))
        assertEquals("a covered icon keeps its number", 10.0, r.mean("focus"), 0.0)
        assertEquals(mapOf("Total Boss Kills" to 0, "Total Vic Kills" to 0, "Total Bug Kills" to 0, "Total Planters" to 1, "Quests Done" to 0, "Disconnects" to 0), r.stats.associate { it.name to it.total })

        h.honey(t0 + 7000, 5_600_000_000)
        val next = h.finish(t0 + 7200)
        assertEquals(1e9, next.earned!!, 1.0); assertFalse(next.up); assertEquals(-37, next.change); assertEquals(4.6e9, next.sessionHoney!!, 1.0)
        assertEquals(0, next.stats[3].lately); assertEquals(1, next.stats[3].total)
        assertEquals("the graph of 12 hours moves on", 4.6e9, next.half[165]!!, 1.0)
        assertEquals("still busy with the last thing of the hour before", 3600, next.time(Doing.OTHER))
    }

    /** The user wants whole hours only: after a restart or a disconnect the hour begins at 0. */
    @Test fun aDisconnectStartsTheHourAgain() {
        val h = Hourly(t0 + 1000)
        assertNull(h.status(t0 + 1000, "joining the game"))
        h.status(t0 + 1050, "claiming a hive")
        assertNull(h.status(t0 + 1100, "making honey"))
        assertEquals("in the game since then", t0 + 1100, h.start)
        for (m in 0..30) h.honey(t0 + 1100 + m * 60, 1_000_000_000L + m * 10_000_000)
        val part = h.status(t0 + 2960, "joining the game")!!
        assertEquals(1860, Doing.entries.sumOf(part::time)); assertEquals(3e8, part.earned!!, 1.0)
        assertNull("a second try", h.status(t0 + 3100, "joining the game"))
        assertFalse("no report while it is away", h.over(t0 + 9000))
        h.sample(t0 + 3200, 1.0, mapOf("focus" to 9.0), null)
        h.status(t0 + 3500, "traveling to Pine Tree")
        for (m in 0..60) h.honey(minOf(t0 + 3500 + m * 60, t0 + 7099), 2_000_000_000L + m * 10_000_000)
        assertFalse(h.over(t0 + 7099)); assertTrue(h.over(t0 + 7100))
        val r = h.finish(t0 + 7103)
        assertEquals(t0 + 3500, r.start); assertEquals(3600, Doing.entries.sumOf(r::time)); assertEquals(6e8, r.earned!!, 1.0); assertEquals(61, r.known)
        assertEquals("all of it is in the graph", 6e8, r.perSecond.sumOf { it!! } * 60, 1.0)
        assertEquals("nothing from before", 0.0, r.mean("focus"), 0.0); assertEquals(1, r.stats.last().lately)
        assertEquals("the session goes on", 1.6e9, r.sessionHoney!!, 1.0); assertEquals(6100L, r.sessionTimes.values.sum())
        assertEquals("the next hour joins without a gap", t0 + 7100, h.start)
        assertTrue("away for nine minutes is a gap in the graph of 12 hours", r.half.takeLast(26).any { it == null } && r.half.last() != null)
    }

    @Test fun aLookInTheMiddleChangesNothing() {
        val h = Hourly(t0 + 600); h.honey(t0 + 660, 5_000_000_000); h.honey(t0 + 1200, 6_000_000_000)
        val a = h.finish(t0 + 1200, next = false)
        val b = h.finish(t0 + 1200, next = false)
        assertEquals(a.earned!!, b.earned!!, 0.0); assertEquals(600, a.sessionSeconds); assertEquals(600, a.time(Doing.OTHER))
        val late = Hourly(t0); late.honey(t0 + 10, 1_000_000_000); late.honey(t0 + 190, 1_000_001_000); late.finish(t0 + 200); late.honey(t0 + 7100, 2_000_000_000)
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
        assertEquals("18:15:34", Hourly.duration(65_734)); assertEquals("34m 56s", Hourly.left(2096)); assertEquals("1h 2m 3s", Hourly.left(3723)); assertEquals("9s", Hourly.left(9))
    }

    /** Read by eye. */
    private companion object { val ICONS = listOf(
        "{babylove=1.0, balloonaura=2.0, blessing=39.0, bloat=6.0, blueboost=10.0, bombcombo=1.0, clock=5.0, focus=7.0, melody=1.0}",
        "{babylove=1.0, balloonaura=1.0, blessing=39.0, bloat=6.0, blueboost=10.0, bombcombo=3.0, clock=5.0, field-bamboo=2.0, focus=1.0}",
        "{blessing=24.0, blueboost=10.0, bombcombo=7.0, clock=5.0, focus=5.0, redboost=2.0}",
        "{babylove=1.0, balloonaura=2.0, blessing=24.0, blueboost=10.0, bombcombo=10.0, clock=5.0, focus=8.0, melody=1.0}",
        "{babylove=1.0, balloonaura=1.0, blessing=24.0, blueboost=5.0, bombcombo=3.0, clock=5.0, inspire=1.0}",
        "{babylove=1.0, balloonaura=2.0, blessing=24.0, blueboost=10.0, bombcombo=10.0, clock=5.0, field-bamboo=1.0, focus=2.0, melody=1.0}",
        "{bloat=6.0, blueboost=10.0, bombcombo=10.0}",
        "{babylove=1.0, balloonaura=1.0, bloat=6.0, blueboost=10.0}", // really x3, but its number cannot be read while the icon bounces
        "{babylove=1.0, balloonaura=1.0, blessing=19.0, bloat=6.0, bombcombo=10.0}") } // the boost is just bouncing, so it is smaller; Reporter looks twice
}
