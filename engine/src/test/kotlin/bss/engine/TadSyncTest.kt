// Tad sync in the fake game: who goes where when a field is boosted, and back again afterwards.
package bss.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TadSyncTest {
    private val game = FakeBeeSwarm(FakeClock(20_000_000))
    private fun fields() = game.statuses.filter { it.startsWith("gathering in ") }.map { it.removePrefix("gathering in ") }

    @Test fun theLeaderFarmsTheFieldItBoosted() {
        game.settings += mapOf("TadSync" to "Lead", "FieldBooster1" to "Blue", "HoneyDisCheck" to "1", "LastHoneyDis" to "${game.now() - 3000}")
        game.boostMessage = "bamboo-1"
        var usedAt = 0L; var overAt = 0L
        play(40) { if (usedAt == 0L && game.used.isNotEmpty()) usedAt = game.used[0].second
            if (overAt == 0L && "gathering in Pine Tree" in game.statuses) overAt = game.now() }
        assertEquals("${game.statuses}", "Bamboo", fields().first())
        assertTrue("until the end of the 15 minutes: ${overAt - usedAt}", overAt - usedAt in 840..1000)
        assertTrue("then back to its own field: ${fields()}", fields().takeLast(2) == listOf("Pine Tree", "Pine Tree") && fields().dropWhile { it == "Bamboo" }.none { it == "Bamboo" })
        assertTrue("other trips wait until then: ${game.used} $usedAt", game.used.drop(1).all { it.second > usedAt + 840 } && game.used.any { it.first == "gtc-honeydis" })
        assertTrue("${game.statuses}", game.honey >= 5 && game.statuses.none { "problem" in it } && game.joins == 1)
    }

    @Test fun followersLeaveTheirFieldAtOnce() {
        game.settings += mapOf("TadSync" to "Follow", "FieldUntilMins1" to "120", "FieldUntilPack1" to "100", "FieldPatternShift1" to "1")
        var called = 0L; var there = 0L
        play(30) {
            if (called == 0L && fields().isNotEmpty() && game.bag in 0.2..0.4) { called = game.now(); game.boost = Boost("Blue Flower", called + 900) }
            if (called != 0L && there == 0L && "gathering in Blue Flower" in game.statuses) there = game.now()
        }
        assertEquals("${game.statuses}", "Blue Flower", fields()[1])
        assertTrue("took ${there - called} s", there - called in 1..60)
        assertTrue("without making honey first: ${game.statuses}", "making honey" !in game.statuses.let { s -> s.subList(s.indexOf("Blue Flower is boosted; going there"), s.indexOf("gathering in Blue Flower")) })
        assertEquals("then home again: ${fields()}", "Pine Tree", fields().last())
        assertTrue("${game.statuses}", game.statuses.none { "problem" in it } && !game.shiftLock || fields().last() == "Pine Tree")
    }

    @Test fun aFullBagIsEmptiedFirst() {
        game.settings += mapOf("TadSync" to "Follow", "FieldUntilMins1" to "120")
        play(12) { if (game.boost == null && game.place == FakeBeeSwarm.Place.FIELD && game.bag in 0.6..0.8) game.boost = Boost("Bamboo", game.now() + 900) }
        val s = game.statuses.dropWhile { it != "Bamboo is boosted; going there" }
        assertTrue("$s", s.indexOf("making honey") in 1 until s.indexOf("gathering in Bamboo"))
    }

    @Test fun aLongBalloonDoesNotKeepAFollowerHome() {
        game.settings += mapOf("TadSync" to "Follow")
        game.balloonFill = 500.0
        play(20) { if (game.boost == null && "making honey from the balloon" in game.statuses) game.boost = Boost("Bamboo", game.now() + 900) }
        val s = game.statuses.dropWhile { it != "making honey from the balloon" }
        assertTrue("$s", s.indexOf("gathering in Bamboo") in 1..3 && "making honey from the balloon" in s.drop(1))
    }

    @Test fun everyEightMinutesTheBalloonHasItsTurnInABoostToo() {
        for ((mode, turns) in listOf("Every" to 2..4, "Gather" to 0..0)) {
            val g = FakeBeeSwarm(FakeClock(20_000_000))
            g.settings += mapOf("TadSync" to "Lead", "GlitterSlot" to "5", "ConvertBalloon" to mode, "ConvertMins" to "8",
                "LastConvertBalloon" to "${g.now()}", "FieldUntilMins1" to "120")
            g.balloonFill = 40.0
            val start = g.now()
            g.boost = Boost("Bamboo", start + 900)
            val at = mutableListOf<Long>(); var seen = 0
            g.play(29) {
                val n = g.statuses.count { it == "making honey from the balloon" }
                if (n > seen) { seen = n; if ((g.boost()?.until ?: 0) - g.now() >= TadSync.WORTH) at += g.now() - start }
            }
            assertTrue("$mode at $at: ${g.statuses}", at.size in turns && at.zipWithNext().all { (a, b) -> b - a in 480..700 })
            assertTrue("the glitter is not missed: ${g.statuses}", g.statuses.count { "used a glitter" in it } == 1 && g.statuses.none { "problem" in it })
        }
    }

    @Test fun nobodyMovesWithoutReason() {
        for ((role, field, left) in listOf(Triple("Off", "Bamboo", 900L), Triple("Follow", "Pine Tree", 900L), Triple("Follow", "Bamboo", 40L))) {
            val g = FakeBeeSwarm(FakeClock(20_000_000))
            g.settings += mapOf("TadSync" to role)
            g.play(12) { if (g.boost == null && g.place == FakeBeeSwarm.Place.FIELD) g.boost = Boost(field, g.now() + left) }
            assertTrue("$role $field: ${g.statuses}", g.statuses.none { "Bamboo" in it || "going there" in it } && g.honey >= 1)
        }
    }

    @Test fun anUnreadableMessageChangesNothing() {
        game.settings += mapOf("TadSync" to "Lead", "FieldBooster1" to "Blue")
        play(10)
        assertTrue("${game.statuses}", "could not read which field was boosted" in game.statuses && game.boost == null && fields().first() == "Pine Tree")
    }

    @Test fun aGlitterExtendsTheBoostInTheField() {
        game.settings += mapOf("TadSync" to "Lead", "GlitterSlot" to "5", "SyncPatternBamboo" to "bambalt1-v2")
        val start = game.now()
        game.boost = Boost("Bamboo", start + 300)
        game.refuseGlitter = 1
        var over = 0L
        play(24) { if (over == 0L && "gathering in Pine Tree" in game.statuses) over = game.now() }
        assertEquals("one, after a refused try: ${game.statuses}", 1 to 2, game.glitters.size to game.glitterTaps)
        assertTrue("in the last three minutes, on the way home with a full bag: ${game.glitters[0] - start}", game.glitters[0] - start in 120..299)
        assertTrue("then 15 more minutes: ${over - game.glitters[0]}", over - game.glitters[0] in 830..1000)
        assertTrue("${game.statuses}", game.statuses.none { "problem" in it })
    }

    @Test fun makingHoneyWaitsForTheGlitter() {
        game.settings += mapOf("TadSync" to "Lead", "GlitterSlot" to "5")
        var left = 0L
        play(24) { // the boost has 65 s left just as a full bag is being emptied
            if (game.boost == null && game.converting && game.bag > 0.6) { game.bag = 1.0; left = game.now(); game.boost = Boost("Bamboo", left + 65) }
            if (game.converting && game.glitters.isEmpty() && left != 0L) game.bag = maxOf(game.bag, 0.5)
        }
        assertTrue("from the hive in time: ${game.glitters.map { it - left }}", game.glitters.size == 1 && game.glitters[0] - left in 5..64)
        assertEquals("then its own field until the next booster: ${game.statuses}", "Pine Tree", fields().last())
    }

    @Test fun aFullBagGoesHomeAfterTheGlitter() {
        game.settings += mapOf("TadSync" to "Lead", "GlitterSlot" to "5", "ConvertBalloon" to "Never")
        game.boost = Boost("Bamboo", game.now() + 900)
        var from = 0
        play(14) { // the bag gets full with more than a minute left, and emptying it takes longer than that
            if (from == 0 && game.place == FakeBeeSwarm.Place.FIELD && game.bag > 0.9) { from = game.statuses.size; game.boost = Boost("Bamboo", game.now() + 110) }
            if (from > 0 && game.converting && game.glitters.isEmpty()) game.bag = maxOf(game.bag, 0.5)
        }
        val s = game.statuses.drop(from)
        assertTrue("the glitter comes before the honey: $s", from > 0 && s.indexOfFirst { "used a glitter" in it } in 0 until s.indexOf("making honey") && s.none { "problem" in it })
    }

    @Test fun snowflakesWhileTheLeaderMakesHoney() {
        game.settings += mapOf("TadSync" to "Follow", "SnowflakeSlot" to "3", "FieldUntilMins1" to "120")
        var from = 0L; var to = 0L
        play(12) {
            if (from == 0L && game.place == FakeBeeSwarm.Place.FIELD && game.bag > 0.2) { from = game.clock.ms(); game.leaderConverts = true }
            if (from != 0L && to == 0L && game.clock.ms() - from > 90_000) { to = game.clock.ms(); game.leaderConverts = false }
        }
        assertTrue("about 30 in 90 s: ${game.snowflakes.size}", game.snowflakes.size in 24..31)
        assertTrue("only then, never faster", game.snowflakes.all { it in from..to } && game.snowflakes.zipWithNext().all { (a, b) -> b - a >= 3000 })
        assertEquals("a follower does not call others", 0, game.saidHoney)
    }

    @Test fun theLeaderSaysWhenItMakesHoney() {
        game.settings += mapOf("TadSync" to "Lead")
        game.balloonFill = 40.0
        play(12)
        assertTrue("${game.saidHoney}", game.saidHoney >= 30 && game.snowflakes.isEmpty())
    }

    @Test fun onlyTheLeaderUsesGlitter() {
        game.settings += mapOf("TadSync" to "Follow", "GlitterSlot" to "5")
        game.boost = Boost("Bamboo", game.now() + 200)
        play(6)
        assertEquals(0, game.glitterTaps)
    }

    @Test fun confirmsEnzymesDuringStationaryGathering() {
        game.settings += mapOf("TadSync" to "Lead", "FieldPattern1" to "Stationary", "EnzymesSlot" to "4")
        var start = 0L
        play(5) {
            if (game.holding && start == 0L) {
                start = game.now()
                game.boost = Boost("Pine Tree", start + 900)
            }
        }
        assertEquals("${game.statuses}", 1, game.enzymes.size)
        assertTrue("${game.statuses}", game.enzymes.single() - start in 0..1 && "used enzymes" in game.statuses)
    }

    @Test fun enzymesEveryTenMinutesOfABoost() {
        game.settings += mapOf("TadSync" to "Lead", "GlitterSlot" to "5", "EnzymesSlot" to "4", "ConvertBalloon" to "Every", "ConvertMins" to "8")
        game.balloonFill = 40.0
        var start = 0L; var end = 0L
        play(50) {
            if (game.boost == null && start == 0L && fields().size >= 2) { start = game.now(); game.boost = Boost("Bamboo", start + 900) }
            game.boost?.let { end = it.until }
        }
        val at = game.enzymes.map { it - start }
        assertTrue("only in the boost: $at, boost ${end - start}", at.size in 3..4 && at[0] in 0..90 && game.enzymes.all { it < end })
        assertTrue("ten minutes apart: $at", at.zipWithNext().all { (a, b) -> b - a in 600..640 })
        assertTrue("the glitter still works: ${game.statuses}", game.glitters.size == 1 && game.statuses.none { "problem" in it })
    }

    @Test fun enzymesThatDoNotShowAreNotWasted() {
        game.settings += mapOf("TadSync" to "Lead", "EnzymesSlot" to "4", "LastEnzymes" to "${game.now() - 500}")
        game.enzymesShow = false
        val start = game.now()
        game.boost = Boost("Bamboo", start + 650)
        play(12)
        assertTrue("two taps, and not before the ten minutes are over: ${game.enzymes.map { it - start }}", game.enzymes.size == 2 && game.enzymes[0] - start in 100..140)
    }

    @Test fun noEnzymesWithoutASlot() {
        game.settings += mapOf("TadSync" to "Lead")
        game.boost = Boost("Bamboo", game.now() + 900)
        play(12)
        assertEquals(0, game.enzymes.size)
    }

    @Test fun theWayHomeFromBambooUsesAPortal() {
        game.settings += mapOf("TadSync" to "Lead", "SyncPatternBamboo" to "CornerXSnake")
        game.boost = Boost("Bamboo", game.now() + 400)
        play(9)
        assertTrue("${game.statuses}", game.shopped > 0 && game.honey >= 1 && game.statuses.none { "cannon" in it || "problem" in it })
        assertEquals("shift lock is off again after Bamboo", "Pine Tree" to false, fields().last() to game.shiftLock)
    }

    @Test fun aPatternBringsItsSetup() {
        val own = mapOf("TadSync" to "Follow", "FieldName1" to "Bamboo", "FieldUntilPack1" to "50", "FieldPatternShift1" to "1", "SyncPatternBamboo" to "bambalt2", "SyncPatternBlueFlower" to "bambalt2")
        TadSync.field("Bamboo", own::get).let { assertEquals(listOf("bambalt2", "gtf-bamboo-dullyalt", 100, false, false), listOf(it.pattern, it.path, it.percent, it.shiftLock, it.walkBack)) }
        assertEquals("only in its own field", "bambalt2" to "gtf-blueflower", TadSync.field("Blue Flower", own::get).let { it.pattern to it.path })
        assertEquals("another sprinkler spot takes the usual way", "gtf-pinetree", Field.named("Pine Tree").with { if (it == "pattern") "Bowl" else null }.path)
        val spot = mapOf("pattern" to "Kettle", "sprinkler" to "Center")
        assertEquals("the corner way only for the spot it was made for", listOf("gtf-pinetree-dully", "gtf-pinetree"),
            listOf("1", "7").map { d -> Field.named("Pine Tree").with { if (it == "distance") d else spot[it] }.path })
        assertEquals(9, Field.Setup.patterns.size)
        val natro = java.io.File(System.getProperty("natro"))
        for (p in Field.Setup.patterns) {
            val setup = Field.all.keys.firstNotNullOf { Field.Setup.of(p, it) }
            assertTrue(p, java.io.File(natro, "patterns/$p.ahk").exists() && java.io.File(natro, "paths/${setup.path}.ahk").exists())
            assertEquals("$p has every setting", Field.named("Bamboo").let { f -> Options.FIELD.keys.filter { runCatching { f.default(it) }.isSuccess }.toSet() }, setup.values.keys)
        }
    }

    @Test fun settingsForABoostedField() {
        val own = mapOf("TadSync" to "Follow", "FieldName1" to "Pine Tree", "FieldPattern1" to "Kettle", "FieldUntilPack1" to "80", "SyncPatternBamboo" to "Snake")
        assertEquals("Kettle" to 80, TadSync.field("Pine Tree", own::get).let { it.pattern to it.percent })
        assertEquals("Snake", TadSync.field("Bamboo", own::get).pattern)
        assertEquals("CornerXSnake", TadSync.field("Blue Flower", own::get).pattern)
        assertEquals("Lines", TadSync.field("Pine Tree", (own + ("SyncPatternPineTree" to "Lines"))::get).pattern)
        assertEquals(17, Options.all(own::get).count { it.name.startsWith("SyncPattern") && it.check(it.default) == it.default })
        assertTrue(Options.all { null }.none { it.name.startsWith("SyncPattern") })
        assertTrue("a copy keeps each account's part", Options.copy(own::get).keys.none { "Sync" in it })
    }

    private fun play(minutes: Int, trouble: () -> Unit = {}) = game.play(minutes, trouble)
}
