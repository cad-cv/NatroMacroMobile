// Items from the hotbar every few minutes, and field dice until the own field is boosted.
package bss.engine

import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HotbarTest {
    private val game = FakeBeeSwarm(FakeClock())
    private fun taps(slot: Int) = game.items.filter { it.first == slot }
    private fun set(vararg s: Pair<String, String>) { game.settings += mapOf("FieldPattern1" to "Stationary", "FieldUntilMins1" to "60", "FieldUntilPack1" to "100") + s }

    @Test fun usesAnItemAgainAfterItsMinutes() {
        set("HotbarWhile2" to "Gathering", "HotbarMins2" to "5", "HotbarWhile7" to "Never")
        game.play(18)
        val at = taps(2).map { it.second }
        assertTrue("${game.statuses}", at.size >= 3 && at.zipWithNext().all { (a, b) -> b - a in 300..420 }) // due on the way home: used back in the field
        assertTrue(taps(2).all { it.third == FakeBeeSwarm.Place.FIELD })
        assertEquals(0, taps(7).size)
        assertTrue("used hotbar slot 2" in game.statuses)
    }

    @Test fun atTheHiveOnly() {
        set("HotbarWhile2" to "At Hive", "HotbarMins2" to "1", "FieldUntilMins1" to "2")
        game.play(15)
        assertTrue("${game.statuses}", taps(2).size >= 2 && taps(2).all { it.third == FakeBeeSwarm.Place.HIVE })
    }

    @Test fun twoSlotsTakeTurnsAndTheTimeSurvivesARestart() {
        set("HotbarWhile2" to "Always", "HotbarWhile7" to "Gathering", "HotbarMins7" to "30", "LastHotkey2" to "${game.now() - 60}", "HotbarMins2" to "10")
        game.play(8)
        assertEquals(0 to 1, taps(2).size to taps(7).size)
    }

    @Test fun anEmptySlotIsNotTappedAllTheTime() {
        set("HotbarWhile2" to "Gathering", "HotbarMins2" to "20")
        game.emptySlots += 2
        game.play(15)
        assertEquals("${game.statuses}", 2, taps(2).size)
    }

    @Test fun leavesTheSlotsOfOthersAlone() {
        for (other in Hotbar.OTHERS - "DiceSlot") { set("HotbarWhile2" to "Always", other to "2") }
        game.settings["HotbarWhile2"] = "Gathering"
        for (other in Hotbar.OTHERS) assertTrue(other, Options.find(other) { null }.choices.contains("2"))
        game.play(4)
        assertEquals(0, taps(2).size)
    }

    @Test fun rollsUntilOurFieldIsBoostedAndAgainWhenItIsOver() {
        set("DiceSlot" to "6", "DiceLimit" to "50")
        game.goodDie = 5
        game.play(10)
        assertEquals("${game.statuses}", 5, game.dice)
        assertTrue("${game.statuses}", "field dice: Pine Tree is boosted after 5 dice" in game.statuses)
        assertTrue(taps(6).all { it.third == FakeBeeSwarm.Place.FIELD })
        game.play(12)
        assertTrue("the boost is over: ${game.dice}", game.dice > 5)
    }

    @Test fun neverRollsInABoostedField() {
        set("DiceSlot" to "6")
        game.boostField()
        game.play(8)
        assertEquals(0, game.dice)
    }

    @Test fun anotherFieldsBoostIsNotOurs() {
        set("DiceSlot" to "6", "DiceLimit" to "3")
        game.iconOf = "rose"
        game.boostField()
        game.play(8)
        assertEquals(3, game.dice)
    }

    @Test fun stopsAtTheLimitAlsoAfterARestart() {
        set("DiceSlot" to "6", "DiceLimit" to "4")
        game.play(7)
        assertEquals(4, game.dice)
        game.play(4)
        assertEquals("the same 15 minutes", 4, game.dice)
        assertEquals(1, game.statuses.count { it == "rolling field dice for Pine Tree" })
        game.play(12)
        assertEquals("the next 15 minutes", 8, game.dice)
    }

    @Test fun noDiceLeft() {
        set("DiceSlot" to "6", "DiceLimit" to "50")
        game.emptySlots += 6
        game.play(10)
        assertEquals("${game.statuses}", 3, taps(6).size)
        assertEquals(1, game.statuses.count { "do not work" in it })
    }

    /** Clone 1 rolls in Pine Tree, a die hits Bamboo: it goes there, and the news goes to the others. */
    @Test fun aBlueBoostCallsEverybody() {
        set("DiceSlot" to "6", "DiceFor" to "Blue")
        game.goodDie = 4
        game.iconOf = "bamboo"
        game.play(9)
        assertEquals("${game.statuses}", 4, game.dice)
        assertEquals("Bamboo", game.boost!!.field)
        assertTrue("15 minutes from the roll", game.boost!!.until - taps(6).last().second in 899..900)
        val order = listOf("field dice: Bamboo is boosted after 4 dice", "Bamboo is boosted; going there", "traveling to Bamboo", "gathering in Bamboo").map { game.statuses.indexOf(it) }
        assertTrue("$order ${game.statuses}", order.all { it >= 0 } && order == order.sorted())
        game.play(14)
        assertTrue("back in its own field it rolls again", game.dice > 4 && game.statuses.indexOfLast { it == "traveling to Pine Tree" } > order.last())
    }

    @Test fun aBlueBoostOfTheOwnFieldIsToldToo() {
        set("DiceSlot" to "6", "DiceFor" to "Blue")
        game.goodDie = 2
        game.play(8)
        assertEquals("${game.statuses}", 2 to "Pine Tree", game.dice to game.boost?.field)
        assertTrue(game.statuses.none { "going there" in it })
    }

    /** The icon never shows, only the message: still no die too many, and everybody is called. */
    @Test fun theMessageIsEnough() {
        set("DiceSlot" to "6", "DiceFor" to "Blue")
        game.goodDie = 3
        game.hideIcon = true
        game.boostMessage = "bamboo-1"
        game.play(12)
        assertEquals("${game.statuses}", 3 to "Bamboo", game.dice to game.boost?.field)
        assertTrue("gathering in Bamboo" in game.statuses)
    }

    @Test fun anIconThatGetsLostDoesNotStartTheDiceAgain() {
        set("DiceSlot" to "6")
        game.goodDie = 2
        game.play(5)
        game.hideIcon = true
        game.play(6)
        assertEquals("${game.statuses}", 2, game.dice)
    }

    @Test fun doesNotRollBesideABoosterWeKnowOf() {
        set("DiceSlot" to "6", "DiceFor" to "Blue")
        game.boost = Boost("Pine Tree", game.now() + 900)
        game.play(8)
        assertEquals(0, game.dice)
    }

    @Test fun otherColorsDoNotCount() {
        set("DiceSlot" to "6", "DiceFor" to "Blue", "DiceLimit" to "5")
        game.goodDie = 2
        game.iconOf = "rose"
        game.play(9)
        assertEquals(5 to null, game.dice to game.boost)
    }

    @Test fun forTheOwnFieldNobodyIsCalled() {
        set("DiceSlot" to "6")
        game.goodDie = 2
        game.play(8)
        assertEquals(2 to null, game.dice to game.boost)
    }

    /** The other side: an account that follows goes where the dice of another one hit. */
    @Test fun followersGoToTheBoostedField() {
        set("TadSync" to "Follow")
        game.boost = Boost("Bamboo", game.now() + 900)
        game.play(5)
        assertTrue("${game.statuses}", "gathering in Bamboo" in game.statuses && game.dice == 0)
    }

    @Test fun offByDefault() {
        set()
        game.play(6)
        assertEquals(0, game.items.size)
    }

    /** The quick question agrees with the full reader on every real picture. */
    @Test fun knowsTheBoostOnRealPictures() {
        for (dir in listOf("/boosted", "/icons")) for (file in File(javaClass.getResource(dir)!!.toURI()).listFiles()!!) {
            val strip = ImageIO.read(file)
            val px = IntArray(960 * 540)
            for (y in 0 until strip.height) for (x in 0 until strip.width) px[(y + 80) * 960 + x] = strip.getRGB(x, y)
            val f = Frame(960, 540, px, 0)
            val all = BuffIcons.read(f)
            for (field in Field.all.keys) assertEquals("${file.name} $field", BuffIcons.ofField(field) in all, BuffIcons.boosted(f, field))
        }
    }

    @Test fun settingsStayWithTheAccount() {
        val copied = Options.copy(mapOf("DiceSlot" to "6", "HotbarWhile2" to "Always", "HotbarMins2" to "3")::get)
        assertFalse(copied.keys.any { it == "DiceSlot" || it.startsWith("Hotbar") })
    }
}
