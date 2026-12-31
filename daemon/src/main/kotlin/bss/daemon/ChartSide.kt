// The right column of the hourly report: last hour, session, buffs with nectar, planters, counts and where it comes from. Also demoReport.
package bss.daemon

import android.graphics.Paint.Align
import bss.engine.BuffIcons
import bss.engine.Doing
import bss.engine.Hourly
import bss.engine.Nectar
import bss.engine.Overview
import bss.engine.Planters
import bss.engine.Report
import java.io.File
import kotlin.math.roundToInt

internal class ChartSide(private val c: Chart, private val r: Report, private val planters: List<Overview.Planted>, private val setting: (String) -> String?, private val now: Long) {
    fun draw(x: Float, w: Float) {
        val mid = x + w / 2
        fun part(y: Int, h: Int, title: String): Float { c.panel(x, y + 120f, w, h.toFloat(), 0xff2c2a2c.toInt(), 0xff353335.toInt()); c.text(title, mid, y + 124f, 64f, Align.CENTER); return y + 120f }
        fun fact(y: Float, name: String, value: String): Float { c.text(name, mid - 40, y, 60f, Align.RIGHT, Chart.DIM); return c.text(value, mid + 40, y, 60f) }

        var y = part(100, 1206, "LAST HOUR")
        val end = fact(y + 96, "Honey Earned", r.earned?.let(Hourly::short) ?: "N/A")
        if (r.earned != null) arrow(end, y + 119, r.up)
        val after = fact(y + 180, "Hourly Average", r.average?.let(Hourly::short) ?: "N/A")
        r.change?.let { p -> c.text("(${if (p >= 0) "+" else ""}$p%)", after + 16, y + 180, 48f, color = if (p < 0) RED else if (p == 0) 0xff888888.toInt() else GREEN) }
        share(mid, y + 318, Doing.entries.associateWith { r.time(it).toLong() })
        c.hour(x, y + 650)

        y = part(1406, 1289, "SESSION")
        fact(y + 96, "Current Honey", r.honey?.let { Hourly.short(it.last()) } ?: "N/A")
        fact(y + 180, "Session Honey", r.sessionHoney?.let(Hourly::short) ?: "N/A")
        fact(y + 264, "Session Time", Hourly.duration(r.sessionSeconds))
        share(mid, y + 402, r.sessionTimes)
        c.half(x, y + 734)

        y = part(2795, 720, "BUFFS")
        listOf("clock", "blessing", "bloat", "tideblessing", "mondo").forEachIndexed { i, name ->
            val left = x + 48 + i * (w - 96 - 220) / 4
            c.picture(name, left, y + 124, 220f)
            val n = r.buffs[name]?.entries?.lastOrNull()?.value ?: 0.0
            // The part that is used up is dark, as on the icon in the game.
            val gone = when { n == 0.0 -> 1.0; name == "bloat" -> 1 - (n - 1) / 5; name == "tideblessing" -> 1 - (n - 1) / 0.2; else -> 0.0 }.coerceIn(0.0, 1.0)
            c.rect(left - 1, y + 123, 222f, (222 * gone).toFloat(), 0x70000000)
            c.label(if (n > 0 && (name == "bloat" || name == "tideblessing")) "x%.2f".format(java.util.Locale.US, n) else "x${n.toInt()}", left + 214, y + 252, 72f)
        }
        listOf("Comforting", "Motivating", "Satisfying", "Refreshing", "Invigorating").forEachIndexed { i, name -> nectar(name, x + 50 + i * (w - 100 - 200) / 4, y + 410) }

        y = part(3615, 495, "PLANTERS")
        if (planters.isEmpty()) c.text("None", mid, y + 220, 60f, Align.CENTER, Chart.DIM)
        planters.forEachIndexed { i, p ->
            val m = mid + (i - (planters.size - 1) / 2f) * 440
            c.picture(p.planter.replace(Regex("[ -]"), "").lowercase(), m - 110, y + 110, 220f)
            val size = if (p.field.length > 11) 44f else 52f
            val left = m - (c.width(p.field, size) + 66) / 2
            c.picture(Nectar.of(p.field)?.lowercase() ?: "unknown", c.text(p.field, left, y + 340, size) + 6, y + 342, 60f)
            val time = if (p.left == 0L) "Ready" else Hourly.left(p.left)
            val from = m - (c.width(time, 46f) + 60) / 2
            c.picture("timer", from, y + 406, 56f)
            c.text(time, from + 60, y + 406, 46f, color = Chart.DIM)
        }

        y = part(4220, 620, "STATS")
        r.stats.forEachIndexed { i, s ->
            val line = y + 92 + i * 84
            fact(line, s.name, "${s.total}")
            if (s.lately > 0) { arrow(mid + 220, line + 23, true, if (s.name == "Disconnects") RED else GREEN); c.text("${s.lately}", mid + 312, line + 16, 40f, color = 0xafffffff.toInt()) } else c.rect(mid + 260, line + 36, 50f, 12f, 0xff666666.toInt(), 6f)
        }

        y = part(4940, 520, "")
        fun line(top: Int, vararg parts: Pair<String, Int>) { var at = mid - parts.sumOf { c.width(it.first, 56f).toDouble() }.toFloat() / 2; for ((t, color) in parts) at = c.text(t, at, y + top, 56f, color = color) }
        val grey = 0xafffffff.toInt()
        line(60, "StatMonitor v2.3 by " to grey, "SP" to 0xffff5f1f.toInt())
        line(140, "${Reporter.clock(r.start, "HH:mm")} - ${Reporter.clock(r.start + 3600, "HH:mm")} " to YELLOW, "•" to grey, " ${Reporter.clock(r.start, "MMMM d, yyyy")}" to YELLOW)
        // How many of the minutes the honey could be read; the macro may have started in the middle of the hour.
        val minutes = ((Doing.entries.sumOf { r.time(it) } + 59) / 60).coerceAtLeast(1)
        line(220, "OCR: " to grey, "Enabled (${minOf(r.known, minutes)}/$minutes min)" to if (r.known * 2 > minutes) 0xff4fdf26.toInt() else 0xffcc0000.toInt())
        line(300, "Android ${android.os.Build.VERSION.RELEASE}" to 0xff04b4e4.toInt())
        val link = "discord.gg/natromacro"; val name = "Natro Mobile"
        val from = mid - (c.width(link, 56f) + 100 + c.width(name, 56f)) / 2
        val to = c.text(link, from, y + 380, 56f, color = 0xff3366cc.toInt())
        c.rect(from, y + 380 + 66, to - from, 4f, 0xff3366cc.toInt())
        c.picture("natrologo", to + 10, y + 376, 80f)
        c.text(name, to + 100, y + 380, 56f, color = 0xffb47bd1.toInt())
    }

    private fun arrow(x: Float, y: Float, up: Boolean, color: Int = if (up) GREEN else RED) =
        if (up) c.shape(color, x + 45 to y, x + 20 to y + 42, x + 70 to y + 42) else c.shape(color, x + 20 to y, x + 70 to y, x + 45 to y + 42)

    /** The pie with its list. */
    private fun share(mid: Float, y: Float, times: Map<Doing, Long>) {
        val all = times.values.sum().coerceAtLeast(1)
        var from = -90f; var sum = 0L; var shown = 0
        Doing.entries.forEachIndexed { i, d ->
            val t = times.getValue(d); val sweep = 360f * t / all; val line = y + 30 + i * 88
            c.pie(mid - 464, y, 280f, from, sweep, d.color); from += sweep
            c.text(d.title, mid + 56, line - 13, 48f, Align.RIGHT, Chart.DIM)
            c.rect(mid + 74, line, 44f, 44f, d.color, 4f)
            c.text(Hourly.duration(t), mid + 135, line - 13, 48f)
            sum += t; val percent = (100.0 * sum / all).roundToInt() - shown; shown += percent // so that they add up to 100
            c.text("$percent%", mid + 520, line - 13, 48f, Align.RIGHT)
        }
    }

    private fun nectar(name: String, x: Float, y: Float) {
        val color = Nectar.color(name)
        val level = r.nectar[name] ?: 0.0
        // What the planters in the ground have collected so far (Natro's projected value).
        val coming = (1..Planters.SLOTS).sumOf { n ->
            if (setting("PlanterName$n").let { it == null || it == "None" } || setting("PlanterField$n")?.let(Nectar::of) != name) 0.0
            else {
                val estimate = setting("PlanterEstPercent$n")?.toDoubleOrNull() ?: 0.0
                val left = maxOf((setting("PlanterHarvestTime$n")?.toLongOrNull() ?: now) - now, 0)
                val duration = setting("PlanterDuration$n")?.toLongOrNull()
                if (duration != null && duration > 0) estimate * (1 - left.toDouble() / duration).coerceIn(0.0, 1.0)
                else maxOf(0.0, estimate - left / 864.0)
            }
        }.coerceIn(0.0, 100 - level)
        c.ring(x, y, 200f, -90f, 360f, color and 0xffffff or 0x30000000)
        c.ring(x, y, 200f, -90f, ((level + coming) * 3.6).toFloat(), color and 0xffffff or 0x70000000)
        c.ring(x, y, 200f, -90f, (level * 3.6).toFloat(), color)
        c.text("${level.roundToInt()}%", x + 100, y + if (coming >= 1) 46 else 62, 54f, Align.CENTER, color)
        if (coming >= 1) c.text("(+${coming.roundToInt()}%)", x + 100, y + 108, 28f, Align.CENTER, color)
        c.text(name.take(3).uppercase(), x + 100, y + 220, 48f, Align.CENTER, color)
    }

    private companion object {
        const val GREEN = 0xff00ff00.toInt()
        const val YELLOW = 0xffffda3d.toInt()
        const val RED = 0xffff0000.toInt()
    }
}

const val DEMO = "/data/local/tmp/bss-demo.png"

/** Invented numbers, as in the TESTING part of Natro's script: shows the picture without a game, and proves that a phone can draw it. With a [link] it is also sent. */
fun demoReport(path: String, link: String?): Int {
    @Suppress("DEPRECATION") android.os.Looper.prepareMainLooper()
    prepareProcess()
    val start = Reporter.seconds() / 3600 * 3600
    val h = Hourly(start - 3600)
    var honey = 170_000_000_000L
    val random = java.util.Random(1)
    for (round in 0..1) {
        for (t in 0 until 3600 step 6) {
            val now = start - 3600 + round * 3600 + t
            if (t == 1800) { h.status(now, "used the Blue Field Booster"); h.status(now, "harvested the Tacky Planter") }
            if (t % 900 == 0) h.status(now, "gathering in Pine Tree")
            if (t % 900 == 660) h.status(now, "making honey")
            if (t % 900 == 840) h.status(now, "traveling to the Blue Field Booster")
            val gathers = t % 900 < 660
            if (t % 60 == 0) { honey += if (gathers) 200_000_000L + random.nextInt(90_000_000) else 1_500_000_000L; h.honey(now, honey) }
            val buffs = BuffIcons.NAMES.filter { random.nextInt(4) > 0 }.associateWith { 1.0 + (t / 40 + it.length) % 10 } + ("haste" to if (gathers) t / 30 % 11.0 else 0.0) + mapOf("clock" to 5.0, "blessing" to 98.0, "bloat" to 5.87, "tideblessing" to 1.19, "mondo" to 0.0, "popstar" to if (gathers && t / 60 % 3 > 0) 1.0 else 0.0)
            val field = if (t % 1800 < 840) "Pine Tree" else "Bamboo"
            h.sample(now, if (gathers) t % 900 / 660.0 else maxOf(0.0, 1 - (t % 900 - 660) / 100.0), buffs + (BuffIcons.ofField(field) to if (t < 1500) 1.0 else 2.0), mapOf("Comforting" to 74.0, "Motivating" to 22.0, "Refreshing" to 48.0))
        }
        if (round == 0) h.finish(start)
    }
    val own = mapOf("PlanterName1" to "Tacky", "PlanterField1" to "Pine Tree", "PlanterHarvestTime1" to "${start + 9000}", "PlanterEstPercent1" to "30.0",
        "PlanterName2" to "Heat-Treated", "PlanterField2" to "Rose", "PlanterHarvestTime2" to "${start + 3000}", "PlanterEstPercent2" to "20.0")
    val began = System.nanoTime()
    val png = Chart(h.finish(start + 3600, next = false), Overview.planters(start + 3600, own::get), own::get, start + 3600).png()
    File(path).writeBytes(png)
    println("$path ${png.size} bytes, drawn in ${(System.nanoTime() - began) / 1_000_000} ms")
    if (link?.startsWith("keep:") == true) Reports.of(link.substringAfter(':')).let { kept -> // for level3.py: two hours on the Reports page
        val h2 = Hourly(start - 3600).apply { honey(start - 3600, 1_000_000_000); honey(start - 10, 2_111_000_000) }
        kept.save(Reporter.seconds() - 3600, h2.finish(start), png); kept.save(Reporter.seconds(), h.finish(start + 3600), png)
        println(kept.list())
    } else if (link != null) Discord({ link }, { "Demo" }, ::say).use { it.pictureNow("Demo report", png); println("sent") }
    return 0
}
