// The numbers behind the hourly report, after Natro's StatMonitor.ahk by SP: honey each minute, bag, buffs and what the macro did.
// Entry points: Hourly.sample (every 6 s), Hourly.finish (at the full hour) gives the Report that the daemon draws.
package bss.engine

import java.util.TreeMap

/** What takes the time, with Natro's colors. */
enum class Doing(val title: String, val color: Int) { GATHER("Gather", 0xffa6ff7c.toInt()), CONVERT("Convert", 0xfffeca40.toInt()), OTHER("Other", 0xff859aad.toInt()) }

/** A part of the hour, in seconds from its start. */
class Span(val from: Int, val to: Int, val doing: Doing)
class Stat(val name: String, val total: Int, val lately: Int)

/**
 * Everything one picture shows. [honey] has 61 values, one per minute; null if it could not be read all hour. [read]: the minutes that were really read,
 * the others are estimates. [perSecond] has 60 values, null where the minute before or after was not read.
 */
class Report(val start: Long, val honey: List<Double>?, val read: Set<Int>, val perSecond: List<Double?>, val half: List<Double?>, val bag: Map<Int, Double>, val buffs: Map<String, Map<Int, Double>>,
             val spans: List<Span>, val nectar: Map<String, Double>, val stats: List<Stat>, val sessionSeconds: Long, val sessionHoney: Double?, val sessionTimes: Map<Doing, Long>,
             val average: Double?, val change: Int?, val up: Boolean) {
    val known get() = read.size
    val earned get() = honey?.let { it.last() - it.first() }
    fun time(d: Doing) = spans.filter { it.doing == d }.sumOf { it.to - it.from }
    /** The fields that were boosted in this hour, in the order of the list of fields. */
    val boosted get() = Field.all.keys.filter { f -> buffs[BuffIcons.ofField(f)].orEmpty().values.any { it > 0 } }
    /** The mean number of a buff while gathering, as Natro prints it. */
    fun mean(buff: String): Double = buffs[buff].orEmpty().filter { (at, _) -> spans.any { it.doing == Doing.GATHER && at * 6 in it.from..it.to } }.values.let { if (it.isEmpty()) 0.0 else it.average() }
}

/** [started]: when the macro was switched on, Unix seconds. An hour is 60 minutes in the game without a break: after a disconnect it begins at 0 again (user). */
class Hourly(private val started: Long) {
    /** When the hour in progress began. */
    var start = started
        private set
    /** Out of the game; the next hour begins with the first step after joining. */
    private var waiting = false
    private var waitingSince = started
    private val honey = TreeMap<Int, Long>()
    /** The value at minute 0 comes from the hour before and was old then. */
    private var carried = false
    private val bag = TreeMap<Int, Double>()
    private val buffs = HashMap<String, TreeMap<Int, Double>>()
    private val doing = TreeMap<Int, Doing>().apply { put(0, Doing.OTHER) }
    private var nectar = emptyMap<String, Double>()
    private var joining = true
    private var first: Long? = null
    private var last: Long? = null
    /** Honey every four minutes of the last twelve hours. */
    private var half = arrayOfNulls<Double>(181)
    private var halfAt = started // the time of its last value
    private val counts = LinkedHashMap<String, Int>().apply { STATS.forEach { put(it, 0) } }
    private var countsBefore: Map<String, Int> = counts.toMap()
    private val times = Doing.entries.associateWith { 0L }.toMutableMap()
    private var averageBefore: Double? = null // none after a few minutes: the change would be thousands of percent
    private var earnedBefore = 0.0

    /** The last honey that was read. */
    val current get() = last
    /** True once the hour is full. */
    @Synchronized fun over(now: Long) = !waiting && now >= start + 3600
    private fun at(now: Long) = (now - start).coerceIn(0, 3600).toInt()

    /** Every new status text of the macro. Returns the part of an hour that a disconnect has just cut off. */
    @Synchronized fun status(now: Long, text: String): Report? {
        var cut: Report? = null
        if (text == "joining the game" && !waiting) {
            if (!joining) cut = finish(now, next = false).also { r -> times.replaceAll { d, t -> t + r.time(d) }; countsBefore = counts.toMap(); half = moved(now, r.honey) }
            waiting = true; waitingSince = if (joining) started else now
            clear()
        } else if (waiting && Overview.step(text) >= 0) {
            waiting = false
            times.merge(Doing.OTHER, now - waitingSince, Long::plus)
            half = moved(now, null)
            start = now
        }
        val d = when (Overview.step(text)) { 1 -> Doing.GATHER; 3 -> Doing.CONVERT; else -> Doing.OTHER }
        if (doing.lastEntry()?.value != d) doing[at(now)] = d
        if (text.startsWith("harvested the ")) counts.merge("Total Planters", 1, Int::plus)
        // The first join after the start is none, and neither is a second try.
        if (text == "joining the game" && !joining) counts.merge("Disconnects", 1, Int::plus)
        if (text == "joining the game") joining = true else if (Overview.step(text) >= 0) joining = false
        return cut
    }

    private fun clear() { carried = false; listOf(doing, bag, honey).forEach { it.clear() }; buffs.values.forEach { it.clear() }; doing[0] = Doing.OTHER }

    /** The 12 hours as they look at [to], with [line] for the minutes since [start]. Moves [halfAt] too. */
    private fun moved(to: Long, line: List<Double>?): Array<Double?> {
        val n = ((to - halfAt) / 240).coerceAtLeast(0)
        val from = halfAt - start
        halfAt += n * 240
        val skip = minOf(n, 181).toInt()
        return Array(181) { i -> if (i + skip <= 180) half[i + skip] else (from + (n - (180 - i)) * 240).takeIf { it >= 0 }?.let { line?.getOrNull((it / 60).toInt()) } }
    }

    /** [bag] from 0 to 1. What could not be seen is null; then the last value goes on. */
    @Synchronized fun sample(now: Long, bag: Double?, buffs: Map<String, Double>?, nectar: Map<String, Double>?) {
        if (nectar != null) this.nectar = nectar
        if (waiting) return
        if (bag != null) this.bag[at(now)] = bag
        val i = at(now) / 6
        for (name in CHARTED) {
            val row = this.buffs.getOrPut(name) { TreeMap() }
            row[i] = if (buffs != null) buffs[name] ?: 0.0 else row.lastEntry()?.value ?: 0.0
        }
    }

    /** Which minute of the hour needs a reading now, or null while out of the game. It changes a little early, so that the last one is read before the hour ends. */
    @Synchronized fun minute(now: Long): Int? = if (waiting) null else (at(now) + 15) / 60

    @Synchronized fun honey(now: Long, value: Long) {
        if (!waiting) ((at(now) + 30) / 60).let { honey[it] = value; if (it == 0) carried = false }
        last = value
        if (first == null) { first = value; half[180] = value.toDouble() }
    }

    /** Closes the hour that ends at [now] and starts the next one. */
    @Synchronized fun finish(now: Long, next: Boolean = true): Report {
        val end = if (waiting) 0 else at(now)
        // Natro drops everything under an eighth of the highest value here. That would drop the truth after honey was spent; HoneyCheck sorts out wrong readings instead.
        val good = honey.toMap()
        val line = if (good.isEmpty()) null else fill(good, 60)
        val read = if (carried) good.keys - 0 else good.keys
        val gradient = line?.let { l -> List(60) { if (it in read && it + 1 in read) (l[it + 1] - l[it]) / 60 else null } }.orEmpty()
        val before = halfAt
        val half = moved(start + 3600, line)
        if (!next) halfAt = before
        val spans = doing.entries.toList().let { all -> all.mapIndexed { i, (from, d) -> Span(from, all.getOrNull(i + 1)?.key ?: end, d) }.filter { it.to > it.from } }
        val totals = times.mapValues { (d, t) -> t + spans.filter { it.doing == d }.sumOf { it.to - it.from } }
        val seconds = (now - started).coerceAtLeast(1)
        val sum = if (first == null || last == null) null else (last!! - first!!).toDouble()
        val average = sum?.let { it * 3600 / seconds }
        val change = averageBefore?.takeIf { it != 0.0 && average != null }?.let { b -> ((average!! - b) * 100 / kotlin.math.abs(b)).let { if (it > 0) kotlin.math.ceil(it) else kotlin.math.floor(it) }.toInt() }
        val earned = line?.let { it.last() - it.first() } ?: 0.0
        val report = Report(start, line, read, gradient, half.toList(), TreeMap(bag), buffs.mapValues { TreeMap(it.value) }, spans, nectar,
            counts.map { (n, c) -> Stat(n, c, c - countsBefore.getValue(n)) }, seconds, sum, totals, average, change, earned >= earnedBefore)
        if (next) {
            this.half = half
            times.putAll(totals); averageBefore = average.takeIf { seconds >= 900 }; earnedBefore = earned; countsBefore = counts.toMap()
            val state = doing.lastEntry().value; val full = bag.lastEntry()?.value
            clear()
            start = if (now < start + 3660) start + 3600 else now
            doing[0] = state; full?.let { bag[0] = it }; last?.let { honey[0] = it; carried = 60 !in good }
        }
        return report
    }

    companion object {
        /** Natro's list. This macro does not kill or do quests yet, so those stay 0. */
        private val STATS = listOf("Total Boss Kills", "Total Vic Kills", "Total Bug Kills", "Total Planters", "Quests Done", "Disconnects")
        val CHARTED = BuffIcons.NAMES + BuffIcons.FIELDS + "haste" + "popstar"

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
