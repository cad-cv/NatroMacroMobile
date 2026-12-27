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

    @Test fun takesAnotherHive() {
        game.takenHives = setOf(3)
        play(10)
        assertEquals("1", game.settings["HiveSlot"])
        assertTrue(game.honey >= 1)
    }

    @Test fun respawnsWhenTheCannonIsNotFound() {
        game.hideCannon = 1
        play(10)
        assertEquals(1, game.respawns)
        assertTrue("${game.statuses}", game.honey >= 1)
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

    @Test fun balloonSettings() {
        for ((mode, expected) in listOf("Never" to 0..120, "Every" to 300..900, "Always" to 1200..9999, "Gather" to 1200..9999)) {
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
        assertTrue("${game.statuses}", game.statuses.any { "no pollen for 5 minutes" in it })
    }
}
