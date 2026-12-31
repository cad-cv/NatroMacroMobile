// Walking must end where the script says, whatever happens to the speed on the way.
package bss.engine

import bss.ahk.Interpreter
import bss.ahk.NatroVars
import bss.ahk.Parser
import java.io.File
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class WalkTest {
    private class World(moveSpeed: Double = 28.0) {
        val clock = FakeClock()
        val speed = Speed(moveSpeed)
        val game = FakeGame(clock, speed)
        val log = ArrayList<String>()
        val host = ScriptHost(clock, game, game, speed, {}, log::add) { game.buffs }
        fun run(src: String, vars: Map<String, Any> = NatroVars.path(3, 50, "cannon")) = Interpreter(host, vars).run(Parser.parse(src))
    }

    @Test fun natroSpeedFormula() {
        assertEquals(listOf(28.0, false, false), Speed(28.0).let { listOf(it.base, it.hastyGuard, it.giftedHasty) })
        assertEquals(listOf(28.0, true, false), Speed(30.8).let { listOf(it.base, it.hastyGuard, it.giftedHasty) })
        assertEquals(listOf(28.0, false, true), Speed(32.2).let { listOf(it.base, it.hastyGuard, it.giftedHasty) })
        assertEquals(listOf(28.0, true, true), Speed(35.42).let { listOf(it.base, it.hastyGuard, it.giftedHasty) })
        assertEquals(42.0, Speed(28.0).now(Buffs(haste = 5)), 1e-9)
        assertEquals(28.0, Speed(28.0).now(Buffs(haste = 5), hasteCap = 10), 1e-9)
        assertEquals((28 + 14) * 2 * 1.2 * 1.25, Speed(28.0).now(Buffs(coconutHaste = true, bear = true, hastePlus = true, oil = true, smoothie = true)), 1e-9)
    }

    @Test fun hasteChangingOnTheWay() {
        val w = World()
        w.clock.ticks += { w.game.buffs = Buffs(haste = ((w.clock.now / 700_000_000) % 11).toInt()) }
        w.run("nm_Walk(60, FwdKey)\nnm_Walk(20, RightKey)")
        assertEquals(60.0, w.game.y, 0.6)
        assertEquals(20.0, w.game.x, 0.6)
    }

    @Test fun thePineTreePathsRunThrough() {
        for (name in listOf("gtf-pinetree-dully", "wf-pinetree-dully", Field.named("Pine Tree").home)) {
            val w = World()
            val from = w.clock.now
            w.run(File(System.getProperty("natro"), "paths/$name.ahk").readText())
            assertTrue("$name: ${w.log} ${w.game.held}", w.log.isEmpty() && w.game.held.isEmpty())
            assertTrue("$name took ${(w.clock.now - from) / 1e9} s", (w.clock.now - from) / 1e9 in 5.0..40.0)
        }
    }

    @Test fun everyPatternEndsWhereItShould() {
        for (f in File(System.getProperty("natro"), "patterns").listFiles()!!) {
            val calm = World(); val hasty = World()
            hasty.clock.ticks += { hasty.game.buffs = Buffs(haste = ((hasty.clock.now / 900_000_000) % 8).toInt(), bear = hasty.clock.now / 5_000_000_000 % 2 == 0L) }
            for (w in listOf(calm, hasty)) w.run(f.readText(), NatroVars.pattern(1.0, 3))
            if (f.name in setOf("SuperCat.ahk", "Fork.ahk")) continue // these ignore haste on purpose (hasteCap)
            assertTrue("${f.name} drifted", hypot(calm.game.x - hasty.game.x, calm.game.y - hasty.game.y) < 2)
        }
    }

    @Test fun watchingDuringRestKeepsTheScriptDeadline() {
        val w = World()
        val start = w.clock.ms()
        var looks = 0
        w.host.watch = { looks++; w.clock.sleep(10) }
        w.run("Sleep 10000")
        assertTrue("watched $looks times", looks in 45..50)
        assertEquals(10_000L, w.clock.ms() - start)
        w.run("Sleep 100")
        assertEquals(10_100L, w.clock.ms() - start)
    }

    /** 9 to 20 pictures a second, never even; each shows up [lagMs] after the game has begun with a later one. */
    private fun slow(seed: Int, told: Boolean = true, lagMs: LongRange = 2L..18L) = World().apply {
        val dice = kotlin.random.Random(seed)
        game.pace = generateSequence { dice.nextLong(50_000_000, 110_000_000) }.iterator()
        game.behind = 1 + seed % 2
        game.lagNs = { dice.nextLong(lagMs.first, lagMs.last + 1) * 1_000_000 }; game.told = told; game.buffs = Buffs(haste = 5)
        clock.sleep(500)
    }

    @Test fun slowGameDoesNotDrift() {
        var before = 0.0; var now = 0.0
        for (f in File(System.getProperty("natro"), "patterns").listFiles()!!.sorted()) {
            val calm = World(); calm.game.buffs = Buffs(haste = 5)
            repeat(5) { calm.run(f.readText(), NatroVars.pattern(1.0, 3)) }
            fun off(told: Boolean, lagMs: LongRange) = kotlin.math.sqrt((1..6).map { seed ->
                val w = slow(seed, told, lagMs)
                repeat(5) { w.run(f.readText(), NatroVars.pattern(1.0, 3)) }
                w.clock.sleep(500)
                hypot(calm.game.x - w.game.x, calm.game.y - w.game.y).let { it * it }
            }.average())
            for (lag in listOf(2L..18L, 30L..45L)) {
                val tiles = off(true, lag)
                assertTrue("${f.name} drifted $tiles tiles in five laps", tiles < 2)
                now += tiles; before += off(false, lag)
            }
        }
        assertTrue("$now tiles, $before without knowing the pictures", now < before / 3)
    }

    @Test fun keysOfOneWalkGoDownTogether() {
        val w = World()
        w.run("nm_Walk(5, LeftKey, FwdKey)\nnm_Walk(5, BackKey, LeftKey)")
        val downs = w.game.keys.filter { it.second.startsWith("+") }.map { it.first }
        assertEquals(downs[2], downs[3])
    }

    @Test fun slowGameSeesEveryTap() {
        val turns = "Send \"{\" RotRight \" 4}\"\nSleep 500\nSend \"{\" RotLeft \" 2}{\" ZoomOut \" 3}\""
        assertTrue(slow(1, told = false).apply { run(turns) }.game.missed.isNotEmpty())
        assertEquals(emptyList<String>(), slow(1).apply { run(turns) }.game.missed)
    }

    @Test fun shortFreezeDoesNotCostDistance() {
        val w = World()
        w.game.frozenFrom = w.clock.now + 1_000_000_000; w.game.frozenTo = w.game.frozenFrom + 2_000_000_000
        w.run("nm_Walk(30, FwdKey)")
        assertEquals(30.0, w.game.y, 0.3)
        assertTrue(w.log.single(), "stood still" in w.log.single())
        assertTrue(w.game.held.isEmpty())
    }

    @Test fun hasteSeenLateDoesNotCostDistance() {
        val clock = FakeClock()
        val speed = Speed(35.42)
        val game = FakeGame(clock, speed)
        var seen = Buffs()
        val changes = ArrayList<Pair<Long, Buffs>>()
        clock.ticks += { if (changes.isNotEmpty() && clock.now - changes[0].first >= 300_000_000) seen = changes.removeAt(0).second }
        fun haste(n: Int) { game.buffs = Buffs(haste = n); changes += clock.now to game.buffs }
        val host = ScriptHost(clock, game, game, speed, {}, {}, 300) { seen }
        haste(10)
        val start = clock.now
        clock.ticks += { if (game.buffs.haste == 10 && clock.now - start > 1_500_000_000) haste(0) }
        clock.sleep(500)
        Interpreter(host, NatroVars.path(3, 50, "cannon")).run(Parser.parse("nm_Walk(26, BackKey)"))
        assertEquals(-26.0, game.y, 0.5) // 2.6 tiles short without the correction
    }

    @Test fun longFreezeGivesUpAndReleasesKeys() {
        val w = World()
        w.game.frozenFrom = w.clock.now + 1_000_000_000
        assertThrows(GameStalled::class.java) { w.run("nm_Walk(30, FwdKey, RightKey)") }
        assertTrue(w.game.held.isEmpty())
    }
}
