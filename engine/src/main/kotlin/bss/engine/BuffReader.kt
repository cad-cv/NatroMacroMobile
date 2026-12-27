// Reads haste from the row of buff icons, after DetectMovespeed in Natro's lib/Walk.ahk.
// Not read yet: haste+, bears, super smoothie and oil, because no screenshots of them exist so far.
package bss.engine

object BuffReader {
    /** The only rows of the screen that are looked at. */
    val ROWS = 80..106
    private const val MATCH = 0.8 // the real icon scores 1.00, the best of 7000 wrong places 0.53
    private const val PITCH = 27.5 // width of one icon
    private const val CELLS = 34
    private const val TOP = 94 // first row of the counters
    private const val BOTTOM = 106 // last row of the icons; it loses its color last when a buff runs out
    private val digits: Map<Int, List<String>> = BuffReader::class.java.getResourceAsStream("/digits.txt")!!.reader().readLines().drop(1)
        .chunked(14).associate { it[0].toInt() to it.drop(1) }

    /** Haste and coconut haste have the same icon; the first one is haste with its stacks. */
    fun read(f: Frame): Buffs {
        val found = (0 until CELLS).map { Math.round(it * PITCH).toInt() }.filter { runner(f, it) }
        return Buffs(haste = found.firstOrNull()?.let { stacks(f, it) } ?: 0, coconutHaste = found.size > 1)
    }

    private val icon = BuffReader::class.java.getResourceAsStream("/haste.txt")!!.reader().readLines().drop(1)
        .flatMapIndexed { j, row -> row.indices.filter { row[it] != '.' }.map { Triple(it, ROWS.first + j, row[it] == 'o') } }
    private val figure = icon.filter { it.third }
    private val white = icon.filterNot { it.third }

    /** The runner keeps its grey even where the icon is used up; the white must be there wherever its row is still lit. */
    private fun runner(f: Frame, x0: Int): Boolean {
        if (!lit(f[x0 + 2, BOTTOM])) return false
        if (figure.count { (k, y) -> grey(f[x0 + k, y]) } < figure.size * MATCH) return false
        val rows = white.filter { (_, y) -> lit(f[x0 + 2, y]) }
        return rows.count { (k, y) -> lit(f[x0 + k, y]) } >= rows.size * MATCH
    }

    private fun lit(p: Int) = minOf(p.r, p.g, p.b) >= 232 && maxOf(p.r, p.g, p.b) <= 247
    private fun grey(p: Int) = minOf(p.r, p.g, p.b).let { it >= 110 && maxOf(p.r, p.g, p.b) - it <= 28 } && maxOf(p.r, p.g, p.b) <= 175

    private fun stacks(f: Frame, x0: Int): Int {
        val best = digits.mapValues { (_, rows) -> match(f, x0 + 8, rows) }.maxBy { it.value }
        return if (best.value > 0.8) best.key else 1
    }

    private fun match(f: Frame, x: Int, rows: List<String>): Double {
        var black = 0; var blackOk = 0; var white = 0; var whiteOk = 0
        rows.forEachIndexed { j, row ->
            row.forEachIndexed { i, c ->
                val p = f[x + i, TOP + j]
                if (c == 'o') { black++; if (maxOf(p.r, p.g, p.b) < 0x70) blackOk++ }
                if (c == '#') { white++; if (minOf(p.r, p.g, p.b) > 150) whiteOk++ }
            }
        }
        return minOf(blackOk.toDouble() / black, whiteOk.toDouble() / white)
    }
}
