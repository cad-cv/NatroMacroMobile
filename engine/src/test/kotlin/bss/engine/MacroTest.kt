// The whole loop in a fake Bee Swarm on a fake clock: hives, cannon, field, bag, and trouble (PLAN.md 8b).
package bss.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MacroTest {
    private val clock = FakeClock(20_000_000)
    private val game = FakeBeeSwarm(clock)

    private fun play(minutes: Int, game: FakeBeeSwarm = this.game, trouble: () -> Unit = {}) = game.play(minutes, trouble)

    @Test fun farmsRoundAfterRound() {
        play(15)
        assertTrue("${game.honey} rounds; ${game.statuses}", game.honey >= 5)
        assertEquals("${game.statuses}", 1, game.joins)
        assertEquals("${game.statuses}", 0, game.respawns)
    }

    @Test fun joinsAgainWhenTheLinkIsIgnored() {
        game.ignoreJoins = 1
        play(10)
        assertEquals(2, game.joins)
        assertTrue(game.honey >= 1)
    }

    @Test fun farmsOnAPublicServerWhileThePrivateOneIsClosed() {
        game.settings += mapOf("ServerLink" to "roblox://x", "PublicFallback" to "1")
        game.privateClosed = true
        play(12)
        assertEquals("${game.statuses}", 3 to 1, game.joins to game.publicJoins)
        assertTrue("${game.statuses}", game.honey >= 1)
    }

    @Test fun staysOffPublicServersUnlessAsked() {
        game.settings["ServerLink"] = "roblox://x"
        game.privateClosed = true
        play(12)
        game.settings += mapOf("PublicFallback" to "1", "ServerLink" to "")
        play(12)
        assertEquals("off, then on but without a private link", 0, game.publicJoins)
    }

    @Test fun triesThePrivateServerFirstEveryTime() {
        game.settings += mapOf("ServerLink" to "roblox://x", "PublicFallback" to "1")
        play(12)
        assertEquals("${game.statuses}", 1 to 0, game.joins to game.publicJoins)
    }

    @Test fun placesAsManySprinklersAsTheTypeAllows() {
        for ((type, each) in listOf("None" to 0, "Basic" to 1, "Silver" to 2, "Golden" to 3, "Diamond" to 4, "Supreme" to 1)) FakeBeeSwarm(FakeClock()).let { g ->
            g.settings["SprinklerType"] = type
            play(12, g)
            val rounds = g.statuses.count { it.startsWith("gathering") }
            assertTrue("$type: ${g.statuses}", rounds >= 2 && g.sprinklers == each && g.honey >= 1)
        }
    }

    @Test fun sprinklersArePlacedAgainOnlyWhenTheyAreGone() {
        fun rounds(g: FakeBeeSwarm) = g.statuses.count { it.startsWith("gathering in") }
        fun game(vararg s: Pair<String, String>) = FakeBeeSwarm(FakeClock()).also { it.settings += mapOf("SprinklerType" to "Diamond") + s; play(12, it) }
        game("FieldReturnType1" to "Reset").let { assertTrue("a reset takes them away: ${it.sprinklers} ${it.statuses}", rounds(it) >= 3 && it.sprinklers in (rounds(it) - 1) * 4..rounds(it) * 4) }
        game("FieldName2" to "Spider", "FieldReturnType2" to "Walk").let {
            assertTrue("another field moves them: ${it.sprinklers} ${it.statuses}", "gathering in Spider" in it.statuses && it.sprinklers in (rounds(it) - 1) * 4..rounds(it) * 4) }
        val g = FakeBeeSwarm(FakeClock()); g.settings["SprinklerType"] = "Diamond"
        var hurtAt = 0L
        play(12, g) {
            if (hurtAt == 0L && rounds(g) == 2 && g.place == FakeBeeSwarm.Place.FIELD && g.bag > 0.1) hurtAt = g.now()
            if (hurtAt != 0L) g.health = when (g.now() - hurtAt) { in 0..1 -> 0.6; in 2..3 -> 0.3; 4L -> 0.0; else -> 1.0 }
        }
        assertTrue("once, and again after we died: ${g.sprinklers} ${g.statuses}", g.statuses.any { it.startsWith("died") } && rounds(g) >= 4 && g.sprinklers == 8)
    }

    /** Whatever the spot, the walk between the sprinklers ends where it began. */
    @Test fun sprinklerWalkEndsAtTheSpot() {
        val way = mapOf("FwdKey" to (0 to 1), "BackKey" to (0 to -1), "LeftKey" to (-1 to 0), "RightKey" to (1 to 0))
        for (spot in listOf("Center", "Upper Left", "Upper", "Lower Right", "Right")) for (type in listOf("Silver", "Golden", "Diamond")) {
            var x = 0.0; var y = 0.0
            val steps = Field.named("Pine Tree").with { if (it == "sprinkler") spot else null }.sprinklerSteps(type)
            for (s in steps) {
                val args = s.substringAfter("(").substringBefore(")").split(", ")
                val tiles = args[0].toDouble() / kotlin.math.sqrt(args.size - 1.0)
                for (k in args.drop(1)) { x += way.getValue(k).first * tiles; y += way.getValue(k).second * tiles }
            }
            assertEquals("$spot $type", 0.0, kotlin.math.abs(x) + kotlin.math.abs(y), 0.15)
        }
    }

    /** Dully's ways end 3 to 6 tiles from a corner. On 2026-12-31 two of four sprinklers were refused there on every visit: the walk went into the hedge. */
    @Test fun sprinklersGoAwayFromTheCorner() {
        fun first(field: String, vararg own: Pair<String, String>) = Field.named(field).with(own.toMap()::get).sprinklerSteps("Diamond").take(2).map { it.substringAfter(", ").substringBefore(")") }
        fun dully(field: String, pattern: String) = first(field, "pattern" to pattern, "sprinkler" to "Center", "distance" to "1")
        assertEquals(listOf("BackKey", "RightKey"), dully("Pine Tree", "Bowl"))
        assertEquals("gtf-pinetree-dully", listOf("BackKey", "RightKey"), dully("Pine Tree", "Kettle"))
        assertEquals(listOf("BackKey", "RightKey"), dully("Bamboo", "DullyBambv2"))
        assertEquals(listOf("FwdKey", "RightKey"), dully("Blue Flower", "DullyBFF"))
        assertEquals(listOf("BackKey", "LeftKey"), dully("Pine Tree", "TSOuter-Dully"))
        assertEquals("Natro's own way ends in the middle", listOf("FwdKey", "LeftKey"), first("Pine Tree", "pattern" to "Kettle", "sprinkler" to "Center", "distance" to "5"))
    }

    /** Wherever the pattern drifted to, the walk over the corner ends at the sprinkler spot: 3.375 tiles down, 2.36 right of it. */
    @Test fun driftIsUndoneAtTheCorner() {
        fun pine(vararg own: Pair<String, String>) = Field.named("Pine Tree").with((mapOf("drift" to "1") + own)::get)
        val script = pine().recenter()!!
        assertTrue(script, script.startsWith("Send \"{\" RotRight \" 2}\"") && script.trim().endsWith("Send \"{\" RotLeft \" 2}\""))
        for ((x0, y0) in listOf(0.0 to 0.0, 9.0 to 10.0, 2.4 to 11.0, 10.0 to 0.5)) {
            var x = x0; var y = y0
            for (m in Regex("nm_Walk\\(([\\d.]+), (\\w+)\\)").findAll(script)) m.groupValues[1].toDouble().let { d -> when (m.groupValues[2]) {
                "FwdKey" -> y = maxOf(0.0, y - d); "BackKey" -> y += d; "LeftKey" -> x = maxOf(0.0, x - d); else -> x += d } }
            assertEquals("from $x0,$y0", 2.36, x, 0.01); assertEquals("from $x0,$y0", 3.375, y, 0.01)
        }
        // the same corner from other spots: tiles down and right of it
        for ((spot, place) in mapOf("Center" to (11.25 to 7.88), "Lower Right" to (13.5 to 9.45), "Upper" to (9.0 to 7.88), "Left" to (11.25 to 6.3))) {
            val walks = Regex("nm_Walk\\(([\\d.]+), ").findAll(pine("sprinkler" to spot, "distance" to "2").recenter()!!).map { it.groupValues[1].toDouble() }.toList()
            assertEquals(spot, place.first, walks[2], 0.011); assertEquals(spot, place.second, walks[3], 0.011)
        }
        assertEquals(listOf(null, null), listOf(pine("drift" to "0"), Field.named("Rose").with(mapOf("drift" to "1")::get)).map { it.recenter() })
    }

    @Test fun keepsGatheringWithDriftCompensation() {
        game.settings += mapOf("FieldDriftCheck1" to "1", "FieldUntilMins1" to "5", "FieldUntilPack1" to "100")
        play(20)
        assertTrue("${game.statuses}", game.honey >= 2 && game.statuses.none { "problem" in it })
    }

    @Test fun neverPressesEBesideTheBlueCannon() {
        game.missBlue = true
        play(15)
        assertEquals("${game.statuses}", 0, game.shopped)
        assertTrue("${game.statuses}", "could not find the blue cannon" in game.statuses && game.honey >= 2 && game.statuses.none { "problem" in it })
    }

    /** With the camera on Follow no hive is ever reached; a new join sets it. */
    @Test fun joinsAgainAfterOneRoundWithoutAHive() {
        game.takenHives = setOf(1, 2, 3, 4, 5, 6)
        play(5) { if (game.joins == 2) game.takenHives = emptySet() }
        assertEquals("${game.statuses}", 1, game.statuses.count { "no free hive found" in it })
        assertTrue("${game.statuses}", game.joins == 2 && "making honey" in game.statuses)
    }

    @Test fun gathersTheKettleWay() {
        game.settings += mapOf("FieldPattern1" to "Kettle", "FieldPatternShift1" to "1", "FieldRotateDirection1" to "Right", "FieldRotateTimes1" to "4", "FieldUntilMins1" to "3")
        var locked = 0
        play(20) { if (game.shiftLock) { locked++; if (game.place == FakeBeeSwarm.Place.HIVE) error("shift lock stayed on") } }
        assertTrue("${game.statuses}", game.honey >= 3 && locked > 0 && game.statuses.none { "problem" in it })
    }

    /** Preferred is 3: first to the near end of the row (2, 1), then back and on to 4, 5, 6. */
    @Test fun walksOnToTheNextFreeHive() {
        for ((taken, ours) in listOf(setOf(3) to "2", setOf(3, 2) to "1", setOf(3, 2, 1) to "4", setOf(1, 2, 3, 4, 5) to "6")) {
            val game = FakeBeeSwarm(FakeClock(20_000_000))
            game.takenHives = taken
            var before = -1
            play(10, game) { if (before < 0 && game.claimed) before = game.respawns }
            assertEquals("$taken: ${game.statuses}", ours, game.settings["HiveSlot"])
            assertEquals("no respawn on the way: ${game.statuses}", 0, before)
            assertEquals("${game.statuses}", taken.size, game.statuses.count { "is taken" in it })
            assertTrue("${game.statuses}", game.honey >= 1 && game.joins == 1)
        }
    }

    @Test fun respawnsWhenTheCannonIsNotFound() {
        game.hideCannon = 1
        play(10)
        assertEquals(1, game.respawns)
        assertTrue("${game.statuses}", game.honey >= 1)
    }

    /** Clone 3 on 2026-12-28: at hive 3 the sign takes a moment, and the search to the left was off the pad before it came. Or the landing really is too far left. */
    @Test fun findsHiveThreeAfterAnyLanding() {
        for ((left, ms) in listOf(0.0 to 0L, 0.25 to 300L, 0.25 to 900L, 1.0 to 300L, 2.0 to 0L, -1.0 to 300L)) {
            val game = FakeBeeSwarm(FakeClock(20_000_000))
            game.landsLeft = left; game.signMs = ms
            play(15, game)
            assertTrue("$left hives left, sign after $ms ms: ${game.statuses}", game.statuses.none { "problem" in it } && game.honey >= 5 && game.respawns == 0)
        }
    }

    /** The jump onto the roof can come too early; then only another one helps, not pushing against the edge. */
    @Test fun jumpsAgainAtTheEdgeOfTheRoof() {
        game.deafJumps = 2
        play(10)
        assertTrue("${game.statuses}", game.statuses.none { "problem" in it } && game.honey >= 1 && game.respawns == 0)
    }

    /** Only three problems without any gathering between them are a reason to join again; it costs the hour of the report. */
    @Test fun aGoodFieldForgivesEarlierProblems() {
        var seen = 0
        play(60) { game.missHome = if (game.statuses.count { "gathering in" in it } % 3 == 0) 0 else 1; game.statuses.count { "our hive did not show up" in it }.let { if (it > seen) { seen = it; game.hideCannon = 2 } } } // the respawn takes one of the two away
        assertTrue("${game.statuses}", seen >= 4 && game.statuses.count { "the cannon sign did not show up" in it } >= 3)
        assertEquals("${game.statuses}", 1, game.joins)
    }

    @Test fun joinsAgainWhenNoWayHomeWorks() {
        game.missHome = 3
        play(40)
        assertEquals("${game.statuses}", 3 to 2, game.statuses.count { "our hive did not show up" in it } to game.joins)
    }

    @Test fun visitsDispensersAndBoostersOnTime() {
        game.settings += mapOf("HoneyDisCheck" to "1", "BlueberryDisCheck" to "1", "FieldBooster1" to "Red", "FieldBooster2" to "Mountain")
        play(150)
        val times = game.used.groupBy({ it.first }, { it.second })
        assertEquals("${game.used}", setOf("gtc-honeydis", "gtc-blueberrydis", "gtb-red", "gtb-mountain"), times.keys)
        assertEquals(1, times["gtc-blueberrydis"]!!.size)
        assertTrue("$times", times["gtc-honeydis"]!!.size in 2..3 && times["gtc-honeydis"]!!.zipWithNext().all { (a, b) -> b - a in 3601..4300 })
        assertTrue("$times", times["gtb-red"]!!.size >= 2 && times["gtb-red"]!!.zipWithNext().all { (a, b) -> b - a > 2700 })
        assertTrue("$times", (times["gtb-red"]!! + times["gtb-mountain"]!!).sorted().zipWithNext().all { (a, b) -> b - a > 900 })
        assertTrue("still farms", game.honey >= 20)
    }

    @Test fun opensTheGlueDispenserWithAGumdrop() {
        game.settings["GlueDisCheck"] = "1"
        play(60)
        assertEquals("${game.statuses}", listOf("gtc-gluedis"), game.used.map { it.first }) // once in 22 hours
        assertTrue("${game.statuses}", "used the Glue Dispenser" in game.statuses && game.respawns == 1 && game.honey >= 5)
    }

    @Test fun farmsOnWithoutGumdrops() {
        game.settings["GlueDisCheck"] = "1"
        game.garden.items.remove("Gumdrops")
        play(60)
        assertEquals("${game.statuses}", 2, game.statuses.count { it == "no Gumdrops in the inventory" })
        assertTrue("${game.statuses}", game.used.isEmpty() && game.honey >= 5)
    }

    @Test fun aHugeBalloonIsNoProblem() {
        game.balloonFill = 1500.0
        play(120)
        assertEquals("${game.statuses}", Triple(1, 0, 0), Triple(game.joins, game.respawns, game.statuses.count { "problem" in it }))
        assertTrue("${game.honey} rounds, ${game.balloonTime} s", game.honey >= 8 && game.balloonTime > 8 * 580)
    }

    @Test fun balloonOnlyAfterGathering() {
        game.settings += mapOf("HoneyDisCheck" to "1", "TreatDisCheck" to "1", "LastConvertBalloon" to "${game.now()}")
        game.balloon = 300.0
        var before = -1.0 // time spent on the balloon until the first gathering
        play(6) { if (before < 0 && game.statuses.any { "gathering" in it }) before = game.balloonTime }
        assertEquals("${game.statuses}", 2, game.used.size)
        assertTrue("$before s before, ${game.balloonTime} s after gathering", before in 0.0..10.0 && game.balloonTime > 60)
    }

    @Test fun aTripInterruptsGatheringAndTheRestFollows() {
        fun visits(vararg own: Pair<String, String>): Pair<FakeBeeSwarm, List<String>> {
            val game = FakeBeeSwarm(FakeClock(20_000_000))
            game.settings += mapOf("FieldUntilMins1" to "20", "FieldUntilPack1" to "100", "FieldName2" to "Rose", "FieldUntilMins2" to "20", "ConvertBalloon" to "Never",
                "HoneyDisCheck" to "1", "LastHoneyDis" to "${game.now() - 3600 + 480}") + own // due 8 minutes from now
            game.play(45) { if (game.place == FakeBeeSwarm.Place.FIELD && game.bag > 0.5) game.bag = 0.1 }
            return game to game.statuses.filter { "gathering in" in it || it.endsWith("going home") || "used the" in it }
        }
        val (_, off) = visits()
        assertEquals("$off", "gathered 20 minutes; going home", off[1])
        for (other in listOf(Options.INTERRUPT_BOOST, Options.INTERRUPT_PLANTERS)) assertEquals(other, off.take(3), visits(other to "1").second.take(3))
        val (game, on) = visits(Options.INTERRUPT_COLLECT to "1")
        val first = Field.named(game.settings["FieldName1"] ?: "Sunflower").name
        assertEquals("$on", listOf("gathering in $first", "the Honey Dispenser is due; going home", "used the Honey Dispenser", "gathering in $first", "gathered 20 minutes; going home", "gathering in Rose"), on.take(6))
        assertTrue("${game.statuses}", game.used.size == 1 && game.joins == 1 && game.statuses.none { "problem" in it })
    }

    /** A machine that never reacts must not call again and again. */
    @Test fun aFailedTripDoesNotCallAgain() {
        game.settings += mapOf("HoneyDisCheck" to "1", Options.INTERRUPT_COLLECT to "1", "FieldUntilMins1" to "20", "LastHoneyDis" to "${game.now() - 3600 + 300}")
        game.missMachines = 9
        play(50)
        assertEquals("${game.statuses}", 1, game.statuses.count { "is due; going home" in it })
    }

    @Test fun balloonSettings() {
        for ((mode, expected) in listOf("Never" to 0..120, "Every" to 300..1800, "Always" to 1200..9999, "Gather" to 1200..9999)) {
            val game = FakeBeeSwarm(FakeClock(20_000_000))
            game.settings["ConvertBalloon"] = mode
            game.balloonFill = 100.0
            play(60, game)
            println("$mode: ${game.balloonTime} s, ${game.honey} rounds")
            assertTrue("$mode: ${game.balloonTime} s, ${game.honey} rounds", game.balloonTime.toInt() in expected && game.honey >= 8 && game.joins == 1 && game.respawns == 0)
        }
    }

    @Test fun turnsTheCameraBackAfterARespawn() {
        game.awayAfterRespawn = true
        game.settings["HoneyDisCheck"] = "1"
        play(130)
        assertTrue("${game.used}", game.used.size in 2..3)
        assertEquals("${game.statuses}", 1, game.joins)
        assertTrue("${game.honey}", game.honey >= 20)
    }

    @Test fun turnsTheCameraBackWhateverTheViewAndTheHiveLookLike() {
        for (away in listOf(false, true)) for (pale in listOf(false, true)) {
            val g = FakeBeeSwarm(FakeClock(20_000_000))
            g.awayAfterRespawn = away; g.openView = true; g.paleHive = pale
            g.settings["FieldReturnType1"] = "Reset"
            play(30, g)
            assertTrue("away $away pale $pale: ${g.statuses}", g.respawns >= 4 && g.joins == 1 && g.statuses.none { "problem" in it })
            assertTrue("a hive that is seen is left alone", away || pale || g.statuses.none { "turning" in it })
        }
    }

    /** 2026-12-31, 04:02: back at the hive after a missed booster, 4 of 8 minutes since the last balloon. It left at once, with "Make Honey" on the sign. */
    @Test fun aBalloonIsTakenAlongWhenWeAreHomeAnyway() {
        for ((minutes, taken) in listOf(4 to true, 1 to false)) {
            val g = FakeBeeSwarm(FakeClock(20_000_000))
            g.settings += mapOf("ConvertBalloon" to "Every", "ConvertMins" to "8", "HoneyDisCheck" to "1", "LastConvertBalloon" to "${g.now() - minutes * 60}")
            g.missMachines = 1
            g.balloon = 30.0
            var before = -1.0
            play(8, g) { if (before < 0 && g.statuses.any { "gathering" in it }) before = g.balloonTime }
            assertEquals("$minutes minutes: $before s, ${g.statuses}", taken, before > 25)
        }
    }

    /** At 20:58 the day before, a balloon that was due counted as done after four seconds without a readable sign. */
    @Test fun aCoveredSignDoesNotMeanThatTheBalloonIsEmpty() {
        game.settings += mapOf("ConvertBalloon" to "Every", "ConvertMins" to "3")
        game.balloonFill = 60.0
        var hidden = false
        var left = -1.0 // converted when it set off again
        play(6) {
            if (hidden && left < 0 && game.place == FakeBeeSwarm.Place.RAMP) left = game.balloonTime
            if (!hidden && game.honey == 1 && game.bag == 0.0 && game.balloon > 0) { hidden = true; game.hideSignUntil = clock.now + 7_000_000_000 }
        }
        assertTrue("$left s, ${game.statuses}", hidden && left > 55)
    }

    @Test fun comesBackLaterWhenItIsTooEarly() {
        game.settings["HoneyDisCheck"] = "1"
        game.earlyMachines = 1
        play(40)
        assertEquals("${game.statuses}", 1, game.used.size)
        assertEquals("${game.statuses}", 2, game.respawns) // one per visit
    }

    @Test fun aLostHiveMeansJoiningAgain() {
        game.hideCannon = 1
        var done = false
        play(20) { if (!done && "respawning" in game.statuses) { done = true; game.claimed = false } }
        assertTrue("${game.statuses}", game.joins >= 2 && game.honey >= 1)
    }

    @Test fun looksAroundWhenItLandsAStepOff() {
        game.settings["TreatDisCheck"] = "1"
        game.offBy = 3
        play(40)
        assertEquals("${game.statuses}", 1, game.used.size)
        assertTrue("used the Treat Dispenser" in game.statuses && game.respawns == 1)
    }

    @Test fun respawnsEvenIfRobloxMissesTaps() {
        game.hideCannon = 1
        game.ignoredTaps = 2
        play(10)
        assertEquals("${game.statuses}", 1 to 1, game.respawns to game.joins)
        assertTrue(game.honey >= 1)
    }

    @Test fun walksTheFieldByTouch() {
        val keys: FakeBeeSwarm
        game.settings["TouchWalk"] = "1"
        play(15, FakeBeeSwarm(FakeClock(20_000_000)).also { it.settings["TouchWalk"] = "1"; keys = it })
        assertTrue("without the camera on Classic it uses keys", !keys.walkedByTouch && keys.honey >= 5)
        game.classic = true
        play(15)
        assertTrue("${game.statuses}", game.walkedByTouch && !game.stick && game.honey >= 5)
        assertEquals("${game.statuses}", 0, game.statuses.count { "problem" in it })
    }

    @Test fun findsTheBigStick() {
        game.settings["TouchWalk"] = "1"
        game.classic = true
        game.ring = Ring.BIG
        play(15)
        assertTrue("${game.statuses}", game.walkedByTouch && game.honey >= 5 && game.statuses.none { "problem" in it || "stick" in it })
    }

    @Test fun walksWithTheKeysIfThereIsNoStick() {
        game.settings["TouchWalk"] = "1"
        game.classic = true
        game.ring = null
        play(15)
        assertTrue("${game.statuses}", !game.walkedByTouch && game.honey >= 5 && game.statuses.none { "problem" in it })
        assertTrue("${game.statuses}", game.statuses.any { "stick did not show up" in it })
    }

    @Test fun pressesTheStickAgainAfterTheGameDroppedIt() {
        game.settings += mapOf("TouchWalk" to "1", "FieldUntilMins1" to "10")
        game.classic = true
        var from = 0L; var longest = 0L; var drops = 0
        play(9) {
            if (game.stick && !game.dropped && game.now() - from > 60 && drops < 4) { game.dropped = true; from = game.now(); drops++ }
            if (game.dropped) longest = maxOf(longest, game.now() - from)
        }
        assertTrue("$drops drops, longest $longest s", drops == 4 && longest in 1..45)
        assertTrue("${game.statuses}", game.statuses.none { "problem" in it })
    }

    @Test fun staysWhenTheBagOnlyLooksFull() {
        play(15)
        val calm = game.honey
        val other = FakeBeeSwarm(FakeClock(20_000_000)).also { it.dips = true }
        play(15, other)
        assertTrue("$calm rounds, with dips ${other.honey}: ${other.statuses}", other.honey in calm - 1..calm)
    }

    /** Clone 1 on 2026-12-28: a lap of DullyBFF takes 46 seconds, and it ran on with a full bag. */
    @Test fun goesHomeSoonAfterTheBagIsFull() {
        game.settings["FieldPattern1"] = "DullyBFF"
        game.settings["FieldUntilMins1"] = "10"
        var full = 0L
        var worst = 0L
        play(12) { if (game.place != FakeBeeSwarm.Place.FIELD || game.bag < 1) full = clock.now else if (game.holding) worst = maxOf(worst, clock.now - full) }
        assertTrue("ran on for ${worst / 1_000_000_000} s; ${game.statuses}", worst > 0 && worst < 15_000_000_000 && "the bag is full; going home" in game.statuses)
    }

    @Test fun neverLeavesOnASingleFullReadingAtTheEndOfALap() {
        game.settings += mapOf("FieldPattern1" to "Stationary", "FieldUntilMins1" to "10")
        var start = 0L
        play(6) {
            if (game.holding) {
                if (start == 0L) start = clock.ms()
                game.bag = if ((clock.ms() - start) % 10_000 >= 8000) 1.0 else 0.3
            }
        }
        assertTrue("${game.statuses}", start > 0 && game.statuses.none { "going home" in it || "problem" in it })
    }

    @Test fun doesNotClaimAHiveOnTheHomeScreenAfterFailedJoins() {
        game.ignoreJoins = 3
        play(12)
        assertEquals("${game.statuses}", 4, game.joins)
        assertTrue("${game.statuses}", "waiting 5 minutes before trying to join again" in game.statuses &&
            game.statuses.none { "problem" in it || "looking for our hive" in it } && game.honey > 0)
    }

    @Test fun aLateHiveSignAfterRespawnDoesNotTriggerAnotherClaim() {
        game.claimed = true
        game.place = FakeBeeSwarm.Place.FIELD
        game.appear(0)
        game.respawnSignMs = 9400
        play(8)
        assertEquals(0, game.joins)
        assertEquals(1, game.respawns)
        assertTrue("${game.statuses}", "claiming a hive" !in game.statuses && game.honey > 0)
    }

    @Test fun pausesAtTheRoofWhenAPopupHidesTheCannon() {
        var coveredAt = 0L
        play(7) {
            if (coveredAt == 0L && game.place == FakeBeeSwarm.Place.RAMP && "D" in game.held && "W" !in game.held && "SPACE" !in game.held) {
                coveredAt = clock.ms()
            }
            if (coveredAt > 0) {
                val elapsed = clock.ms() - coveredAt
                game.popup = elapsed in 610..2800
                if (elapsed in 700..2700) check("D" !in game.held) { "walking blind" }
            }
        }
        assertTrue("${game.statuses}", coveredAt > 0 && game.honey > 0 && game.respawns == 0)
    }

    @Test fun respawnsIfEscIsIgnored() {
        game.hideCannon = 1
        game.deafToEsc = true
        play(10)
        assertEquals("${game.statuses}", 1 to 0, game.respawns to game.statuses.count { "could not respawn" in it })
    }

    @Test fun startsInTheMiddleOfAGame() {
        game.claimed = true
        game.awayAfterRespawn = true
        game.place = FakeBeeSwarm.Place.FIELD
        game.appear(5) // the pollen bar is covered for a moment
        play(10)
        assertEquals("${game.statuses}", 0 to 1, game.joins to game.respawns)
        assertTrue("claiming a hive" !in game.statuses && game.honey >= 1)
    }

    @Test fun startsWithRobloxsMenuStillOpen() {
        for (question in listOf(false, true)) {
            val game = FakeBeeSwarm(FakeClock(20_000_000))
            game.claimed = true
            game.place = FakeBeeSwarm.Place.HIVE
            game.appear(0)
            game.key("ESC", true); game.key("ESC", false)
            if (question) game.click(479, 205)
            play(10, game)
            assertEquals("${game.statuses}", 0 to 1, game.joins to game.respawns)
            assertTrue(game.honey >= 1)
        }
    }

    @Test fun waitsForASlowClaim() {
        for (seconds in listOf(3, 7, 12)) {
            val game = FakeBeeSwarm(FakeClock(20_000_000))
            game.claimSeconds = seconds
            play(10, game)
            if (seconds < 10) assertEquals("$seconds s: ${game.statuses}", 0, game.statuses.count { "taken" in it })
            assertEquals("3", game.settings["HiveSlot"])
            assertTrue(game.honey >= 1)
        }
    }

    @Test fun waitsWhileAMessageCoversTheSigns() {
        play(20) { game.popup = clock.now / 1_000_000_000 % 60 in 0..5 } // six seconds of every minute, at any point of the loop
        assertEquals("${game.statuses}", 0, game.statuses.count { "taken" in it })
        assertEquals("${game.statuses}", 1, game.joins)
        assertTrue("${game.honey} rounds, ${game.respawns} respawns", game.honey >= 6 && game.respawns <= 3)
    }

    @Test fun triesTwiceThenWaits() {
        game.settings["TreatDisCheck"] = "1"
        game.missMachines = 2
        play(50)
        assertEquals(emptyList<Any>(), game.used)
        assertEquals("${game.statuses}", 2, game.respawns)
        assertTrue("${game.statuses}", game.honey >= 5)
    }

    @Test fun rejoinsAfterADisconnectAtAnyMoment() {
        var next = clock.now + 47_000_000_000
        play(60) { if (clock.now > next) { next += 211_000_000_000; game.place = FakeBeeSwarm.Place.HOME } }
        assertTrue("${game.joins}", game.joins >= 10)
        assertTrue("${game.honey} rounds", game.honey >= 5)
    }

    @Test fun aHoveringBagIsStillWork() {
        game.settings["FieldUntilMins1"] = "15"
        play(17) { if (game.place == FakeBeeSwarm.Place.FIELD) game.bag = 0.30 + 0.01 * (clock.now / 100_000_000_000 % 2) }
        assertTrue("${game.statuses}", game.statuses.any { "gathered 15 minutes" in it } && game.statuses.none { "no pollen" in it })
    }

    @Test fun aBagThatNeverChangesMeansSomethingIsWrong() {
        game.settings["FieldUntilMins1"] = "15"
        play(9) { if (game.place == FakeBeeSwarm.Place.FIELD) game.bag = 0.3 }
        assertTrue("${game.statuses}", game.statuses.any { "no pollen for 3 minutes" in it })
    }
}
