// Nectar levels from the icons at the top of the screen, and what to plant next: Natro's Planters+ (ba_planter,
// ba_getLastField, ba_getNextPlanter and ba_SavePlacedPlanter in natro_macro.ahk) as plain rules without a screen.
package bss.engine

object Nectar {
    private val lines = Nectar::class.java.getResourceAsStream("/nectar.txt")!!.reader().readLines().map { it.split("|") }
    /** Nectar to its fields, in Natro's order. */
    val FIELDS: Map<String, List<String>> = lines.filter { it[0] == "nectar" }.associate { it[1] to it[2].split(",") }
    /** [order]: nectars by priority with the lowest wanted percent. [fields] without spaces. */
    class Preset(val order: List<Pair<String, Int>>, val fields: Set<String>)
    val PRESETS = lines.filter { it[0] == "preset" }.associate { p ->
        p[1] to Preset(p[2].split(",").map { it.substringBefore("=") to it.substringAfter("=").toInt() }, p[3].split(",").toSet()) }
    val PLANTERS = lines.first { it[0] == "planters" }[1].split(",").toSet()

    fun of(field: String) = FIELDS.entries.firstOrNull { field in it.value }?.key

    private val COLORS = mapOf("Comforting" to 0x7E9EB3, "Motivating" to 0x937DB3, "Satisfying" to 0xB398A7, "Refreshing" to 0x78B375, "Invigorating" to 0xB35951)
    /** With full opacity, for the report. */
    fun color(name: String) = COLORS.getValue(name) or (0xff shl 24)
    private const val BOTTOM = 106
    /** Some game sessions draw the icons in this one other shade. Strict, because an empty icon before the sky looks much like a darker one. */
    private const val DARKER = 0.927
    private const val ROWS = 27
    private const val EXACT = 4 // the fill has one plain color; a scene behind the empty part can come within 8
    private const val GAP = 6

    /** Percent of each nectar. The icon is filled from the bottom; without nectar there is no icon. */
    fun read(f: Frame): Map<String, Double> = COLORS.mapValues { (_, color) ->
        fun level(light: Double, tolerance: Int): Double? {
            fun match(x: Int, y: Int, tolerance: Int) = f[x, y].let { maxOf(kotlin.math.abs(it.r - color.r * light), kotlin.math.abs(it.g - color.g * light), kotlin.math.abs(it.b - color.b * light)) <= tolerance }
            // Only the edges of the icon: the picture on it covers the middle.
            fun side(x: Int, y: Int, tolerance: Int) = (x..x + 2).all { match(it, y, tolerance) }
            fun row(x: Int, y: Int) = side(x, y, tolerance) && side(x + 23, y, tolerance)
            val x = (0..700).firstOrNull { row(it, BOTTOM) && !row(it, BOTTOM + 1) } ?: return null
            // The picture can touch one edge, or both in a few rows (the shine on the moon), so the fill goes on after a small gap.
            var filled = 0
            for (n in 0 until ROWS) {
                if (side(x, BOTTOM - n, EXACT) || side(x + 23, BOTTOM - n, EXACT)) filled = n + 1
                if (n + 1 - filled > GAP) break
            }
            // The mark on the pink icon covers both sides for 13 rows, but no picture reaches the outermost column.
            val plain = (0 until ROWS).takeWhile { match(x, BOTTOM - it, EXACT) }.size
            return maxOf(filled, plain) * 100.0 / ROWS
        }
        level(1.0, 8) ?: level(DARKER, 4) ?: 0.0
    }
}

/** A planter in the ground: [percent] is the nectar that its harvest is expected to give. */
class Growing(val planter: String, val field: String, val percent: Double) { val nectar = Nectar.of(field) }

/** What to plant next: the best planters for the field come first. */
class Planting(val nectar: String, val field: String, val planters: List<String>)

/** The user's choices. [order] is the priority with the lowest wanted percent, [planters] and [fields] may be used. */
class NectarPlan(val order: List<Pair<String, Int>>, val planters: Set<String>, val fields: Set<String>, val most: Int) {
    /**
     * First the most important nectar that is below its limit, counting what is growing; if all are above, the lowest one.
     * [last] is the field used last for a nectar, so that its fields take turns; [here] is where we gather, which gives nectar by itself.
     */
    fun next(levels: Map<String, Double>, growing: List<Growing>, last: (String) -> String?, here: String?): Planting? {
        if (growing.size >= minOf(most, planters.size)) return null
        fun coming(nectar: String) = growing.filter { it.nectar == nectar }.sumOf { it.percent }
        fun total(nectar: String) = (levels[nectar] ?: 0.0) + coming(nectar)
        fun planting(nectar: String): Planting? {
            val free = Nectar.FIELDS.getValue(nectar).filter { f -> f in fields && growing.none { it.field == f } }
            if (free.isEmpty()) return null
            val i = free.indexOf(last(nectar))
            val field = if (i >= 0) free[(i + 1) % free.size] else free.getOrElse(1) { free[0] }
            val able = Planters.best(field).filter { p -> p in planters && growing.none { it.planter == p } }
            return if (able.isEmpty()) null else Planting(nectar, field, able)
        }
        for ((nectar, least) in order)
            if (total(nectar) < least && !(here != null && Nectar.of(here) == nectar && coming(nectar) > 0)) planting(nectar)?.let { return it }
        return order.map { it.first }.sortedBy(::total).firstNotNullOfOrNull(::planting)
    }

    /** Hours until the harvest that just fills the nectar, for Natro's "automatic harvest interval". */
    fun automaticHours(nectar: String, planted: Planters.Grow, total: Double): Double {
        val bonus = planted.nectar * planted.speed
        val least = maxOf(total, order.firstOrNull { it.first == nectar }?.second?.toDouble() ?: 0.0)
        val full = maxOf(0.25, maxOf(0.0, (100 - total) / planted.nectar) * 0.24 / planted.speed)
        val hours = when {
            bonus < 1.2 -> minOf(full, 0.5)
            least > total && total <= 90 -> if (total > 0) (least - total + 100 / total * bonus) / planted.nectar * 0.24 / planted.speed else planted.hours
            else -> full
        }
        return minOf(planted.hours, hours + hours / bonus, full + full / bonus)
    }

    companion object {
        /** The user's priorities with the lowest wanted percent; what is not set comes from the preset. */
        fun order(setting: (String) -> String?): List<Pair<String, Int>> = Nectar.PRESETS.getValue(setting("nPreset") ?: "Blue").order
            .mapIndexed { i, (name, least) -> (setting("n${i + 1}priority") ?: name) to (setting("n${i + 1}minPercent")?.toIntOrNull() ?: least) }
            .takeWhile { it.first != "None" }.distinctBy { it.first }
        /** Natro harvests early when the nectar would run over. */
        fun overfull(level: Double, coming: Double) = level > 99 || level > 90 && level + coming > 110 || level + coming > 120
        /** 100% nectar lasts 24 hours, and a planter gives as much as it grew, times its bonus. */
        fun percent(hours: Double, bonus: Double) = hours * 3600 * bonus / 864
    }
}
