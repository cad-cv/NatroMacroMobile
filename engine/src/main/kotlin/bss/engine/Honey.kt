// Reads the honey counter at the top of the screen, digit by digit (shapes in resources/honey.txt, scripts/natro_report.py has the icons).
// Entry points: Honey.look (and read) for one picture, Honey.agree for two in a row, HoneyCheck for the whole time.
package bss.engine

import kotlin.math.abs
import kotlin.math.floor

object Honey {
    /** The only rows of the screen that are looked at. */
    val ROWS = 38..57
    /** What is kept of a picture that could not be read, in the format of the test pictures: the counter only, no names and no chat. */
    val KEEP_ROWS = 36..57
    val KEEP_COLUMNS = 262..409
    private const val X0 = 268
    private const val X1 = 402
    private const val Y0 = 39
    private const val Y1 = 57
    private val BARE = 273..276 // the button between its picture and the first digit
    private const val DARK = 70
    private const val PILL = 283 // last column under Roblox's buttons
    private val EDGE = 283.0..286.0 // the button's soft edge, a mix of both: tells nothing about the first digit
    private const val LEFT = 278.1
    private const val TOP = 41.6
    private const val DIGIT = 7.5 // width of a digit and a comma in a number of 12 digits
    private const val COMMA = 4.4
    private const val HEIGHT = 9.0
    private const val FEWEST = 4
    private const val MOST = 15
    private const val BEHIND = 12
    private const val LABEL = 399 // here begins the "(+...)" that shows what was just earned
    private const val FAINT = 0.2
    private const val GAP = 6 // empty columns behind the number; inside it there are fewer
    private val SIZES = 0.75..1.5 // 1 is the size of 12 digits; 11 have 1.11
    private const val GH = 10
    private const val GW = 15
    private const val WORST = 0.06 // of a single digit: right ones have at most 0.05, a tinted screen 0.07 or more
    private const val REST = 0.02 // ink behind the number, where there must be none

    private val shapes: List<DoubleArray> = Honey::class.java.getResourceAsStream("/honey.txt")!!.reader().readLines().drop(1)
        .chunked(GH + 1).map { rows -> DoubleArray(GH * GW) { rows[1 + it / GW][it % GW].digitToInt(16) / 15.0 } }

    /**
     * How yellow each pixel is, 0 to 1. Roblox's button with the headphones covers the first digit, but lets a tenth of it through,
     * so the digit is still exact in the picture although nobody can see it. Light behind the button makes all of it warmer, so each row is measured
     * against the button itself, left of the digit.
     */
    private fun ink(f: Frame): (Int, Int) -> Double {
        val covered = (BARE.first..280).all { x -> f[x, 38].let { maxOf(it.r, it.g, it.b) } < DARK && f[x, 54].let { maxOf(it.r, it.g, it.b) } < DARK }
        val ground = IntArray(Y1 - Y0) { y -> BARE.map { x -> f[x, Y0 + y].let { it.r - it.b } }.sorted()[1] }
        val a = Array(Y1 - Y0) { y -> DoubleArray(X1 - X0) { x ->
            val v = f[X0 + x, Y0 + y].let { it.r - it.b }
            (if (covered && X0 + x <= PILL) (v - ground[y]) / 11.0 else (v - 10) / 110.0).coerceIn(0.0, 1.0) } }
        return { x, y -> if (y in Y0 until Y1 && x in X0 until X1) a[y - Y0][x - X0] else 0.0 }
    }

    /** What one look at the counter gave: the [number], or null and [why] not. */
    class Look(val number: Long?, val why: String)

    /** Columns where a number may end: ink, then nothing for a while. Roblox prints long numbers smaller, so the end and the count of digits give the size. */
    private fun ends(ink: (Int, Int) -> Double): List<Int> {
        val most = DoubleArray(X1 + GAP) { x -> if (x < PILL) 0.0 else (41..53).maxOf { ink(x, it) } }
        return (PILL + 4 until X1 - 1).filter { e -> most[e - 1] > 0.3 && (e until e + GAP).all { most[it] <= 0.3 } }
    }

    private fun units(digits: Int) = digits * DIGIT + (digits - 1) / 3 * COMMA

    /** The honey, or null if it cannot be read for sure. */
    fun read(f: Frame): Long? = look(f).number

    /** Any count of digits from [FEWEST] to [MOST]. */
    fun look(f: Frame): Look {
        val ink = ink(f)
        val ends = ends(ink)
        if (ends.isEmpty()) return Look(null, "no number seen")
        var best = Double.MAX_VALUE; var result = Look(null, "no number seen")
        for (e in ends) for (digits in FEWEST..MOST) for (shift in -3..3) {
            val size = (e + shift * 0.5 - LEFT) / units(digits)
            if (size !in SIZES) continue
            for (dx in listOf(0.0, -0.4, 0.4)) for (dy in listOf(0.0, -0.5, 0.5)) {
                var x = LEFT + dx; var sum = 0.0; var n = 0L
                var worst = 0.0; var where = 0
                for (i in 0 until digits) {
                    if (i > 0 && (digits - i) % 3 == 0) x += COMMA * size
                    val seen = cell(ink, x, TOP + dy, size)
                    val clear = BooleanArray(GW) { i > 0 || x + (it + 0.5) * DIGIT * size / GW - 0.5 !in EDGE }
                    val scores = shapes.map { s -> var d2 = 0.0; var cells = 0; for (k in s.indices) if (clear[k % GW]) { val d = s[k] - seen[k]; d2 += d * d; cells++ }; d2 / cells }
                    val digit = scores.indices.minBy(scores::get)
                    sum += scores[digit]; n = n * 10 + digit
                    if (scores[digit] > worst) { worst = scores[digit]; where = i + 1 }
                    x += DIGIT * size
                    if (sum / digits >= best) break // cannot win any more
                }
                if (sum / digits >= best) continue
                val end = x.toInt() + 1
                var after = 0.0
                // Wider than a comma, so that the first digits of a longer number never count as all of it. Faint light is only the field behind.
                for (y in 40..53) for (k in 0 until BEHIND) if (end + k < LABEL) after += maxOf(0.0, ink(end + k, y) - FAINT)
                after /= 14 * BEHIND
                val score = sum / digits + after * 2
                if (score >= best) continue
                best = score
                val why = when {
                    worst >= WORST -> "digit $where of $digits unclear (%.3f, limit $WORST)".format(java.util.Locale.ROOT, worst)
                    after >= REST -> "something right behind the $digits digits"
                    else -> ""
                }
                result = Look(n.takeIf { why == "" }, why)
            }
        }
        return result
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

/**
 * Decides which readings to believe. A small change is taken at once. A big one, up or down, may be a wrong digit or may be honey that was spent,
 * so it has to be seen in [TIMES] looks in a row; a wrong digit seldom comes back the same way.
 */
class HoneyCheck {
    /** The last reading that was believed. */
    var last: Long? = null
        private set
    private var waiting: Long? = null
    private var seen = 0

    fun believe(value: Long): Boolean {
        val before = last
        if (before == null || !Honey.agree(before, value)) {
            // Honey goes on rising between two looks, a lot of it compared with what is left after spending.
            seen = if (waiting?.let { value >= it - it / 50 && value <= it + it / 2 } == true) seen + 1 else 1
            waiting = value
            if (seen < if (before == null) 2 else TIMES) return false
        }
        last = value; waiting = null; seen = 0
        return true
    }

    private companion object { const val TIMES = 3 }
}
