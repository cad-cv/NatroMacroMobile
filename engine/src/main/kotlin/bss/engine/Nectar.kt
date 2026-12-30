// Nectar icon detection and automatic planter scheduling.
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
class Growing(val planter: String, val field: String, val percent: Double, val dueIn: Long) {
    val nectar = Nectar.of(field)
}

data class Planting(val field: String, val planter: String, val seconds: Long) {
    val bit = 1 shl Planters.CHOICES.indexOf(planter)
    val percent = Planters.grow(field, planter).yieldPercent(seconds)
}

// Port of AutoPlanters.ahk ba_plan / ba_planCycle, Natro Macro 6b9f7838 (GPL-3.0).
class NectarPlan(val order: List<Pair<String, Int>>, val planters: Set<String>, val fields: Set<String>, val most: Int) {
    private data class Event(val seconds: Long, val gain: Double)
    private data class State(val tasks: List<Planting> = emptyList(), val credit: Int = 0,
                             val repeats: Int = 0, val reserve: Double = 0.0)
    private val preference = compareByDescending<State> { it.tasks.size }.thenByDescending { it.credit }
        .thenBy { it.repeats }.thenBy { it.reserve }

    /** null waits for full growth, zero compares automatic cycles, positive seconds set a fixed interval. */
    fun schedule(levels: Map<String, Double>, growing: List<Growing>, last: (String) -> String?,
                 interval: Long?, skipped: MutableMap<String, Int>): List<Planting> {
        val limit = minOf(most, Planters.SLOTS) - growing.size
        if (limit <= 0) return emptyList()
        val available = planters - growing.map { it.planter }.toSet()
        val free = fields - growing.map { it.field }.toSet()
        val choices = order.associate { (name, _) ->
            name to Nectar.FIELDS.getValue(name).filter { it in free }.associateWith { field ->
                Planters.best(field).filter { it in available }
            }.filterValues { it.isNotEmpty() }
        }
        val waiting = choices.filter { (name, options) -> options.isNotEmpty() && growing.none { it.nectar == name } }
        skipped.keys.retainAll(waiting.keys)
        waiting.keys.forEach { skipped.putIfAbsent(it, 0) }
        val automatic = interval == 0L
        val cycles = when (interval) {
            null -> listOf(Long.MAX_VALUE)
            0L -> listOf(21600L, 14400L, 10800L, 7200L, 5400L)
            else -> listOf(minOf(interval, growing.map { it.dueIn }.filter { it > 0 }.minOrNull() ?: interval))
        }
        var best = emptyList<Planting>()
        var losses: List<Double>? = null
        for (cycle in cycles) {
            val candidates = choices.mapValues { (_, options) ->
                options.map { (field, names) -> names.map { name ->
                    Planting(field, name, minOf(cycle, Planters.grow(field, name).seconds))
                } }
            }
            val horizon = when {
                automatic -> cycle + 5400
                interval != null -> cycle
                else -> candidates.values.flatten().flatten().maxOfOrNull { it.seconds } ?: return emptyList()
            }
            var states = mapOf(0 to State())
            val loss = mutableListOf<Double>()
            for ((rank, priority) in order.withIndex()) {
                val (name, minimum) = priority
                val options = candidates.getValue(name)
                if (options.isEmpty()) continue
                val pending = growing.filter { it.nectar == name }.map { Event(it.dueIn.coerceAtLeast(0), it.percent) }
                val credit = maxOf(0, (skipped[name] ?: 0) - (rank + 1) * most + 1)
                val previous = last(name)
                var lowest = Double.POSITIVE_INFINITY
                val next = mutableMapOf<Int, State>()
                // Add at most one task per field. A bit per planter prevents reuse across nectars.
                val group = mutableListOf<Planting>()
                fun visit(start: Int, mask: Int) {
                    val events = pending + group.map { Event(it.seconds, it.percent) } + Event(horizon, 0.0)
                    var level = levels[name] ?: 0.0
                    var elapsed = 0L
                    var missed = 0.0
                    for (event in events.sortedBy { it.seconds }) {
                        if (event.seconds > horizon) break
                        val span = event.seconds - elapsed
                        if (automatic && minimum > 0) missed += maxOf(0.0, span - maxOf(0.0, level - minimum) * 864)
                        level = minOf(100.0, maxOf(0.0, level - span / 864.0) + event.gain)
                        elapsed = event.seconds
                    }
                    val deficit = maxOf(0.0, minimum - level) + Math.round(missed / horizon * 86400) * 101
                    if (deficit <= lowest) for ((used, state) in states) {
                        if (used and mask != 0 || state.tasks.size + group.size > limit) continue
                        if (deficit < lowest) {
                            lowest = deficit
                            next.clear()
                        }
                        val key = used or mask
                        val candidate = State(state.tasks + group, state.credit + if (mask == 0) 0 else credit,
                            state.repeats + group.count { it.field == previous }, state.reserve + (100 - level) * (100 - level))
                        val old = next[key]
                        if (old == null || preference.compare(candidate, old) < 0) next[key] = candidate
                    }
                    if (group.size < limit) for (i in start until options.size) for (task in options[i]) {
                        if (mask and task.bit != 0) continue
                        group.add(task)
                        visit(i + 1, mask or task.bit)
                        group.removeAt(group.lastIndex)
                    }
                }
                visit(0, 0)
                states = next
                loss += lowest
            }
            // Priorities are strict. Keep the longer cycle on an exact tie.
            val old = losses
            if (old != null) {
                val i = loss.indices.firstOrNull { loss[it] != old[it] } ?: continue
                if (loss[i] > old[i]) continue
            }
            losses = loss
            best = states.values.minWith(preference).tasks
        }
        return best
    }

    companion object {
        /** The user's priorities with the lowest wanted percent; what is not set comes from the preset. */
        fun order(setting: (String) -> String?): List<Pair<String, Int>> = Nectar.PRESETS.getValue(setting("nPreset") ?: "Blue").order
            .mapIndexed { i, (name, least) -> (setting("n${i + 1}priority") ?: name) to (setting("n${i + 1}minPercent")?.toIntOrNull() ?: least) }
            .takeWhile { it.first != "None" }.distinctBy { it.first }
        fun percent(hours: Double, bonus: Double) = minOf(100.0, hours * 3600 * bonus / 864)
    }
}
