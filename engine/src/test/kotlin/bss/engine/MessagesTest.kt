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

    @Test fun realBoosts() {
        for ((file, field) in listOf("blue-flower" to "Blue Flower", "bamboo-1" to "Bamboo", "bamboo-2" to "Bamboo", "pine-tree-1" to "Pine Tree", "pine-tree-2" to "Pine Tree")) assertEquals(file, field, Messages.boosted(real(file)))
    }

    /** Everything else the game says there is not a boost, "Activated "Red Boost"" included. */
    @Test fun otherMessages() {
        val all = ImageIO.read(javaClass.getResource("/messages/strips.png"))
        for (i in 0 until all.height / 17) assertEquals("message $i", null, Messages.boosted(frame { px ->
            for (y in 0 until 17) for (x in 0 until all.width) px[(400 + y) * 960 + 656 + x] = all.getRGB(x, 17 * i + y) }))
        assertEquals(null, Messages.boosted(frame { }))
    }

    /** Messages for fields we have no picture of, put together from the real letters. */
    @Test fun everyFieldIsTold() {
        val shapes = javaClass.getResource("/message_letters.txt")!!.readText().lines().drop(1).filter { it.isNotEmpty() }.chunked(18).groupBy({ it[0][0] }, { it.drop(1) })
        for (field in Field.all.keys) for (variant in 0..11) {
            val f = frame { px ->
                for (y in 400 until 417) for (x in 656 until 946) px[y * 960 + x] = 0xFF2458A5.toInt()
                var x = 672
                for (c in "Activated  $field ${listOf("Field", "Forest", "Patch")[variant / 4]} Boost") {
                    if (c == ' ') { x += 4; continue }
                    val shape = shapes.getValue(c).let { it[variant % it.size] }
                    for (y in 0 until 17) for (i in shape[y].indices) { val v = shape[y][i].digitToInt(16) / 15.0
                        px[(400 + y) * 960 + x + i] = 0xFF000000.toInt() or ((36 + v * 210).toInt() shl 16) or ((88 + v * 160).toInt() shl 8) or (165 + v * 85).toInt() }
                    x += shape[0].length + if (variant % 2 == 0) 0 else 1
                }
                check(x < 942) { "$field is too long" }
            }
            assertEquals("$field $variant", field, Messages.boosted(f))
            val (best, second) = Messages.scores(f, 400)!!
            assertTrue("$field: ${best.second} against ${second.first} ${second.second}", second.second - best.second > 0.04)
        }
    }

    @Test fun showScores() { // the margins, for docs and for setting MATCH
        val out = File("build/message-scores.txt").printWriter()
        for ((file, top) in listOf("blue-flower" to 473, "bamboo-1" to 500, "bamboo-2" to 474, "pine-tree-1" to 473, "pine-tree-2" to 500)) out.println("$file ${Messages.scores(real(file), top)?.take(3)?.joinToString { "%s %.3f".format(it.first, it.second) }}")
        out.close()
    }
}
