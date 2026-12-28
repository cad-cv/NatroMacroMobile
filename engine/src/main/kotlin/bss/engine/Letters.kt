// Compares text on the screen with a name we look for, by the shapes of its letters. Used by Titles (items) and Messages (boosts).
package bss.engine

/** Shapes from [resource]: a line with the letter, then [rows] rows of ink from 0 to f. */
class Letters(resource: String, private val rows: Int) {
    private val shapes: Map<Char, List<Array<DoubleArray>>> = Letters::class.java.getResourceAsStream(resource)!!.reader().readLines().drop(1)
        .chunked(rows + 1).groupBy({ it[0][0] }, { r -> Array(rows) { y -> DoubleArray(r[1].length) { x -> r[y + 1][x].digitToInt(16) / 15.0 } } })

    /** The usual ink of each letter. */
    private val weight = shapes.mapValues { (_, all) -> all.map { s -> s.sumOf { it.sum() } }.average() }

    /** How much ink differs if the letters of [name] are laid over [ink] as well as possible, as a part of all ink (0 = same).
        [part]: the name can stand anywhere in [ink], and what is left and right of it does not count. */
    fun score(ink: Array<DoubleArray>, name: String, part: Boolean = false): Double {
        val width = ink[0].size
        val before = DoubleArray(width + 1)
        for (x in 0 until width) before[x + 1] = before[x] + ink.sumOf { it[x] }
        if (before[width] < 20) return 1.0
        var ends = before // cost of a beginning of the name that ends at column x
        var gap = 0..0
        for ((i, letter) in name.withIndex()) {
            if (letter == ' ') { gap = 3..8; continue }
            val starts = if (i == 0) (if (part) DoubleArray(width + 1) else before) else DoubleArray(width + 1) { x ->
                gap.minOf { g -> if (x - g in 0..width) ends[x - g] + (if (g > 0) before[x] - before[x - g] else 0.0) else NEVER } }
            val next = DoubleArray(width + 1) { NEVER }
            for (shape in shapes[letter] ?: return 1.0) for (x in 0..width - shape[0].size) if (starts[x] < NEVER) {
                val cost = starts[x] + difference(ink, shape, x)
                if (cost < next[x + shape[0].size]) next[x + shape[0].size] = cost
            }
            ends = next
            gap = -1..3
        }
        return if (part) ends.min() / name.filter { it != ' ' }.sumOf { c -> weight.getValue(c) } else (0..width).minOf { ends[it] + before[width] - before[it] } / before[width]
    }

    private fun difference(ink: Array<DoubleArray>, shape: Array<DoubleArray>, x: Int): Double {
        var sum = 0.0
        for (y in shape.indices) for (i in shape[y].indices) sum += kotlin.math.abs(ink[y][x + i] - shape[y][i])
        return sum
    }

    private companion object { const val NEVER = 1e9 }
}
