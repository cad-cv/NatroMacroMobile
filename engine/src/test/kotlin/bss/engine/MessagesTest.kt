// Reading which field a booster has boosted, from real messages, and that no two field names are mistaken for each other.
package bss.engine

import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagesTest {
    private fun frame(paint: (IntArray) -> Unit) = Frame(960, 540, IntArray(960 * 540) { 0xFF101010.toInt() }.also(paint), 0)
    private fun real(name: String) = frame { px -> ImageIO.read(javaClass.getResource("/messages/$name.png")).let { im ->
        for (y in 0 until im.height) for (x in 0 until im.width) px[(380 + y) * 960 + 640 + x] = im.getRGB(x, y) } }

    private val shapes = javaClass.getResource("/message_letters.txt")!!.readText().lines().drop(1)
        .filter { it.isNotEmpty() }.chunked(18).groupBy({ it[0][0] }, { it.drop(1) })

    /** Use the real message alphabet. Blanks stand in for the unavailable letters Y and g. */
    private fun red(text: String, variant: Int = 0): (IntArray) -> Unit = { px ->
        for (y in 500..516) for (x in 656..945) px[y * 960 + x] = 0xFFC9291E.toInt()
        var x = 681
        for (c in text) {
            if (c == ' ') { x += 5; continue }
            val shape = shapes.getValue(c).let { it[variant % it.size] }
            for (y in 0..16) for (i in shape[y].indices) {
                val v = shape[y][i].digitToInt(16) / 15.0
                px[(500 + y) * 960 + x + i] = 0xFF000000.toInt() or ((201 + v * 54).toInt() shl 16) or
                    ((41 + v * 214).toInt() shl 8) or (30 + v * 225).toInt()
            }
            x += shape[0].length + variant % 2
        }
        for (y in 500..516) for (i in 656..692) px[y * 960 + i] = 0xFFB4B4B4.toInt()
    }

    @Test fun recognizesOnlyTheMissedFieldWarning() {
        for (variant in 0..3) {
            val f = frame(red(" ou must be standin  in a field", variant))
            assertTrue(Hud.refused(f))
            assertTrue(Messages.outsideField(f))
            assertEquals(null, Messages.boosted(f))
            for (other in listOf("must be standin", "in a field", "Activated Pine Tree Forest Boost", "")) {
                assertEquals(other, false, Messages.outsideField(frame(red(other, variant))))
            }
        }
    }

    /** The bottom right corner of real pictures of 2026-12-31, clone 1: in front of a white floor, a balloon, a dark tree. The game writes this one smaller. */
    @Test fun recognizesTheRealWarning() {
        fun message(name: String) = frame { px -> ImageIO.read(javaClass.getResource("/messages/$name.png")).let { im ->
            for (y in 0 until im.height) for (x in 0 until im.width) px[(496 + y) * 960 + 693 + x] = im.getRGB(x, y) } }
        for (i in 1..4) message("outside-$i").let { f ->
            assertTrue("$i", Hud.refused(f))
            assertTrue("$i", Messages.outsideField(f))
            assertEquals(null, Messages.boosted(f))
        }
        assertEquals("the bag is full", false, Messages.outsideField(message("container-full")))
    }

    /** Only the first sprinkler tells whether the trip missed the field; the others can be a step over its edge. */
    @Test fun aLaterSprinklerOverTheEdgeIsNoReasonToRespawn() {
        val game = FakeBeeSwarm(FakeClock(20_000_000))
        game.settings["SprinklerType"] = "Diamond"
        game.firstSprinklerError = red(" ou must be standin  in a field")
        game.errorAt = 2..3
        game.play(10)
        assertEquals("${game.statuses}", 0, game.respawns)
        assertEquals("two were refused, so all four again on the next trip", 2, game.statuses.count { it == "could not place a sprinkler" })
        assertEquals("${game.statuses}", 8, game.sprinklers)
        assertTrue("${game.statuses}", game.honey >= 2)
    }

    @Test fun recoversFromAMissedFieldButRetriesOrdinarySprinklerRefusalsNextTrip() {
        for (miss in listOf(true, false)) {
            val game = FakeBeeSwarm(FakeClock(20_000_000))
            game.firstSprinklerError = red(if (miss) " ou must be standin  in a field" else "")
            game.play(10)
            assertEquals("${game.statuses}", if (miss) 1 else 0, game.respawns)
            assertEquals("${game.statuses}", 2, game.sprinklers)
            assertTrue("${game.statuses}", game.honey >= 2 && game.joins == 1)
        }
    }

    @Test fun realBoosts() {
        for ((file, field) in listOf("blue-flower" to "Blue Flower", "blue-flower-covered" to "Blue Flower", "bamboo-1" to "Bamboo", "bamboo-2" to "Bamboo", "pine-tree-1" to "Pine Tree", "pine-tree-2" to "Pine Tree")) assertEquals(file, field, Messages.boosted(real(file)))
    }

    /** Everything else the game says there is not a boost, "Activated "Red Boost"" included. */
    @Test fun otherMessages() {
        val all = ImageIO.read(javaClass.getResource("/messages/strips.png"))
        for (i in 0 until all.height / 17) assertEquals("message $i", null, Messages.boosted(frame { px ->
            for (y in 0 until 17) for (x in 0 until all.width) px[(400 + y) * 960 + 656 + x] = all.getRGB(x, 17 * i + y) }))
        assertEquals(null, Messages.boosted(frame { }))
    }

    /** Messages for fields we have no picture of, put together from the real letters. The last slot of a full hotbar hides the beginning of the newest message:
        on 2026-12-28 at 15:34 a Blue Flower boost, already times 3, was missed for that. */
    @Test fun everyFieldIsTold() { told(covered = false); told(covered = true) }

    private fun told(covered: Boolean) {
        for (field in Field.all.keys) for (variant in 0..11) {
            val text = "Activated  $field ${listOf("Field", "Forest", "Patch")[variant / 4]} Boost"
            val width = text.sumOf { c -> if (c == ' ') 4 else shapes.getValue(c).let { it[variant % it.size] }[0].length + variant % 2 } + 32 // the end is: " x 3
            val f = frame { px ->
                for (y in 400 until 417) for (x in 656 until 946) px[y * 960 + x] = 0xFF2458A5.toInt()
                var x = if (covered) 801 - width / 2 else 672 // the game centers it
                for (c in text) {
                    if (c == ' ') { x += 4; continue }
                    val shape = shapes.getValue(c).let { it[variant % it.size] }
                    for (y in 0 until 17) for (i in shape[y].indices) { val v = shape[y][i].digitToInt(16) / 15.0
                        px[(400 + y) * 960 + x + i] = 0xFF000000.toInt() or ((36 + v * 210).toInt() shl 16) or ((88 + v * 160).toInt() shl 8) or (165 + v * 85).toInt() }
                    x += shape[0].length + if (variant % 2 == 0) 0 else 1
                }
                check(x < 942) { "$field is too long" }
                if (covered) { // the slot, and the red "AUTO: OFF" under it
                    for (y in 400..408) for (i in 656..692) px[y * 960 + i] = 0xFFB4B4B4.toInt()
                    for (y in 412..416) for (i in 656..686) px[y * 960 + i] = 0xFF785078.toInt()
                }
            }
            assertEquals("$field $variant ${if (covered) "covered" else ""}", field, Messages.boosted(f))
            val (best, second) = Messages.scores(f, 400)!!
            assertTrue("$field: ${best.second} against ${second.first} ${second.second}", second.second - best.second > 0.04)
        }
    }

    @Test fun showScores() { // the margins, for docs and for setting MATCH
        val out = File("build/message-scores.txt").printWriter()
        for ((file, top) in listOf("blue-flower" to 473, "blue-flower-covered" to 500, "bamboo-1" to 500, "bamboo-2" to 474, "pine-tree-1" to 473, "pine-tree-2" to 500)) out.println("$file ${Messages.scores(real(file), top)?.take(3)?.joinToString { "%s %.3f".format(it.first, it.second) }}")
        out.close()
    }
}
