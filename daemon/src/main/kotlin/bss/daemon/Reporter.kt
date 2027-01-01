// Watches one clone while its macro runs and sends the hourly report and messages to Discord. Natro: the main loop of StatMonitor.ahk.
// Entry points: Reporter.status (each new step of the macro), now (a report before the hour is over). Finished hours go to Reports.kt.
package bss.daemon

import bss.engine.BuffIcons
import bss.engine.BuffReader
import bss.engine.Doing
import bss.engine.Frame
import bss.engine.Honey
import bss.engine.HoneyCheck
import bss.engine.Hourly
import bss.engine.Hud
import bss.engine.Nectar
import bss.engine.Overview
import bss.engine.Report
import android.graphics.Bitmap
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.concurrent.thread

class Reporter(private val instance: Instance) : AutoCloseable {
    private val settings get() = instance.macro.settings
    private val discord = Discord({ settings.own("WebhookLink") }, { settings["DiscordName", "Auto"].let { if (it == "Auto") "Clone ${instance.id}" else it } }) { say("[${instance.id}] $it") }
    private val hourly = Hourly(seconds())
    @Volatile private var open = true
    private val check = HoneyCheck()
    /** The minute that is being read: hour and minute, whether it is done, how many looks failed, and the last one that did. */
    private var minute: Pair<Long, Int>? = null
    private var done = false
    private var missed = 0
    private var why = ""
    private var unclear: Frame? = null
    private var hasPopStar = false

    private val watcher = thread(isDaemon = true, name = "report-${instance.id}", priority = Thread.MIN_PRIORITY) {
        var greeted = false
        while (open) {
            runCatching {
                if (hourly.over(seconds())) send()
                look()
                if (!greeted && hourly.current != null) { greeted = true; greet() }
            }.onFailure { if (it !is InterruptedException) say("[${instance.id}] ERROR hourly report: $it") }
            try { Thread.sleep(PERIOD_MS - System.currentTimeMillis() % PERIOD_MS) } catch (_: InterruptedException) { break }
        }
        // The macro was switched off: what there is of this hour is kept too, unless it is next to nothing.
        runCatching { keepPart(hourly.finish(seconds(), next = false)) }.onFailure { say("[${instance.id}] ERROR last report: $it") }
    }

    /** Every new step of the macro. */
    fun status(text: String) {
        // A disconnect starts the hour at 0 again; what there was stays on the dashboard only.
        hourly.status(seconds(), text)?.let { thread(isDaemon = true, priority = Thread.MIN_PRIORITY) { runCatching { keepPart(it) }.onFailure { e -> say("[${instance.id}] ERROR report not kept: $e") } } }
        message(text)
    }

    fun message(text: String) {
        val bad = PROBLEMS.any(text::startsWith)
        val wanted = when (settings["DiscordMessages", "Problems"]) { "All" -> true; "Problems" -> bad; else -> false }
        if (wanted) discord.message("[${clock(seconds())}] ${text.replaceFirstChar(Char::uppercase)}", if (bad) Discord.BAD else Discord.COLOR)
    }

    /** Buffs and bag every six seconds, honey once a minute. Something in front of the bar costs one look, not the minute. */
    private fun look() {
        val now = seconds()
        nextMinute(now)
        val f = picture() ?: run { miss("the game's bar is covered or the picture is old", null); return hourly.sample(now, null, null, null) }
        val buffs = buffs(f)
        Thread.sleep(400)
        val second = picture() ?: f
        // An icon bounces when its number changes and cannot be recognized for a moment, so both looks count.
        hourly.sample(now, Hud.bag(f), buffs?.let { a -> buffs(second)?.let { b -> (a.keys + b.keys).associateWith { maxOf(a[it] ?: 0.0, b[it] ?: 0.0) } } ?: a }?.plus("popstar" to popStar()), Nectar.read(f))
        if (done) return
        val a = Honey.look(f); val before = a.number ?: return miss(a.why, f)
        val b = Honey.look(second); val honey = b.number ?: return miss(b.why, second)
        if (!Honey.agree(before, honey)) return miss("two looks differ: $before and $honey", second)
        val last = check.last
        if (!check.believe(honey)) return miss(if (last == null) "the first reading, $honey, was seen only once" else "a jump from $last to $honey that did not last", second)
        if (last != null && !Honey.agree(last, honey)) say("[${instance.id}] honey went from $last to $honey, seen three times")
        hourly.honey(now, honey); done = true
    }

    private fun miss(reason: String, f: Frame?) { if (!done) { missed++; why = reason; unclear = f ?: unclear } }

    /** Says in the log why the minute before has no honey, and keeps the counter's picture so that the reader can be corrected. */
    private fun nextMinute(now: Long) {
        val next = hourly.minute(now)?.let { hourly.start to it }
        if (next == minute) return
        if (minute != null && !done && missed > 0) {
            val kept = unclear?.let { f -> runCatching { keepCounter(f, now) }.getOrElse { "picture not kept: $it" } } ?: "no picture"
            say("[${instance.id}] honey not read for a minute, $missed looks: $why ($kept)")
        }
        minute = next; done = next == null; missed = 0; why = ""; unclear = null
    }

    private fun keepCounter(f: Frame, now: Long): String {
        COUNTERS.mkdirs()
        val w = Honey.KEEP_COLUMNS.count(); val h = Honey.KEEP_ROWS.count()
        val px = IntArray(w * h) { f[Honey.KEEP_COLUMNS.first + it % w, Honey.KEEP_ROWS.first + it / w] or 0xff000000.toInt() }
        val file = File(COUNTERS, "${instance.id}-$now.png")
        file.outputStream().use { Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }
        COUNTERS.listFiles().orEmpty().filter { it.name.startsWith("${instance.id}-") }.sortedBy { it.name }.dropLast(MOST_COUNTERS).forEach(File::delete)
        return file.name
    }

    /** 1 while the Pop Star is active. Natro's rule: we have one, we are gathering, and its icon is not the charging one. */
    private fun popStar(): Double {
        val f = instance.screen.strip(BuffIcons.STAR_ROWS) ?: return 0.0
        if (BuffIcons.popStarCharging(f)) { hasPopStar = true; return 0.0 }
        return if (hasPopStar && Overview.step(instance.macro.status) == 1) 1.0 else 0.0
    }

    private fun picture() = if (instance.screen.frameAgeMs < 5000) instance.screen.strip(Honey.KEEP_ROWS.first..107)?.takeIf(Hud::visible) else null
    private fun buffs(f: Frame) = if (BuffReader.covered(f)) null else BuffIcons.read(f) + ("haste" to BuffReader.read(f).haste.toDouble())

    private fun greet() = hourly.current?.let { honey ->
        if (settings["DiscordMessages", "Problems"] != "None") discord.message("**Macro is on**\nCurrent honey: **${Hourly.short(honey.toDouble())}**" +
            (if (settings["HourlyReport", "1"] == "1") "\nThe first hourly report comes after one full hour in the game." else ""), Discord.COLOR)
    }

    private fun send() {
        val report = hourly.finish(seconds())
        val png = png(report)
        runCatching { keep(report, png) }.onFailure { say("[${instance.id}] ERROR report not kept: $it") }
        if (settings["HourlyReport", "1"] == "1" && settings.own("WebhookLink") != null) discord.picture("[${clock(seconds()).take(5)}] Hourly Report", png)
    }
    private fun keepPart(r: Report) { if (Doing.entries.sumOf(r::time) >= LEAST_S) keep(r, png(r)) }
    /** When the hour in progress began, for the dashboard. */
    val since get() = hourly.start
    private fun keep(report: Report, png: ByteArray) = Reports.of(instance.pkg).save(seconds(), report, png)

    /** The hour so far as a picture, for the dashboard. */
    fun soFar(): ByteArray = png(hourly.finish(seconds(), next = false))

    /** The hour so far; the hour itself goes on. */
    fun now(file: File, send: Boolean): String {
        val png = png(hourly.finish(seconds(), next = false))
        file.writeBytes(png)
        if (send) discord.pictureNow("[${clock(seconds()).take(5)}] Report so far", png)
        return file.path
    }

    private fun png(report: Report) = Chart(report, Overview.planters(seconds(), settings::own), settings::own, seconds()).png()
    override fun close() { open = false; watcher.interrupt(); discord.close() }

    companion object {
        private const val PERIOD_MS = 6000L
        private const val LEAST_S = 600
        private const val MOST_COUNTERS = 60 // per clone, 2 KB each
        /** Not under out/, which every start of the daemon empties. */
        private val COUNTERS = File("/data/local/tmp/bss/honey")
        private val PROBLEMS = listOf("problem", "died in ", "joining the game", "the game did not open", "the private server did not open", "waiting 5 minutes", "could not ")
        fun seconds() = System.currentTimeMillis() / 1000
        fun clock(at: Long, pattern: String = "HH:mm:ss"): String = Instant.ofEpochSecond(at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(pattern, java.util.Locale.US))
    }
}
