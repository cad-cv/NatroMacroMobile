// Reads the honey counter at the top of the screen, digit by digit (shapes in resources/honey.txt, scripts/natro_report.py has the icons).
// Entry points: Honey.read for one picture, Honey.agree for two in a row.
package bss.engine

import kotlin.math.abs
import kotlin.math.floor

object Honey {
    /** The only rows of the screen that are looked at. */
    val ROWS = 38..57
    private const val X0 = 268
    private const val X1 = 402
    private const val Y0 = 39
    private const val Y1 = 55
    private const val PILL = 283 // last column under Roblox's buttons
    private val EDGE = 283.0..286.0 // the button's soft edge, a mix of both: tells nothing about the first digit
    private const val LEFT = 278.1
    private const val TOP = 41.6
    private const val DIGIT = 7.5 // width of a digit and a comma in a number of 12 digits
    private const val COMMA = 4.4
    private const val HEIGHT = 9.0
    private const val GH = 10
    private const val GW = 15
    private const val WORST = 0.06 // of a single digit: right ones have at most 0.05, a tinted screen 0.07 or more
    private const val REST = 0.02 // ink behind the number, where there must be none

    private val shapes: List<DoubleArray> = Honey::class.java.getResourceAsStream("/honey.txt")!!.reader().readLines().drop(1)
        .chunked(GH + 1).map { rows -> DoubleArray(GH * GW) { rows[1 + it / GW][it % GW].digitToInt(16) / 15.0 } }

    /**
     * How yellow each pixel is, 0 to 1. Roblox's button with the headphones covers the first digit, but lets a tenth of it through,
     * and its own color never changes, so the digit is still exact in the picture although nobody can see it.
     */
    private fun ink(f: Frame): (Int, Int) -> Double {
        val covered = (270..280 step 2).all { x -> f[x, 38].let { maxOf(it.r, it.g, it.b) } < 45 && f[x, 54].let { maxOf(it.r, it.g, it.b) } < 45 }
        val a = Array(Y1 - Y0) { y -> DoubleArray(X1 - X0) { x ->
            val v = f[X0 + x, Y0 + y].let { it.r - it.b }
            (if (covered && X0 + x <= PILL) (v + 3) / 11.0 else (v - 10) / 110.0).coerceIn(0.0, 1.0) } }
        return { x, y -> if (y in Y0 until Y1 && x in X0 until X1) a[y - Y0][x - X0] else 0.0 }
    }

    /** Longer numbers are printed smaller. More than 12 digits were never seen, so several sizes are tried. */
    private fun sizes(digits: Int) = when { digits <= 11 -> listOf(1.12, 1.1); digits == 12 -> listOf(1.0, 0.97); else -> listOf(0.88, 0.9, 0.92, 0.94) }

    /** The honey, or null if it cannot be read for sure. */
    fun read(f: Frame): Long? {
        val ink = ink(f)
        var best = Double.MAX_VALUE; var number: Long? = null
        for (digits in 7..13) for (size in sizes(digits)) for (dx in listOf(-0.4, 0.0, 0.4)) for (dy in listOf(-0.5, 0.0, 0.5)) {
            var x = LEFT + dx; var sum = 0.0; var worst = 0.0; var n = 0L
            if (x + (digits * DIGIT + (digits - 1) / 3 * COMMA) * size > X1 - 1) continue
            for (i in 0 until digits) {
                if (i > 0 && (digits - i) % 3 == 0) x += COMMA * size
                val seen = cell(ink, x, TOP + dy, size)
                val clear = BooleanArray(GW) { i > 0 || x + (it + 0.5) * DIGIT * size / GW - 0.5 !in EDGE }
                val scores = shapes.map { s -> var e = 0.0; var cells = 0; for (k in s.indices) if (clear[k % GW]) { val d = s[k] - seen[k]; e += d * d; cells++ }; e / cells }
                val digit = scores.indices.minBy(scores::get)
                sum += scores[digit]; worst = maxOf(worst, scores[digit]); n = n * 10 + digit
                x += DIGIT * size
            }
            val end = x.toInt() + 1
            var after = 0.0
            for (y in 40..53) for (k in 0..5) after += ink(end + k, y)
            after /= 14 * 6
            val score = sum / digits + after * 2
            if (score < best) { best = score; number = n.takeIf { worst < WORST && after < REST } }
        }
        return number
    }

    /** One place of the number, resampled to the grid of the shapes. */
    private fun cell(ink: (Int, Int) -> Double, left: Double, top: Double, size: Double) = DoubleArray(GH * GW) { k ->
        val x = left + (k % GW + 0.5) * DIGIT * size / GW - 0.5
        val y = top + (k / GW + 0.5) * HEIGHT * size / GH - 0.5
        val a = floor(x).toInt(); val b = floor(y).toInt(); val fx = x - a; val fy = y - b
        (1 - fy) * ((1 - fx) * ink(a, b) + fx * ink(a + 1, b)) + fy * ((1 - fx) * ink(a, b + 1) + fx * ink(a + 1, b + 1))
    }

    /** Two readings a moment apart: the counter only moves a little, so a wrong digit shows. */
    fun agree(before: Long, after: Long) = abs(after - before) <= maxOf(before, after) / 50
}
