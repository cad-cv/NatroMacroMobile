// Reads item names in the inventory by the shapes of their letters (resources/letters.txt), so no planter needs a picture.
// A name on screen is compared with a name we look for: Titles.read finds them, Titles.score compares (0 = same).
package bss.engine

/** One item name: [y] is the top of its light band, [ink] is 24 rows of 0 (paper) to 1 (letter). */
class Title(val y: Int, val ink: Array<DoubleArray>)

object Titles {
    private const val LEFT = 84
    private const val RIGHT = 262
    private const val BAND = 27
    private const val ROWS = 24
    private const val SKIP = 2 // rows of the band above the letters
    private const val NEVER = 1e9

    private val letters: Map<Char, List<Array<DoubleArray>>> = Titles::class.java.getResourceAsStream("/letters.txt")!!.reader().readLines().drop(1)
        .chunked(ROWS + 1).groupBy({ it[0][0] }, { rows -> Array(ROWS) { y -> DoubleArray(rows[1].length) { x -> rows[y + 1][x].digitToInt(16) / 15.0 } } })

    /** The names that are completely visible, from top to bottom. The panel is see-through, so the band is any even light grey. */
    fun read(f: Frame): List<Title> {
        val found = ArrayList<Title>()
        var y = 172
        while (y <= 488 - BAND) {
            val paper = light(f[88, y])
            if (paper in 195.0..240.0 && f[88, y].let { maxOf(it.r, it.g, it.b) - minOf(it.r, it.g, it.b) } < 6 &&
                (0 until BAND).all { k -> kotlin.math.abs(light(f[88, y + k]) - paper) < 4 && kotlin.math.abs(light(f[258, y + k]) - paper) < 4 }) {
                found += Title(y, Array(ROWS) { k -> DoubleArray(RIGHT - LEFT) { x -> ((paper - light(f[LEFT + x, y + SKIP + k])) / (paper * 0.83)).coerceIn(0.0, 1.0) } })
                y += BAND
            } else y++
        }
        return found
    }

    /** The best of [names] for this title, or null if it is none of them. */
    fun match(title: Title, names: List<String>): String? = names.map { it to score(title, it) }.minByOrNull { it.second }?.takeIf { it.second < MATCH }?.first

    /** How much ink differs if the letters of [name] are laid over the title as well as possible, as a part of all ink. */
    fun score(title: Title, name: String): Double {
        val width = title.ink[0].size
        val ink = DoubleArray(width) { x -> title.ink.sumOf { it[x] } }
        val before = DoubleArray(width + 1).also { for (x in 0 until width) it[x + 1] = it[x] + ink[x] }
        if (before[width] < 20) return 1.0
        var ends = before // cost of a beginning of the name that ends at column x
        var gap = 0..0
        for ((i, letter) in name.withIndex()) {
            if (letter == ' ') { gap = 3..8; continue }
            val starts = if (i == 0) before else DoubleArray(width + 1) { x ->
                gap.minOf { g -> if (x - g in 0..width) ends[x - g] + (if (g > 0) before[x] - before[x - g] else 0.0) else NEVER } }
            val next = DoubleArray(width + 1) { NEVER }
            for (shape in letters[letter] ?: return 1.0) for (x in 0..width - shape[0].size) if (starts[x] < NEVER) {
                val cost = starts[x] + difference(title.ink, shape, x)
                if (cost < next[x + shape[0].size]) next[x + shape[0].size] = cost
            }
            ends = next
            gap = -1..3
        }
        return (0..width).minOf { ends[it] + before[width] - before[it] } / before[width]
    }

    private fun difference(ink: Array<DoubleArray>, shape: Array<DoubleArray>, x: Int): Double {
        var sum = 0.0
        for (y in shape.indices) for (i in shape[y].indices) sum += kotlin.math.abs(ink[y][x + i] - shape[y][i])
        return sum
    }

    private fun light(p: Int) = (p.r + p.g + p.b) / 3.0
    private const val MATCH = 0.2
}
