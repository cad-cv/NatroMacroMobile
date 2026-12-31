// AI gather: it picks up what it should, and the pattern must not notice: every step aside ends where it began.
package bss.engine

import bss.ahk.Interpreter
import bss.ahk.NatroVars
import bss.ahk.Parser
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TokensTest {
    private class Token(val kind: String, val x: Double, val y: Double, val real: Boolean = true) // studs from the start
    private val view = View(30.0, 25.0, 2.5)

    /** The tiny top-down game with tokens in it, and a model that looks four times a second and answers late. */
    private inner class World(vararg settings: Pair<String, String>, off: Boolean = false, private val model: Boolean = true) : TokenEyes {
        val clock = FakeClock()
        val speed = Speed(28.0)
        val game = FakeGame(clock, speed)
        val host = ScriptHost(clock, game, game, speed, {}, {}) { game.buffs }
        val lying = ArrayList<Token>()
        val got = ArrayList<Token>()
        val notes = ArrayList<String>()
        var delayMs = 150L
        var lookMs = 15L // what one look at the screen costs in Macro.gather
        var measured = { tilt: Int -> tilt == 0 }
        private val own = mapOf("AIGather" to if (off) "0" else "1") + settings
        private val past = ArrayDeque<DoubleArray>() // time, x, y, heading
        private val looks = ArrayDeque<Sight>()
        private val session = object : Session {
            override fun setting(name: String) = own[name]
            override fun save(name: String, value: String) = Unit
            override fun script(folder: String, name: String) = ""
            override fun join(public: Boolean) = Unit
            override fun now() = clock.now / 1_000_000_000
            override fun status(text: String) { notes += text }
        }
        val tokens = Tokens(clock, this, session, host.trail)

        init {
            var next = 0L
            clock.ticks += {
                val x = game.x * 4; val y = game.y * 4
                lying.filter { it.real && hypot(it.x - x, it.y - y) < 3.5 }.forEach { lying -= it; got += it }
                past.addLast(doubleArrayOf(clock.now.toDouble(), x, y, game.heading.toDouble()))
                while (past.size > 60) past.removeFirst() // what the screen shows is 60 ms old
                if (model && clock.now >= next) {
                    next = clock.now + 250_000_000
                    val (_, px, py, h) = past.first()
                    val at = Spot(0, px, py, h.toInt())
                    looks.addLast(Sight(clock.now, lying.mapNotNull { t ->
                        val (right, forward) = at.toCamera(t.x - px, t.y - py)
                        view.screen(right, forward)?.takeIf { (sx, sy) -> sx in 0.0..959.0 && sy in 0.0..539.0 }?.let { (sx, sy) -> Seen(t.kind, 0.9, sx - 10, sy - 10, sx + 10, sy + 10) }
                    }))
                }
            }
        }

        override fun sight(): Sight? {
            while (looks.size > 1 && clock.now - looks[1].nanos >= delayMs * 1_000_000) looks.removeFirst()
            return looks.firstOrNull()?.takeIf { clock.now - it.nanos >= delayMs * 1_000_000 }
        }
        override fun view(tilt: Int, shiftLock: Boolean) = view.takeIf { measured(tilt) }

        /** One lap, watched like in Macro.gather. */
        fun lap(source: String, vars: Map<String, Any> = NatroVars.pattern(1.0, 3), anchored: Boolean = true): World {
            val on = tokens.start(false, anchored, false)
            host.watch = { clock.sleep(lookMs) }
            if (on) host.aside = tokens::aside
            try { Interpreter(host, vars + NatroVars.path(3, 50, "cannon")).run(Parser.parse(source)) } finally { host.watch = null; host.aside = null }
            assertTrue("${game.held}", game.held.isEmpty())
            return this
        }
    }

    private fun pattern(name: String) = File(System.getProperty("natro"), "patterns/$name.ahk").readText()

    @Test fun viewWorksBothWays() {
        for ((right, forward) in listOf(0.0 to 0.0, 10.0 to 20.0, -15.0 to 5.0, 6.0 to -12.0)) {
            val (x, y) = view.screen(right, forward)!!
            val (r, f) = view.ground(x, y)!!
            assertTrue("$right $forward -> $r $f", abs(r - right) < 1e-6 && abs(f - forward) < 1e-6)
        }
        assertNull("the sky", View(10.0, 25.0, 2.5).ground(480.0, 0.0))
        assertTrue("further up is further away", view.screen(0.0, 20.0)!!.second < view.screen(0.0, 5.0)!!.second)
    }

    @Test fun eightDirectionsReachEveryPlace() {
        for (r in -20..20 step 4) for (f in -20..20 step 4) {
            var x = 0.0; var y = 0.0
            for ((keys, studs) in Aside(r.toDouble(), f.toDouble()).legs()) {
                val part = studs / if (keys.size == 2) kotlin.math.sqrt(2.0) else 1.0
                for (k in keys) when (k) { "W" -> y += part; "S" -> y -= part; "D" -> x += part; "A" -> x -= part }
            }
            assertTrue("$r $f ended at $x $y", hypot(x - r, y - f) < 1.5)
        }
    }

    @Test fun picksUpATokenAndFinishesTheWalk() {
        val w = World().apply { lying += Token("Haste", 7.0, 60.0) }.lap("nm_Walk(30, FwdKey)")
        assertEquals(1, w.got.size)
        assertEquals(1, w.tokens.steps)
        assertEquals(0.0, w.game.x, 0.2)
        assertEquals(30.0, w.game.y, 0.2)
    }

    /** The character walks on while we look at the screen. (Over 25 ms at the very end of a walk it always overshoots, with or without tokens.) */
    @Test fun slowLooksDoNotCostDistance() {
        for (ms in listOf(5L, 20L)) {
            val w = World().apply { lookMs = ms; for (y in 20..100 step 20) lying += Token("Haste", 7.0, y.toDouble()) }.lap("nm_Walk(30, FwdKey)")
            assertTrue("${w.tokens.steps} steps", w.tokens.steps >= 2)
            assertEquals("$ms ms", 30.0, w.game.y, 0.05)
        }
    }

    /** Every pattern with tokens all over the field, calm and with haste that keeps changing. */
    @Test fun everyPatternEndsWhereItWouldWithoutTokens() {
        var steps = 0
        for (f in File(System.getProperty("natro"), "patterns").listFiles()!!.sorted()) for (hasty in listOf(false, true)) {
            fun World.haste() = apply { if (hasty) clock.ticks += { game.buffs = Buffs(haste = ((clock.now / 900_000_000) % 8).toInt()) } }
            if (hasty && f.name in setOf("SuperCat.ahk", "Fork.ahk")) continue // these ignore haste on purpose, so time changes their way
            val plain = World(off = true).haste().lap(f.readText())
            val w = World().haste()
            for (x in -100..100 step 14) for (y in -100..100 step 14) w.lying += Token("Focus", x + 0.5, y + 0.5)
            w.lap(f.readText())
            steps += w.tokens.steps
            val off = hypot(plain.game.x - w.game.x, plain.game.y - w.game.y)
            assertTrue("${f.name} hasty=$hasty: $off tiles off after ${w.tokens.steps} steps aside", off < 0.4)
            assertEquals(f.name, plain.game.heading, w.game.heading)
        }
        assertTrue("only $steps steps aside", steps > 100)
    }

    @Test fun findsTokensAfterTheCameraHasTurned() {
        val w = World().apply { lying += Token("Melody", 40.0, 7.0) }.lap("Send \"{\" RotRight \" 2}\"\nSleep 500\nnm_Walk(20, FwdKey)") // now forward is to the right
        assertEquals(1, w.got.size)
        assertEquals(20.0, w.game.x, 0.2)
        assertEquals(0.0, w.game.y, 0.2)
    }

    @Test fun theMostImportantTokenComesFirst() {
        val near = Token("Honey", -5.0, 50.0); val far = Token("TokenLink", 7.5, 50.0)
        assertEquals("TokenLink", World().apply { lying += listOf(near, far) }.lap("nm_Walk(30, FwdKey)").got.first().kind)
        assertEquals("Honey", World("TokenPriorityTokenLink" to "Low", "TokenPriorityHoney" to "High").apply { lying += listOf(near, far) }.lap("nm_Walk(30, FwdKey)").got.first().kind)
    }

    @Test fun leavesTokensThatAreIgnoredTooFarOrOnTheWay() {
        fun steps(token: Token, vararg settings: Pair<String, String>, anchored: Boolean = true, source: String = "Sleep 10000") =
            World(*settings).apply { lying += token }.lap(source, anchored = anchored).tokens.steps
        assertEquals("allowed", 1, steps(Token("Haste", 10.0, 6.0)))
        assertEquals("ignored", 0, steps(Token("Haste", 10.0, 6.0), "TokenPriorityHaste" to "Ignore"))
        assertEquals("unknown to us", 0, steps(Token("Nonsense", 10.0, 6.0)))
        assertEquals("too far", 0, steps(Token("Haste", 24.0, 0.0)))
        assertEquals("within the user's limit", 1, steps(Token("Haste", 7.0, 0.0), "AIGatherDistance" to "2"))
        assertEquals("over the user's limit", 0, steps(Token("Haste", 10.0, 0.0), "AIGatherDistance" to "2"))
        assertEquals("a less important one is not worth as far a way", 0, steps(Token("Honey", 18.0, 0.0)))
        assertEquals("further with drift compensation", 1, steps(Token("Haste", 18.0, 0.0), "AIGatherDistance" to "10"))
        assertEquals("than without", 0, steps(Token("Haste", 18.0, 0.0), "AIGatherDistance" to "10", anchored = false))
        assertEquals("beside the way", 1, steps(Token("Haste", 7.0, 60.0), source = "nm_Walk(30, FwdKey)"))
        assertEquals("on the way", 0, steps(Token("Haste", 1.0, 60.0), source = "nm_Walk(30, FwdKey)"))
    }

    @Test fun staysNearThePattern() {
        // Beyond the end of a short walk back and forth: more than two tiles outside of it.
        val w = World("AIGatherDistance" to "10").apply { lying += Token("Haste", 14.0, 20.0) }.lap("loop 4 {\nnm_Walk(8, FwdKey)\nnm_Walk(8, BackKey)\n}")
        assertEquals(0, w.tokens.steps)
    }

    @Test fun aMistakeOfTheModelIsTriedOnce() {
        val w = World().apply { lying += Token("Haste", 7.0, 20.0, real = false) }.lap("loop 3 {\nnm_Walk(10, FwdKey)\nnm_Walk(10, BackKey)\n}")
        assertEquals(1 to 0, w.tokens.steps to w.tokens.found)
        assertTrue(hypot(w.game.x, w.game.y) < 0.3)
    }

    @Test fun oldPicturesAndUnknownViewsKeepThePattern() {
        val late = World().apply { delayMs = 900; lying += Token("Haste", 7.0, 60.0) }.lap("nm_Walk(30, FwdKey)")
        assertEquals(0, late.tokens.steps)
        val tilted = World().apply { lying += Token("Haste", 7.0, 60.0) }.lap("Send \"{\" RotUp \" 2}\"\nnm_Walk(30, FwdKey)\nnm_Walk(30, BackKey)")
        assertEquals(0, tilted.tokens.steps)
        assertEquals("said once: ${tilted.notes}", 1, tilted.notes.size)
        val silent = World(model = false).lap("nm_Walk(300, FwdKey)")
        assertTrue("${silent.notes}", "does not answer" in silent.notes.single())
    }

    /** Stationary rests for ten seconds: it goes for tokens, and the script still goes on in time. */
    @Test fun aRestingPatternKeepsItsTime() {
        val w = World().apply { lying += Token("Haste", 12.0, 5.0) }
        val from = w.clock.ms()
        w.lap("Sleep 10000")
        assertEquals(1, w.got.size)
        assertEquals(10_000L, w.clock.ms() - from)
        assertTrue(hypot(w.game.x, w.game.y) < 0.1)
        assertEquals("no time to come back", 0, World().apply { lying += Token("Haste", 12.0, 5.0) }.lap("Sleep 1000").tokens.steps)
    }

    @Test fun withoutAModelEveryKeyComesAsBefore() {
        for (name in listOf("CornerXSnake", "Kettle", "Diamonds", "Stationary")) {
            val off = World(off = true).lap(pattern(name))
            assertEquals(name, off.game.keys, World(model = false).lap(pattern(name)).game.keys)
        }
    }

    /** The whole macro, with a token beside us all the time. */
    private fun farm(trouble: FakeBeeSwarm.(away: Boolean) -> Unit): FakeBeeSwarm {
        val clock = FakeClock(20_000_000)
        val game = FakeBeeSwarm(clock)
        game.settings += mapOf("AIGather" to "1", "FieldPattern1" to "Stationary", "FieldName1" to "Bamboo", "FieldUntilMins1" to "5", "FieldReturnType1" to "Reset")
        game.tokenEyes = object : TokenEyes {
            override fun sight() = Sight(clock.now - 100_000_000, listOf(view.screen(12.0, 3.0)!!.let { (x, y) -> Seen("Haste", 0.9, x - 5, y - 5, x + 5, y + 5) }))
            override fun view(tilt: Int, shiftLock: Boolean) = view
        }
        game.play(12) { game.trouble(game.place == FakeBeeSwarm.Place.FIELD && game.holding && game.held.any { it in "WASD" }) }
        return game
    }

    @Test fun troubleDuringAStepAsideLetsGoOfEveryKey() {
        // FakeBeeSwarm itself fails on a key that is pressed twice or released twice.
        val calm = farm { }
        assertTrue("${calm.statuses}", calm.honey >= 1 && calm.statuses.any { it.startsWith("AI gather: ") } && calm.statuses.none { "problem" in it })
        var hurt = 0L
        val died = farm { away -> if (away && hurt == 0L) { hurt = clock.now; health = 0.3 }; if (hurt != 0L && health < 1 && clock.now - hurt > 400_000_000) health = 0.0 }
        assertTrue("${died.statuses}", "died in Bamboo; going back" in died.statuses && died.honey >= 1 && died.statuses.none { "problem" in it })
        var called = false
        val away = farm { a -> settings["TadSync"] = "Follow"; if (a && !called) { called = true; boost = Boost("Spider", now() + 300) } }
        assertTrue("${away.statuses}", "Spider is boosted; going there" in away.statuses && "gathering in Spider" in away.statuses && away.statuses.none { "problem" in it })
        val full = farm { a -> if (a) bag = 1.0 }
        assertTrue("${full.statuses}", "the bag is full; going home" in full.statuses && full.honey >= 1 && full.statuses.none { "problem" in it })
    }
}
