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

    @Test fun everyPatternEndsWhereItShould() {
        for (f in File(System.getProperty("natro"), "patterns").listFiles()!!) {
            val calm = World(); val hasty = World()
            hasty.clock.ticks += { hasty.game.buffs = Buffs(haste = ((hasty.clock.now / 900_000_000) % 8).toInt(), bear = hasty.clock.now / 5_000_000_000 % 2 == 0L) }
            for (w in listOf(calm, hasty)) w.run(f.readText(), NatroVars.pattern(1.0, 3))
            if (f.name in setOf("SuperCat.ahk", "Fork.ahk")) continue // these ignore haste on purpose (hasteCap)
            assertTrue("${f.name} drifted", hypot(calm.game.x - hasty.game.x, calm.game.y - hasty.game.y) < 2)
        }
    }

    @Test fun shortFreezeDoesNotCostDistance() {
        val w = World()
        w.game.frozenFrom = w.clock.now + 1_000_000_000; w.game.frozenTo = w.game.frozenFrom + 2_000_000_000
        w.run("nm_Walk(30, FwdKey)")
        assertEquals(30.0, w.game.y, 2.3) // up to 300 ms pass before the freeze is noticed
        assertTrue(w.log.single(), "stood still" in w.log.single())
        assertTrue(w.game.held.isEmpty())
    }

    @Test fun longFreezeGivesUpAndReleasesKeys() {
        val w = World()
        w.game.frozenFrom = w.clock.now + 1_000_000_000
        assertThrows(GameStalled::class.java) { w.run("nm_Walk(30, FwdKey, RightKey)") }
        assertTrue(w.game.held.isEmpty())
    }
}
