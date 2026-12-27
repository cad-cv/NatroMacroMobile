// Reads haste from the row of buff icons, after DetectMovespeed in Natro's lib/Walk.ahk.
// Not read yet: haste+, bears, super smoothie and oil, because no screenshots of them exist so far.
package bss.engine

object BuffReader {
    /** The only rows of the screen that are looked at. */
    val ROWS = 80..106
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

    /** White icon with a grey figure. Melody has the same white, but a nearly black note. */
    private fun runner(f: Frame, x0: Int): Boolean {
        if ((2..24).any { k -> f[x0 + k, BOTTOM].let { minOf(it.r, it.g, it.b) < 232 || maxOf(it.r, it.g, it.b) > 247 } }) return false
        var figure = 0
        for (y in 85..102) for (k in 4..(if (y < TOP) 11 else 7)) { // the counter x10 starts at column 8
            val light = f[x0 + 2, y].g.coerceAtLeast(1) // the used up part of a buff is dimmed
            val ratio = f[x0 + k, y].g.toDouble() / light
            if (ratio < 0.3) return false
            if (ratio < 0.75) figure++
        }
        return figure >= 5
    }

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
