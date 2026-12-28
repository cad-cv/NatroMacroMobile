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
