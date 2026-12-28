// Reads the game's blue messages at the bottom right. So far only the one that names the field a booster has boosted:
// Activated "Blue Flower Field Boost" x 3. Entry point: Messages.boosted.
package bss.engine

object Messages {
    private const val LEFT = 656
    private const val WIDTH = 290
    private const val ROWS = 17
    private val KINDS = listOf("Field", "Forest", "Patch") // Pine Tree Forest, Pumpkin Patch; any field may have any of them
    private const val WORD = "vated" // of "Activated": a full hotbar covers its beginning while the message is the newest one. Real ones up to 0.17, others from 0.42
    private const val MATCH = 0.3
    private const val MARGIN = 0.04 // to the second best name
    private val ENDS = listOf(intArrayOf(657, 658, 659, 660), intArrayOf(938, 940, 942, 944)) // one is enough: a full hotbar covers the left one
    private val letters = Letters("/message_letters.txt", ROWS)

    /** The field in the newest message about a field boost, or null. */
    fun boosted(f: Frame): String? {
        val tops = ENDS.flatMap { end ->
            val found = ArrayList<Int>()
            var y = 539
            while (y >= 300) {
                var n = 0
                while (y - n >= 300 && end.all { box(f[it, y - n]) }) n++
                if (n in ROWS..ROWS + 1) found += y - n + 1 // between two pixel rows the box looks one higher
                y -= maxOf(n, 1)
            }
            found
        }
        return tops.distinct().sortedDescending().firstNotNullOfOrNull { name(f, it) }
    }

    /** The message box is blue whatever is behind it. */
    private fun box(p: Int) = p.b >= 95 && p.b - p.r >= 60 && p.g - p.r >= 6 && p.b - p.g >= 35 && p.r <= 110

    private fun ink(f: Frame, top: Int): Array<DoubleArray> {
        val red = Array(ROWS) { y -> IntArray(WIDTH) { x -> f[LEFT + x, top + y].r } }
        val all = red.flatMap { it.asList() }.sorted()
        val paper = all[all.size / 2]
        val white = maxOf(all[all.size * 99 / 100], paper + 40)
        return Array(ROWS) { y -> DoubleArray(WIDTH) { x -> ((red[y][x] - paper).toDouble() / (white - paper)).coerceIn(0.0, 1.0).let { if (it > 0.12) it else 0.0 } } }
    }

    private fun name(f: Frame, top: Int): String? = scores(f, top)?.takeIf { it[0].second < MATCH && it[1].second - it[0].second > MARGIN }?.get(0)?.first

    /** How well each field fits the message whose first row is [top], best first; null if it does not say "...vated". The text can sit a row higher or lower. */
    internal fun scores(f: Frame, top: Int): List<Pair<String, Double>>? {
        val ink = ink(f, top)
        val none = DoubleArray(WIDTH)
        val (seen, start) = listOf(ink, ink.drop(1).toTypedArray() + none, arrayOf(none) + ink.dropLast(1)).map { it to letters.score(it, WORD, part = true) }.minBy { it.second }
        return if (start > MATCH) null else Field.all.keys.map { it to KINDS.minOf { kind -> letters.score(seen, "$it $kind Boost", part = true) } }.sortedBy { it.second }
    }
}
