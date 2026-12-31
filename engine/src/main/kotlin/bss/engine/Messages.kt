// Reads field boosts and the red "You must be standing in a field" message at the bottom right.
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
    fun boosted(f: Frame): String? = tops(f, ::box).firstNotNullOfOrNull { name(f, it) }

    /** Only this wording means a missed field. A nearby sprinkler or an ill-timed jump can also give a red message.
        The hotbar covers the first word and the message alphabet has no lowercase g. */
    fun outsideField(f: Frame): Boolean = tops(f, Hud::redMessage).any { top ->
        val ink = ink(f, top) { it.g }
        alignments(ink).any { line ->
            letters.score(line, "be standin", part = true) < MATCH && letters.score(line, "in a field", part = true) < MATCH
        } || alignments(ink).any(::saysOutside)
    }

    /** "must be standing in a field" as the game writes it: smaller than the other messages, so [letters] does not fit. Real ones differ by up to 0.05. */
    private val outside = Messages::class.java.getResourceAsStream("/outside_field.txt")!!.reader().readLines().filterNot { it.startsWith("#") }
        .map { row -> DoubleArray(row.length) { row[it].digitToInt(16) / 15.0 } }
    private val outsideInk = outside.sumOf { it.sum() }

    private fun saysOutside(ink: Array<DoubleArray>) = (0..WIDTH - outside[0].size).any { x ->
        var off = 0.0
        for (y in outside.indices) for (i in outside[y].indices) off += kotlin.math.abs(ink[y][x + i] - outside[y][i])
        off / outsideInk < MATCH
    }

    private fun tops(f: Frame, background: (Int) -> Boolean): List<Int> =
        ENDS.flatMap { end ->
            val found = ArrayList<Int>()
            var y = 539
            while (y >= 300) {
                var n = 0
                while (y - n >= 300 && end.all { background(f[it, y - n]) }) n++
                if (n in ROWS..ROWS + 1) found += y - n + 1 // between two pixel rows the box looks one higher
                y -= maxOf(n, 1)
            }
            found
        }.distinct().sortedDescending()

    /** The message box is blue whatever is behind it. */
    private fun box(p: Int) = p.b >= 95 && p.b - p.r >= 60 && p.g - p.r >= 6 && p.b - p.g >= 35 && p.r <= 110

    private fun ink(f: Frame, top: Int, channel: (Int) -> Int): Array<DoubleArray> {
        val pixels = IntArray(ROWS * WIDTH) { channel(f[LEFT + it % WIDTH, top + it / WIDTH]) }
        val all = pixels.sortedArray()
        val paper = all[all.size / 2]
        val white = maxOf(all[all.size * 99 / 100], paper + 40)
        return Array(ROWS) { y -> DoubleArray(WIDTH) { x -> ((pixels[y * WIDTH + x] - paper).toDouble() / (white - paper)).coerceIn(0.0, 1.0).let { if (it > 0.12) it else 0.0 } } }
    }

    private fun alignments(ink: Array<DoubleArray>): List<Array<DoubleArray>> {
        val none = DoubleArray(WIDTH)
        return listOf(ink, ink.drop(1).toTypedArray() + none, arrayOf(none) + ink.dropLast(1))
    }

    private fun name(f: Frame, top: Int): String? = scores(f, top)?.takeIf { it[0].second < MATCH && it[1].second - it[0].second > MARGIN }?.get(0)?.first

    /** How well each field fits the message whose first row is [top], best first; null if it does not say "...vated". The text can sit a row higher or lower. */
    internal fun scores(f: Frame, top: Int): List<Pair<String, Double>>? {
        val ink = ink(f, top) { it.r }
        val (seen, start) = alignments(ink).map { it to letters.score(it, WORD, part = true) }.minBy { it.second }
        return if (start > MATCH) null else Field.all.keys.map { it to KINDS.minOf { kind -> letters.score(seen, "$it $kind Boost", part = true) } }.sortedBy { it.second }
    }
}
