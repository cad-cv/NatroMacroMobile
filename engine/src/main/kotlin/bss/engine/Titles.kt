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

    private val letters = Letters("/letters.txt", ROWS)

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

    fun score(title: Title, name: String) = letters.score(title.ink, name)

    private fun light(p: Int) = (p.r + p.g + p.b) / 3.0
    private const val MATCH = 0.2
}
