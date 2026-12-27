// Reads haste from the row of buff icons, after DetectMovespeed in Natro's lib/Walk.ahk.
// Not read yet: haste+, bears, super smoothie and oil, because no screenshots of them exist so far.
package bss.engine

object BuffReader {
    /** The only rows of the screen that are looked at. */
    val ROWS = 80..106
    private const val MATCH = 0.7 // the real icon scores 0.78 to 1.00, the best of 7000 wrong places 0.53
    private const val PITCH = 27.5 // width of one icon
    private const val CELLS = 34
    private const val TOP = 94 // first row of the counters
    private const val BOTTOM = 106 // last row of the icons; it loses its color last when a buff runs out
    private val digits: Map<Int, List<String>> = BuffReader::class.java.getResourceAsStream("/digits.txt")!!.reader().readLines().drop(1)
        .chunked(14).associate { it[0].toInt() to it.drop(1) }

    /** Haste and coconut haste have the same icon; the first one is haste with its stacks. */
    fun read(f: Frame): Buffs {
        val found = (0 until CELLS).mapNotNull { n -> Math.round(n * PITCH).toInt().let { x -> listOf(x, x - 1, x + 1).firstOrNull { it >= 0 && runner(f, it) } } }
        return Buffs(haste = found.firstOrNull()?.let { stacks(f, it) } ?: 0, coconutHaste = found.size > 1)
    }

    private val icon = BuffReader::class.java.getResourceAsStream("/haste.txt")!!.reader().readLines().drop(1)
        .flatMapIndexed { j, row -> row.indices.filter { row[it] != '.' }.map { Triple(it, ROWS.first + j, row[it] == 'o') } }
    private val figure = icon.filter { it.third }
    private val white = icon.filterNot { it.third }

    /** The runner keeps its grey even where the icon is used up. The lowest rows stay white until the end; their left edge may
     *  be covered by a neighbor, because icons grow for a moment when their number changes. */
    private fun runner(f: Frame, x0: Int): Boolean {
        fun litRow(y: Int) = (4..7).count { k -> lit(f[x0 + k, y]) } >= 3
        if (!litRow(BOTTOM) || !litRow(BOTTOM - 1)) return false
        if (figure.count { (k, y) -> grey(f[x0 + k, y]) } < figure.size * MATCH) return false
        val rows = white.filter { (k, y) -> k > 2 && litRow(y) }
        return rows.count { (k, y) -> lit(f[x0 + k, y]) } >= rows.size * MATCH
    }

    /** Pure light grey; the "Tap" boxes nearby are slightly blue. */
    private fun lit(p: Int) = minOf(p.r, p.g, p.b) >= 236 && maxOf(p.r, p.g, p.b) <= 244 && maxOf(p.r, p.g, p.b) - minOf(p.r, p.g, p.b) <= 2
    private fun grey(p: Int) = minOf(p.r, p.g, p.b).let { it >= 110 && maxOf(p.r, p.g, p.b) - it <= 28 } && maxOf(p.r, p.g, p.b) <= 175

    private fun stacks(f: Frame, x0: Int): Int {
        val best = digits.mapValues { (_, rows) -> (-1..1).maxOf { dx -> (0..1).maxOf { dy -> match(f, x0 + 8 + dx, TOP + dy, rows) } } }.maxBy { it.value }
        return if (best.value > 0.8) best.key else 1
    }

    private fun match(f: Frame, x: Int, top: Int, rows: List<String>): Double {
        var black = 0; var blackOk = 0; var white = 0; var whiteOk = 0
        rows.take(BOTTOM - top + 1).forEachIndexed { j, row ->
            row.forEachIndexed { i, c ->
                val p = f[x + i, top + j]
                if (c == 'o') { black++; if (maxOf(p.r, p.g, p.b) < 0x70) blackOk++ }
                if (c == '#') { white++; if (minOf(p.r, p.g, p.b) > 150) whiteOk++ }
            }
        }
        return minOf(blackOk.toDouble() / black, whiteOk.toDouble() / white)
    }
}

/** Icons bounce and slide when a buff changes, so a new reading counts once it has held for a moment. */
class BuffTracker(private val clock: Clock) {
    var current = Buffs()
        private set
    private var next = current
    private var since = 0L

    /** Returns true if [current] changed. */
    fun see(b: Buffs): Boolean {
        if (b != next) { next = b; since = clock.ms() }
        if (next == current || clock.ms() - since < HOLD_MS) return false
        current = next
        return true
    }

    private companion object { const val HOLD_MS = 300 }
}
