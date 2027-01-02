// Cool Breeze: who uses a snowflake when, on a fake clock; and one tap on the hotbar of the fake game.
package bss.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CoolBreezeTest {
    private val clock = FakeClock(10_000_000)
    private val start = clock.ms()
    private val saved = HashMap<String, String>()
    private val stock = hashMapOf(1 to 999, 2 to 999, 3 to 999)
    private val away = HashSet<Int>()
    private val asked = HashSet<Int>()
    private val used = ArrayList<Pair<Long, Int>>() // seconds since the start, clone
    private var answer: (Int) -> String = { id ->
        clock.sleep(700)
        if (stock.getValue(id) == 0) BreezeTap.MISSED else { stock[id] = stock.getValue(id) - 1; BreezeTap.USED }
    }
    private fun timer() = CoolBreeze(clock, saved::get, saved::set, { listOf(1, 2, 3) }, { asked += it; if (it in away) { clock.sleep(2500); error("does not answer") } else null },
        { id -> asked += id; if (id in away) "away" else { used += (clock.ms() - start) / 1000 to id; answer(id) } }, { })

    private class Stop : InterruptedException()
    private fun CoolBreeze.play(seconds: Int, trouble: (Long) -> Unit = {}) {
        val end = clock.now + seconds * 1_000_000_000L
        val watch: (Long) -> Unit = { if (clock.now > end) throw Stop() else trouble((clock.ms() - start) / 1000) }
        clock.ticks += watch
        try { run() } catch (_: Stop) { } finally { clock.ticks -= watch }
    }
    private fun only(id: Int, from: Long) = used.filter { it.first > from }.let { l -> l.isNotEmpty() && l.all { it.second == id } && l.zipWithNext().all { (a, b) -> b.first - a.first == 9L } }

    @Test fun clonesTwoAndThreeTakeTurnsEveryNineSeconds() {
        timer().apply { switch(true) }.play(40)
        assertEquals(listOf(0L to 2, 9L to 3, 18L to 2, 27L to 3, 36L to 2), used)
    }

    @Test fun anHourWithoutDrift() {
        timer().apply { switch(true) }.play(3605)
        assertEquals((0L..3600L step 9).toList(), used.map { it.first })
        assertEquals("clone 1 is not even asked", setOf(2, 3), asked)
    }

    @Test fun offByDefaultAndOffMeansOff() {
        val t = timer()
        t.play(30)
        assertTrue(used.isEmpty() && !t.state().on)
        t.switch(true)
        t.play(30) { if (it >= 35 && t.state().on) t.switch(false) }
        assertEquals(listOf(30L to 2), used)
    }

    @Test fun switchingOffAndOnCostsNothingExtra() {
        val t = timer().apply { switch(true) }
        t.play(3)
        repeat(5) { t.switch(false); t.switch(true) }
        t.play(10)
        assertEquals(listOf(0L, 9L), used.map { it.first })
    }

    @Test fun theOtherOneTakesOverOnTimeWhileOneIsAway() {
        val t = timer().apply { switch(true) }
        t.play(80) { if (it == 12L) away += 3; if (it == 50L) away -= 3 }
        assertEquals("no gap", (0L..72L step 9).toList(), used.map { it.first })
        assertTrue("$used", used.filter { it.first in 18..50 }.all { it.second == 2 } && used.last { it.first <= 63 }.let { 3 in used.filter { u -> u.first > 50 }.map { u -> u.second } })
        assertTrue(t.state().troubles.isEmpty())
    }

    @Test fun goneBetweenTheQuestionAndTheTurn() {
        val t = timer().apply { switch(true) }
        t.play(20) { if (it == 8L) away += 3 }
        assertEquals("the same turn goes to the other one", listOf(0L to 2, 9L to 2, 18L to 2), used)
        assertEquals("does not answer", t.state().troubles[3])
    }

    @Test fun anEmptyCloneIsLeftOut() {
        stock[2] = 2
        val t = timer().apply { switch(true) }
        t.play(150)
        assertTrue("three tries, then only the other one: $used", used.count { it.second == 2 } == 5 && only(3, 72))
        assertTrue(t.state().on && t.state().next == 3 && t.state().troubles[2] == CoolBreeze.OUT)
    }

    @Test fun stopsWhenBothAreEmpty() {
        stock[2] = 1; stock[3] = 1
        val t = timer().apply { switch(true) }
        t.play(200)
        assertEquals("three tries each", 8, used.size)
        assertTrue(!t.state().on && "out of snowflakes" in t.state().stopped && t.state().next == null)
        assertFalse("also after a restart", timer().state().on)
        stock[2] = 9
        t.switch(true); used.clear(); t.play(5)
        assertTrue("on again after a refill", used.size == 1 && t.state().stopped == "")
    }

    @Test fun oneEmptyAndOneAwayGoesOnWaiting() {
        stock[2] = 0; away += 3
        val t = timer().apply { switch(true) }
        t.play(100) { if (it == 70L) away -= 3 }
        assertTrue("$used", t.state().on && only(3, 70))
    }

    @Test fun aSlotThatStaysDarkIsEmptyTooButLetsTheOtherOneGo() {
        val usual = answer
        answer = { if (it == 2) { clock.sleep(1500); BreezeTap.DARK } else usual(it) }
        timer().apply { switch(true) }.play(60)
        val (two, three) = used.partition { it.second == 2 }
        assertTrue("$used", two.size == 3 && three.size == 7)
    }

    @Test fun nobodyElseGoesWhenItIsNotKnownWhetherOneWasUsed() {
        var fail = true
        val usual = answer
        answer = { if (fail) { fail = false; clock.sleep(6000); error("no answer") } else usual(it) }
        timer().apply { switch(true) }.play(20)
        assertEquals(listOf(0L to 2, 9L to 3, 18L to 2), used)
    }

    @Test fun aLateTurnIsSkippedNotMadeUpFor() {
        var slow = true
        val usual = answer
        answer = { if (slow) { slow = false; clock.sleep(20_000) }; usual(it) }
        timer().apply { switch(true) }.play(40)
        assertEquals(listOf(0L to 2, 27L to 3, 36L to 2), used)
    }

    @Test fun settingsSurviveARestart() {
        timer().apply { interval("12"); choose("3"); switch(true) }
        val t = timer()
        t.play(30)
        assertEquals(listOf(0L to 3, 12L to 3, 24L to 3), used)
        assertEquals(Triple(true, 12, listOf(3)), t.state().let { Triple(it.on, it.every, it.clones) })
    }

    @Test fun changesCountAtOnce() {
        val t = timer().apply { switch(true) }
        var step = 0
        t.play(30) { if (it == 2L && step == 0) { step = 1; t.interval("20") }; if (it == 19L && step == 1) { step = 2; t.choose("2") } }
        assertEquals("clone 3 was next, but is not chosen any more", listOf(0L to 2, 20L to 2), used)
    }

    @Test fun countsDown() {
        val t = timer().apply { switch(true) }
        val seen = HashMap<Long, Pair<Int?, Long>>()
        t.play(12) { s -> seen.getOrPut(s) { t.state().let { it.next to it.leftMs / 1000 } } }
        assertEquals(listOf(3 to 7L, 3 to 1L, 2 to 7L), listOf(2L, 8L, 11L).map(seen::get))
    }

    @Test fun theMainAccountIsNeverChosen() {
        val t = timer()
        for (bad in listOf("1", "1,2", "", "4", "2,x")) assertThrows(bad, IllegalArgumentException::class.java) { t.choose(bad) }
        for (bad in listOf("4", "61", "9.5", "")) assertThrows(bad, IllegalArgumentException::class.java) { t.interval(bad) }
        saved[CoolBreeze.CLONES] = "1,2" // even if somebody edits the file
        t.switch(true); t.play(30)
        assertTrue("$used", used.isNotEmpty() && used.all { it.second == 2 } && 1 !in asked)
    }

    // --- one account's side ---
    private val game = FakeBeeSwarm(FakeClock(20_000_000)).apply { appear(0); place = FakeBeeSwarm.Place.FIELD; snowflakesShow = true; settings["CoolBreezeSlot"] = "3" }
    private val tap = BreezeTap(game.clock, game, game, game::setting)

    @Test fun oneTapOneSnowflake() {
        game.holding = true; game.key("W", true)
        assertNull(tap.trouble())
        assertEquals(BreezeTap.USED, tap.use())
        assertTrue("the macro's keys and tool stay as they are", game.snowflakes.size == 1 && game.held == setOf("W") && game.holding)
        game.place = FakeBeeSwarm.Place.HIVE; game.clock.sleep(1000)
        assertEquals("at the hive too", BreezeTap.USED, tap.use())
    }

    @Test fun anEmptySlotDoesNotReact() {
        game.snowflakesShow = false
        assertEquals(BreezeTap.MISSED to 1, tap.use() to game.snowflakes.size)
        game.snowflakeAt = Long.MAX_VALUE / 2 // dark all the time
        assertEquals("not tapped", BreezeTap.DARK to 1, tap.use() to game.snowflakes.size)
    }

    @Test fun neverTapsWhenItShouldNot() {
        fun no(why: String) { assertTrue(why, why in tap.trouble().orEmpty() && why in tap.use()) }
        assertNull(tap.trouble())
        game.place = FakeBeeSwarm.Place.HOME; no("not on screen")
        game.place = FakeBeeSwarm.Place.FIELD; game.popup = true; no("not on screen")
        game.popup = false; game.settings["TadSync"] = "Lead"; no("leading account")
        game.settings["TadSync"] = "Follow"; game.settings["CoolBreezeSlot"] = "Off"; no("no hotbar slot")
        assertTrue(game.snowflakes.isEmpty())
        assertEquals("Off", Options.find("CoolBreezeSlot") { null }.default)
        assertTrue("stays with its account", "CoolBreezeSlot" !in Options.copy { null })
    }
}
