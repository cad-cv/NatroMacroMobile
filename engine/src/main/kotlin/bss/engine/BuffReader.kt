// Reads haste from the row of buff icons, after DetectMovespeed in Natro's lib/Walk.ahk.
// Not read yet: haste+, bears, super smoothie and oil, because no screenshots of them exist so far.
package bss.engine

object BuffReader {
    /** The only rows of the screen that are looked at. */
    val ROWS = 80..106
    private const val MATCH = 0.7
    private const val FIGURE = 0.6 // the real runner scores 0.64 (icon nearly used up) to 1.00, the best wrong place 0.54
    private const val USED_UP = 0.7 // a used up icon: dark grey runner (real 0.81 or more) on nearly black (0.97 or more); wrong places have at most 0.76 of both
    private const val DARK = 0.9
    private const val DULL = 50 // color of the figure on a used up icon: at most 27, other icons 90 or more
    private const val COUNTER = 0.8
    private const val WIDTH = 24 // a little less than one icon
    private const val LAST = 920
    private const val TOP = 94 // first row of the counters
    private const val BOTTOM = 106 // last row of the icons; it loses its color last when a buff runs out
    private val digits: Map<Int, List<String>> = BuffReader::class.java.getResourceAsStream("/digits.txt")!!.reader().readLines().drop(1)
        .chunked(14).associate { it[0].toInt() to it.drop(1) }

    /** Haste and coconut haste have the same icon; the first one is haste with its stacks. [ending]: the last clear stacks; also take an icon without any white left. */
    fun read(f: Frame, ending: Int = 0): Buffs {
        // Every place, not only the usual ones: the icons slide to the left when one before them runs out.
        val found = ArrayList<Int>()
        var x = 0
        while (x <= LAST) {
            if (runner(f, x, ending == 1) == 0.0) { x++; continue }
            val best = (x..x + 4).maxBy { runner(f, it, ending == 1) } // it also matches a step or two beside the true place
            found += best
            x = best + WIDTH
        }
        if (found.isEmpty() && ending > 1 && (0..LAST).any { fading(f, it, ending) }) return Buffs(haste = ending)
        return Buffs(haste = found.firstOrNull()?.let { stacks(f, it) } ?: 0, coconutHaste = found.size > 1)
    }

    /** How much of the first haste icon is still white, 0 to 1: it drains evenly from the top, so this is the share of its time that is left. */
    fun left(f: Frame): Double {
        val x0 = (0..LAST).firstOrNull { runner(f, it, false) > 0 }?.let { x -> (x..x + 4).maxBy { runner(f, it, false) } } ?: return 0.0
        // Its left edge is free of the runner and the counter; one row may be hidden.
        fun edge(y: Int) = (0..3).any { lit(f[x0 + it, y]) }
        var top = BOTTOM + 1
        while (top > ROWS.first && (edge(top - 1) || top - 2 >= ROWS.first && edge(top - 2))) top--
        return (BOTTOM + 1 - top).toDouble() / (BOTTOM + 1 - ROWS.first)
    }

    /** An action sign or its Tap box lies over the icons, so they tell nothing. */
    fun covered(f: Frame): Boolean {
        // The Tap panel moves down four pixels as it settles. The blue "Collect Pollen" sign
        // has no Tap panel, so also check for a full-width colored band with lettering beneath.
        fun white(p: Int) = minOf(p.r, p.g, p.b) > 215 && maxOf(p.r, p.g, p.b) - minOf(p.r, p.g, p.b) <= 24
        fun tap(y: Int) = (334..376 step 3).count { x -> white(f[x, y]) && white(f[x, y + 2]) } >= 14
        if (grey(f[326, 87]) && grey(f[386, 87]) && (tap(82) || tap(86))) return true
        var red = 0
        var blue = 0
        for (x in 336..626 step 5) {
            val p = f[x, 88]
            if (p.r > 90 && p.r - p.g > 50 && p.r - p.b > 50) red++
            if (p.b - p.r > 40 && p.b > 130 && p.r < 200) blue++
        }
        return red >= 54 || blue >= 56 && (94..106 step 2).sumOf { y ->
            (395..626 step 3).count { x -> white(f[x, y]) }
        } >= 50
    }

    private val icon = BuffReader::class.java.getResourceAsStream("/haste.txt")!!.reader().readLines().drop(1)
        .flatMapIndexed { j, row -> row.indices.filter { row[it] != '.' }.map { Triple(it, ROWS.first + j, row[it] == 'o') } }
    private val figure = icon.filter { it.third }
    private val white = icon.filterNot { it.third }
    private val empty = white.filter { (k, y) -> k > 2 && y < TOP } // the ground above the counter

    /** How well the runner matches at [x0], 0 if it is not there. It keeps its grey even where the icon is used up. The lowest rows stay white until the end; their left edge may
     *  be covered by a neighbor, because icons grow for a moment when their number changes. */
    private fun runner(f: Frame, x0: Int, ending: Boolean): Double {
        // The last two seconds have no white left, but the speed is still there. Only for one stack: more have a counter, see fading().
        val dark = if (ending) figure.count { (k, y) -> grey(f[x0 + k, y], 85) }.toDouble() / figure.size else 0.0
        if (dark >= USED_UP && empty.count { (k, y) -> black(f[x0 + k, y]) } >= empty.size * DARK) return dark
        fun litRow(y: Int) = (4..7).count { k -> lit(f[x0 + k, y]) } >= 3
        if (!litRow(BOTTOM) || !litRow(BOTTOM - 1)) return 0.0
        // Scale the runner as well as its background. A dim Melody otherwise looks like one stack.
        val dim = (4..7).count { f[x0 + it, BOTTOM].g in 219..226 } >= 3
        val score = figure.count { (k, y) ->
            val p = f[x0 + k, y]
            if (dim) grey(p, 101, 163, 25) else grey(p)
        }.toDouble() / figure.size
        if (score < FIGURE) return 0.0
        val rows = white.filter { (k, y) -> k > 2 && litRow(y) }
        return if (rows.count { (k, y) -> lit(f[x0 + k, y]) } >= rows.size * MATCH) score else 0.0
    }

    /** A used up icon is see-through and takes the color of what is behind it, but its counter stays, on a figure duller and darker than on any other icon. */
    private fun fading(f: Frame, x0: Int, stacks: Int): Boolean {
        val top = figure.filter { it.second < TOP }.map { (k, y) -> f[x0 + k, y] }
        if (top.sumOf { maxOf(it.r, it.g, it.b) - minOf(it.r, it.g, it.b) } > top.size * DULL || top.count { maxOf(it.r, it.g, it.b) > 190 } > top.size / 10) return false
        return counter(f, x0, digits.getValue(stacks)) > COUNTER
    }

    /** Same two brightness levels as nectar. Tap boxes nearby are slightly blue. */
    private fun lit(p: Int): Boolean {
        val high = maxOf(p.r, p.g, p.b)
        val low = minOf(p.r, p.g, p.b)
        return (low >= 236 && high <= 244 || low >= 219 && high <= 226) && high - low <= 2
    }
    private fun grey(p: Int, from: Int = 110, to: Int = 175, spread: Int = 28) = minOf(p.r, p.g, p.b).let { it >= from && maxOf(p.r, p.g, p.b) - it <= spread } && maxOf(p.r, p.g, p.b) <= to

    private fun black(p: Int) = maxOf(p.r, p.g, p.b).let { it in 30..95 && it - minOf(p.r, p.g, p.b) <= 28 }

    /** The number on an icon, 1 without one. */
    internal fun stacks(f: Frame, x0: Int): Int {
        val best = digits.mapValues { (_, rows) -> counter(f, x0, rows) }.maxBy { it.value }
        return if (best.value > COUNTER) best.key else 1
    }

    /** Single digits, cut out of the counters above: columns 11 to 18, and for 1 and 0 the two halves of "10". */
    private val single: Map<Int, List<String>> = digits.filterKeys { it < 10 }.mapValues { (_, rows) -> rows.map { it.substring(11, 18) } } +
        (1 to digits.getValue(10).map { it.substring(8, 11) }) + (0 to digits.getValue(10).map { it.substring(11, 18) })

    /** A number of one to three digits, right-aligned like the others; 1 if there is none. */
    internal fun upTo100(f: Frame, x0: Int): Int {
        var number = 0; var unit = 1
        var right = x0 + 8 + 18 // behind the last digit
        for (place in 0..2) {
            val slack = if (place == 0) -2..2 else -2..1
            val best = single.flatMap { (d, rows) -> slack.flatMap { dx -> (0..1).map { dy -> val x = right - rows[0].length + dx; Triple(match(f, x, TOP + dy, rows), d, x) } } }.maxBy { it.first }
            if (best.first <= COUNTER) break
            number += best.second * unit; unit *= 10; right = best.third
        }
        return if (number == 0) 1 else minOf(number, 100)
    }

    private fun counter(f: Frame, x0: Int, rows: List<String>) = (-2..2).maxOf { dx -> (0..1).maxOf { dy -> match(f, x0 + 8 + dx, TOP + dy, rows) } }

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
    private var bright = Long.MIN_VALUE / 2
    private var stacks = 0
    private val ends = ArrayDeque<Long>() // when haste runs out, by the last clear pictures
    private var asked = Long.MIN_VALUE / 2

    /** Haste never ends early. Until its time is over a picture without it only means that a sign or a colorful background hides the icon. */
    private fun running() = ends.isNotEmpty() && clock.ms() < ends.sorted()[ends.size / 2]

    /** The last two seconds of an icon look like grey rock, so they only count right after a clear one. */
    fun read(f: Frame): Buffs {
        // The leftmost icons can still be read while the sign covers the rest.
        val clear = BuffReader.read(f)
        if (clear.haste > 0) {
            if (clock.ms() - bright > PAUSE_MS) ends.clear()
            bright = clock.ms(); stacks = clear.haste
            ends.addLast(bright + (BuffReader.left(f) * HASTE_MS).toLong()); if (ends.size > 9) ends.removeFirst()
            return clear
        }
        if (BuffReader.covered(f)) return if (running()) current else Buffs()
        val fading = if (clock.ms() - bright < ENDING_MS) BuffReader.read(f, stacks) else clear
        return if (fading.haste == 0 && running()) current else fading
    }

    /** Returns true if [current] changed. */
    fun see(b: Buffs): Boolean {
        val paused = clock.ms() - asked > PAUSE_MS // nobody walked, so [current] is old: at the hive even a minute
        asked = clock.ms()
        if (b != next) { next = b; since = clock.ms() }
        if (next == current || !paused && clock.ms() - since < HOLD_MS) return false
        current = next
        return true
    }

    companion object {
        const val HOLD_MS = 300L
        private const val ENDING_MS = 3000
        private const val PAUSE_MS = 1000
        private const val HASTE_MS = 20_000
    }
}
