// Which buffs of Natro's hourly report are on, from the row of icons (DetectBuffs in Natro's StatMonitor.ahk). Icons in resources/buffs.txt and fields_boosted.txt.
// Entry point: BuffIcons.read. Haste is not here: BuffReader reads it for walking.
package bss.engine

import kotlin.math.abs

object BuffIcons {
    val ROWS = 80..106
    private const val SIZE = 27
    private const val NEAR = 60 // color difference that still counts as the same
    private const val SAME = 0.55 // of the picture; real icons match at 0.59 or more, other places at 0.42 at most
    /** Names as in Natro. A few icons need more room: some sessions draw them in another shade. */
    private val ROOM = mapOf("blessing" to 36)
    /** The game's own color where Natro's picture has another one. */
    private val GROUND = mapOf("focus" to 0x22ff06)

    /** Numbers from 1 to 10. A blessing goes to 100; bloat and tide follow from how full the icon is, as in Natro; the others have none. */
    private val COUNTED = setOf("boost", "focus", "bombcombo", "balloonaura", "inspire", "honeymark", "pollenmark", "reindeerfetch", "clock", "mondo")

    /** The name of a field's own boost, such as "field-pinetree"; its number says how often it was extended. Not the boosts of the three colors. */
    fun ofField(field: String) = FIELD + field.replace(" ", "").lowercase()
    private const val FIELD = "field-"
    /** The see-through ground of a field boost, as it looks on average. It empties from the top like the others, so only the picture and the lowest rows count. */
    private const val GOLD = 0xccb94e
    private const val NONE = -1

    private class Icon(val name: String, val px: IntArray) {
        val ofField = name.startsWith(FIELD)
        /** The plain color around the picture; it stays longest in the lowest row, because an icon empties from the top. */
        val ground: Int = GROUND[name] ?: if (ofField) GOLD else (listOf(1, 2, 3, 23, 24, 25)).flatMap { x -> listOf(px[25 * SIZE + x], px[26 * SIZE + x]) }.let { all ->
            fun mid(c: (Int) -> Int) = all.map(c).sorted()[all.size / 2]
            (mid { it.r } shl 16) or (mid { it.g } shl 8) or mid { it.b } }
        /** The picture on it, without the corner with the counter. */
        val picture = px.indices.filter { k -> val x = k % SIZE; val y = k / SIZE; x in 2..24 && y >= 2 && !(y >= 14 && x >= 8) && if (ofField) px[k] != NONE else apart(px[k], ground) > NEAR }
        val room = ROOM[name] ?: if (ofField) 40 else 16
        /** Natro's boost has two red and two blue petals; the game's has four of one color. */
        fun like(p: Int, own: Int) = apart(p, own) < NEAR || name == "boost" && (apart(p, (own.b shl 16) or (own.g shl 8) or own.r) < NEAR || minOf(p.r, p.g, p.b) > 200)
        /** Only its left edge is checked, so its picture must fit better; real ones have 0.86 or more. */
        val same = if (name == "bloat") 0.75 else if (ofField) 0.85 else SAME
        /** The long number of a bloat covers the right edge, and the "x2" of a field boost touches it. */
        private val edge = if (name == "bloat") listOf(0, 1, 2, 3) else if (ofField) listOf(2, 3) else listOf(0, 1, 2, 24, 25)
        /** The lowest row can be covered by a neighbor that bounces, so the one above will do. */
        fun at(f: Frame, x: Int) = (ROWS.last downTo ROWS.last - 1).any { y -> edge.all { apart(f[x + it, y], ground) <= room } }
    }

    private fun load(file: String, prefix: String = "") = BuffIcons::class.java.getResourceAsStream(file)!!.reader().readLines().drop(1).chunked(SIZE + 1).map { rows ->
        Icon(prefix + rows[0], IntArray(SIZE * SIZE) { rows[1 + it / SIZE].substring(it % SIZE * 6, it % SIZE * 6 + 6).toIntOrNull(16) ?: NONE }) }
    private val buffs = load("/buffs.txt")
    private val fields = load("/fields_boosted.txt", FIELD)
    private val icons = buffs + fields
    val FIELDS = fields.map { it.name }

    /** Everything this can find; field boosts come as "whiteboost", "redboost" or "blueboost". */
    val NAMES = buffs.map { it.name } - "boost" + listOf("whiteboost", "redboost", "blueboost")

    /** Buff to its number, 1 without one. What is missing is off. */
    fun read(f: Frame): Map<String, Double> {
        val found = HashMap<String, Double>()
        var x = 0
        while (x <= f.width - SIZE - 2) {
            val icon = icons.filter { it.at(f, x) }.maxByOrNull { score(f, x, it) }?.takeIf { score(f, x, it) >= it.same }
            if (icon == null) { x++; continue }
            val at = (x..minOf(x + 3, f.width - SIZE - 2)).maxBy { score(f, it, icon, 0) } // it also fits a step beside the true place
            found.getOrPut(if (icon.name == "boost") petals(f, at) else icon.name) { number(f, at, icon) }
            x = at + SIZE - 5
        }
        return found
    }

    /** Only if this field is boosted: quick enough to ask while walking. */
    fun boosted(f: Frame, field: String): Boolean {
        val wanted = fields.first { it.name == ofField(field) }
        return (0..f.width - SIZE - 2).any { x -> wanted.at(f, x) && score(f, x, wanted).let { s -> s >= wanted.same && fields.none { it !== wanted && it.at(f, x) && score(f, x, it) > s } } }
    }

    private fun number(f: Frame, x: Int, i: Icon): Double = when (i.name) {
        in COUNTED, in FIELDS -> BuffReader.stacks(f, x).toDouble()
        "blessing" -> BuffReader.upTo100(f, x).toDouble()
        "bloat" -> 1 + 5 * full(f, x, i.ground)
        "tideblessing" -> 1.01 + 0.19 * full(f, x, i.ground)
        else -> 1.0
    }

    /** How much of the icon is still filled, 0 to 1. A neighbor can cover the edge in a few rows. */
    private fun full(f: Frame, x: Int, ground: Int): Double {
        var filled = 0
        for (n in 0 until SIZE) { if ((0..2).all { apart(f[x + it, ROWS.last - n], ground) <= 6 }) filled = n + 1; if (n + 1 - filled > 6) break }
        return filled.toDouble() / SIZE
    }

    /** The rows above the hotbar with the round icons of the passive abilities. */
    val STAR_ROWS = 423..450
    private const val STAR = 26
    private val star = BuffIcons::class.java.getResourceAsStream("/popstar.txt")!!.reader().readLines().drop(1).flatMapIndexed { y, row ->
        (0 until STAR).filter { x -> row[x * 6] != '.' && !(y >= 14 && x >= 11) }.map { x -> Triple(x, y, row.substring(x * 6, x * 6 + 6).toInt(16)) } }

    /** The Pop Star is charging: its icon is solid. While it is active and right after, the icon is faded with a red time. In 222 recorded pictures charging ones match at 0.89 or more, all else at 0.80 or less. */
    fun popStarCharging(f: Frame) = (262..560).any { x -> (423..425).any { y ->
        star.count { (dx, dy, c) -> apart(f[x + dx, y + dy], c) < NEAR } > star.size * 0.85 } }

    private fun score(f: Frame, x: Int, i: Icon, shift: Int = 1): Double {
        var best = 0
        for (dx in -shift..shift) for (dy in -shift..shift) best = maxOf(best, i.picture.count { k ->
            val px = x + k % SIZE + dx; val py = ROWS.first + k / SIZE + dy
            px >= 0 && py in ROWS && i.like(f[px, py], i.px[k]) })
        return best.toDouble() / i.picture.size
    }

    /** The flower of a field boost has petals of the field's color; Natro's picture has two red and two blue ones. */
    private fun petals(f: Frame, x: Int): String {
        val top = (84..90).flatMap { y -> (11..15).map { f[x + it, y] } }
        val warm = top.sumOf { it.r - it.b } / top.size
        val white = top.count { minOf(it.r, it.g, it.b) > 180 } > top.size * 0.6 // a blue one that bounces is pale, not white
        return if (white) "whiteboost" else if (warm > 0) "redboost" else "blueboost"
    }

    private fun apart(a: Int, b: Int) = maxOf(abs(a.r - b.r), abs(a.g - b.g), abs(a.b - b.b))
}
