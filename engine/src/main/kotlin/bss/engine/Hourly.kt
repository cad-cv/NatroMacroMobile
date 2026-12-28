// The numbers behind the hourly report, after Natro's StatMonitor.ahk by SP: honey each minute, bag, buffs and what the macro did.
// Entry points: Hourly.sample (every 6 s), Hourly.finish (at the full hour) gives the Report that the daemon draws.
package bss.engine

import java.util.TreeMap

/** What takes the time, with Natro's colors. */
enum class Doing(val title: String, val color: Int) { GATHER("Gather", 0xffa6ff7c.toInt()), CONVERT("Convert", 0xfffeca40.toInt()), OTHER("Other", 0xff859aad.toInt()) }

/** A part of the hour, in seconds from its start. */
class Span(val from: Int, val to: Int, val doing: Doing)
class Stat(val name: String, val total: Int, val lately: Int)

/** Everything one picture shows. [honey] has 61 values, one per minute; null if it could not be read all hour. [known]: how many minutes were really read. */
class Report(val start: Long, val honey: List<Double>?, val known: Int, val perSecond: List<Double>, val half: List<Double?>, val bag: Map<Int, Double>, val buffs: Map<String, Map<Int, Double>>,
             val spans: List<Span>, val nectar: Map<String, Double>, val stats: List<Stat>, val sessionSeconds: Long, val sessionHoney: Double?, val sessionTimes: Map<Doing, Long>,
             val average: Double?, val change: Int?, val up: Boolean) {
    val earned get() = honey?.let { it.last() - it.first() }
    fun time(d: Doing) = spans.filter { it.doing == d }.sumOf { it.to - it.from }
    /** The mean number of a buff while gathering, as Natro prints it. */
    fun mean(buff: String): Double = buffs[buff].orEmpty().filter { (at, _) -> spans.any { it.doing == Doing.GATHER && at * 6 in it.from..it.to } }.values.let { if (it.isEmpty()) 0.0 else it.average() }
}

/** [started]: when the macro was switched on, Unix seconds. [hour]: the start of the clock hour that a time lies in. */
class Hourly(private val started: Long, private val hour: (Long) -> Long = { it - it % 3600 }) {
    private var start = hour(started)
    private val honey = TreeMap<Int, Long>()
    private val bag = TreeMap<Int, Double>()
    private val buffs = HashMap<String, TreeMap<Int, Double>>()
    private val doing = TreeMap<Int, Doing>().apply { put((started - start).toInt(), Doing.OTHER) }
    private var nectar = emptyMap<String, Double>()
    private var joining = true
    private var first: Long? = null
    private var last: Long? = null
    /** Honey every four minutes of the last twelve hours. */
    private val half = arrayOfNulls<Double>(181)
    private val counts = LinkedHashMap<String, Int>().apply { STATS.forEach { put(it, 0) } }
    private var countsBefore: Map<String, Int> = counts.toMap()
    private val times = Doing.entries.associateWith { 0L }.toMutableMap()
    private var averageBefore: Double? = null // none after a few minutes: the change would be thousands of percent
    private var earnedBefore = 0.0

    /** The last honey that was read. */
    val current get() = last
    /** True once [now] lies in the next clock hour. */
    fun over(now: Long) = hour(now) > start
    private fun at(now: Long) = (now - start).coerceIn(0, 3600).toInt()

    /** Every new status text of the macro. */
    @Synchronized fun status(now: Long, text: String) {
        val d = when (Overview.step(text)) { 1 -> Doing.GATHER; 3 -> Doing.CONVERT; else -> Doing.OTHER }
        if (doing.lastEntry()?.value != d) doing[at(now)] = d
        if (text.startsWith("harvested the ")) counts.merge("Total Planters", 1, Int::plus)
        // The first join after the start is none, and neither is a second try.
        if (text == "joining the game" && !joining) counts.merge("Disconnects", 1, Int::plus)
        if (text == "joining the game") joining = true else if (Overview.step(text) >= 0) joining = false
    }

    /** [bag] from 0 to 1. What could not be seen is null; then the last value goes on. */
    @Synchronized fun sample(now: Long, bag: Double?, buffs: Map<String, Double>?, nectar: Map<String, Double>?) {
        if (bag != null) this.bag[at(now)] = bag
        val i = at(now) / 6
        for (name in CHARTED) {
            val row = this.buffs.getOrPut(name) { TreeMap() }
            row[i] = if (buffs != null) buffs[name] ?: 0.0 else row.lastEntry()?.value ?: 0.0
        }
        if (nectar != null) this.nectar = nectar
    }

    @Synchronized fun honey(now: Long, value: Long) {
        honey[(at(now) + 30) / 60] = value
        last = value
        if (first == null) { first = value; half[180] = value.toDouble() }
    }

    /** Closes the hour that ends at [now] and starts the next one. */
    @Synchronized fun finish(now: Long, next: Boolean = true): Report {
        val end = at(now)
        // Natro drops misread values this way too.
        val good = honey.filterValues { it >= (honey.values.max() / 8) }
        val line = if (good.isEmpty()) null else fill(good, 60)
        val gradient = line?.let { l -> List(60) { (l[it + 1] - l[it]) / 60 } }.orEmpty()
        val half = this.half.copyOf()
        if (line != null) { for (i in 0..165) half[i] = this.half[i + 15]; for (i in 1..15) half[165 + i] = line[4 * i] } else { for (i in 0..165) half[i] = this.half[i + 15]; for (i in 166..180) half[i] = null }
        val spans = doing.entries.toList().let { all -> all.mapIndexed { i, (from, d) -> Span(from, all.getOrNull(i + 1)?.key ?: end, d) }.filter { it.to > it.from } }
        val totals = times.mapValues { (d, t) -> t + spans.filter { it.doing == d }.sumOf { it.to - it.from } }
        val seconds = (now - started).coerceAtLeast(1)
        val sum = if (first == null || last == null) null else (last!! - first!!).toDouble()
        val average = sum?.let { it * 3600 / seconds }
        val change = averageBefore?.takeIf { it != 0.0 && average != null }?.let { b -> ((average!! - b) * 100 / kotlin.math.abs(b)).let { if (it > 0) kotlin.math.ceil(it) else kotlin.math.floor(it) }.toInt() }
        val earned = line?.let { it.last() - it.first() } ?: 0.0
        val report = Report(start, line, good.size, gradient, half.toList(), TreeMap(bag), buffs.mapValues { TreeMap(it.value) }, spans, nectar,
            counts.map { (n, c) -> Stat(n, c, c - countsBefore.getValue(n)) }, seconds, sum, totals, average, change, earned >= earnedBefore)
        if (next) {
            half.copyInto(this.half)
            times.putAll(totals); averageBefore = average.takeIf { seconds >= 900 }; earnedBefore = earned; countsBefore = counts.toMap()
            val state = doing.lastEntry().value; val full = bag.lastEntry()?.value
            listOf(doing, bag, honey).forEach { it.clear() }; buffs.values.forEach { it.clear() }
            start = hour(now)
            doing[0] = state; full?.let { bag[0] = it }; last?.let { honey[0] = it }
        }
        return report
    }

    companion object {
        /** Natro's list. This macro does not kill or do quests yet, so those stay 0. */
        private val STATS = listOf("Total Boss Kills", "Total Vic Kills", "Total Bug Kills", "Total Planters", "Quests Done", "Disconnects")
        val CHARTED = BuffIcons.NAMES + "haste" + "popstar"

        /** Values between two readings lie on a straight line; before the first and after the last they stay the same. */
        internal fun fill(known: Map<Int, Long>, last: Int): List<Double> {
            val keys = known.keys.sorted()
            return List(last + 1) { i ->
                val a = keys.lastOrNull { it <= i } ?: keys.first(); val b = keys.firstOrNull { it >= i } ?: keys.last()
                val from = known.getValue(a).toDouble(); val to = known.getValue(b).toDouble()
                if (a == b) from else from + (to - from) * (i - a) / (b - a)
            }
        }

        /** FormatNumber: four digits and a letter, such as "265.4 B". */
        fun short(n: Double): String {
            val size = kotlin.math.abs(n)
            if (size < 999_950) return "%,d".format(java.util.Locale.US, Math.round(n))
            val names = listOf("M" to 1e6, "B" to 1e9, "T" to 1e12, "Qa" to 1e15, "Qi" to 1e18)
            val (name, unit) = names.last { size >= it.second * 0.99995 || it.first == "M" }
            val v = size / unit
            val places = if (v >= 99.995) 1 else if (v >= 9.9995) 2 else 3
            return (if (n < 0) "-" else "") + "%.${places}f %s".format(java.util.Locale.US, v, name)
        }

        fun duration(seconds: Long): String = "%02d:%02d:%02d".format(seconds / 3600, seconds % 3600 / 60, seconds % 60)
        /** Natro's hmsFromSeconds, for planters. */
        fun left(seconds: Long): String = (if (seconds >= 3600) "${seconds / 3600}h " else "") + (if (seconds >= 60) "${seconds % 3600 / 60}m " else "") + "${seconds % 60}s"
    }
}
