// The health bar on pieces of real screenshots (the file name is the level in percent), and dying in the fake game.
package bss.engine

import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthTest {
    private val game = FakeBeeSwarm(FakeClock(20_000_000))

    @Test fun readsRealBars() {
        val files = File(javaClass.getResource("/health")!!.toURI()).listFiles()!!.sorted()
        assertEquals(10, files.size)
        for (file in files) {
            val part = ImageIO.read(file)
            val px = IntArray(960 * 540)
            for (y in 0 until part.height) for (x in 0 until part.width) px[(y + 30) * 960 + x + 750] = part.getRGB(x, y)
            val level = Health.read(Frame(960, 540, px, 0))
            if (file.name.startsWith("none")) assertEquals(file.name, null, level)
            else assertEquals(file.name, file.name.substringBefore('.').substringBefore('-').toDouble(), level!! * 100, 2.0)
        }
    }

    @Test fun twoMissesSeparatedByAScreenStallDoNotMeanDeath() {
        val health = Health()
        game.place = FakeBeeSwarm.Place.FIELD
        game.appear(0)
        game.health = 0.3
        assertEquals(false, health.died(game.frame(), 0))
        game.health = 1.0
        assertEquals(false, health.died(game.frame(), 100))
        assertEquals(false, health.died(game.frame(), 3000))
        game.health = 0.9
        assertEquals(false, health.died(game.frame(), 3200))
        game.health = 1.0
        repeat(20) { assertEquals(false, health.died(game.frame(), 3400L + 200 * it)) }
    }

    @Test fun goesBackToTheFieldAfterDying() {
        game.settings += mapOf("TadSync" to "Follow", "FieldUntilMins1" to "120")
        game.boost = Boost("Bamboo", game.now() + 900)
        var hurtAt = 0L; var backAt = 0L
        game.play(10) {
            if (hurtAt == 0L && game.place == FakeBeeSwarm.Place.FIELD && game.bag > 0.1) hurtAt = game.now()
            if (hurtAt != 0L && backAt == 0L) game.health = when (game.now() - hurtAt) { in 0..1 -> 0.6; in 2..3 -> 0.3; 4L -> 0.0; else -> 1.0 }
            if (hurtAt != 0L && backAt == 0L && game.statuses.count { it == "gathering in Bamboo" } == 2) backAt = game.now()
        }
        assertTrue("${game.statuses}", "died in Bamboo; going back" in game.statuses && game.statuses.none { "problem" in it })
        assertTrue("took ${backAt - hurtAt} s", backAt - hurtAt in 5..60)
    }

    @Test fun healingIsNotDying() {
        game.settings["FieldUntilMins1"] = "5"
        var start = 0L
        game.play(8) {
            if (start == 0L && game.place == FakeBeeSwarm.Place.FIELD && game.bag > 0.05) start = game.now()
            if (start != 0L) game.health = minOf(1.0, 0.3 + (game.now() - start) * 0.05)
        }
        assertTrue("${game.statuses}", game.statuses.none { "died" in it || "problem" in it })
    }
}
