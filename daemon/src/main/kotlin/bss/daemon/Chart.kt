// Draws the hourly report as Natro does (SendHourlyReport in StatMonitor.ahk by SP): same panels, colors and coordinates, at a third of the size.
// Entry points: Chart.png; demoReport draws invented numbers without a game.
package bss.daemon

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import bss.engine.BuffIcons
import bss.engine.Doing
import bss.engine.Hourly
import bss.engine.Overview
import bss.engine.Report
import java.io.ByteArrayOutputStream
import java.io.File

class Chart(private val r: Report, private val planters: List<Overview.Planted>, private val setting: (String) -> String?, private val now: Long) {
    private class Box(val x: Float, val y: Float, val w: Float, val h: Float)
    private lateinit var c: Canvas
    /** The room that the boosted fields need. */
    private val more = r.boosted.size * ROW.toFloat()
    private val buffBox = Box(BUFFS.x, BUFFS.y, BUFFS.w, BUFFS.h + more)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val font = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = BOLD }

    fun png(): ByteArray {
        val image = Bitmap.createBitmap((W * SCALE).toInt(), ((H + more) * SCALE).toInt(), Bitmap.Config.ARGB_8888)
        c = Canvas(image)
        c.scale(SCALE, SCALE)
        c.drawColor(0xff121212.toInt())
        for (b in listOf(RATE, BAG, buffBox, Box(STATS.x, STATS.y, STATS.w, STATS.h + more))) panel(b, 0xff201e20.toInt(), 0xff282628.toInt())
        rate(); bag(); buffs()
        ChartSide(this, r, planters, setting, now).draw(STATS.x + 100, STATS.w - 200)
        return ByteArrayOutputStream().also { image.compress(Bitmap.CompressFormat.PNG, 100, it); image.recycle() }.toByteArray()
    }

    fun panel(x: Float, y: Float, w: Float, h: Float, inside: Int, edge: Int) {
        fill.color = inside; c.drawRoundRect(x, y, x + w, y + h, 20f, 20f, fill)
        line.color = edge; line.strokeWidth = 10f; c.drawRoundRect(x, y, x + w, y + h, 20f, 20f, line)
    }
    private fun panel(b: Box, inside: Int, edge: Int) = panel(b.x, b.y, b.w, b.h, inside, edge)

    /** [y] is the top of the line, as in Natro; returns the right end. */
    fun text(s: String, x: Float, y: Float, size: Float, align: Paint.Align = Paint.Align.LEFT, color: Int = WHITE): Float {
        font.textSize = size; font.textAlign = align; font.color = color
        c.drawText(s, x, y + size * 1.05f, font)
        return x + font.measureText(s) * when (align) { Paint.Align.LEFT -> 1f; Paint.Align.CENTER -> 0.5f; else -> 0f }
    }
    fun width(s: String, size: Float): Float { font.textSize = size; return font.measureText(s) }
    /** White with a black edge, for text on a picture. */
    fun label(s: String, x: Float, y: Float, size: Float, align: Paint.Align = Paint.Align.RIGHT) {
        font.style = Paint.Style.STROKE; font.strokeWidth = 14f; font.strokeJoin = Paint.Join.ROUND
        text(s, x, y, size, align, OPAQUE)
        font.style = Paint.Style.FILL
        text(s, x, y, size, align)
    }

    fun picture(name: String, x: Float, y: Float, size: Float) {
        val image = javaClass.getResourceAsStream("/natro/images/$name.png")?.use(BitmapFactory::decodeStream) ?: return
        fill.color = WHITE
        c.drawBitmap(image, null, RectF(x, y, x + size, y + size), fill)
    }
    fun rect(x: Float, y: Float, w: Float, h: Float, color: Int, round: Float = 0f) { fill.color = color; c.drawRoundRect(x, y, x + w, y + h, round, round, fill) }
    fun shape(color: Int, vararg p: Pair<Float, Float>) { fill.color = color; c.drawPath(path(p.toList()).apply { close() }, fill) }
    fun pie(x: Float, y: Float, size: Float, from: Float, sweep: Float, color: Int) { fill.color = color; c.drawArc(x, y, x + size, y + size, from, sweep, true, fill) }
    fun ring(x: Float, y: Float, size: Float, from: Float, sweep: Float, color: Int) { line.color = color; line.strokeWidth = 32f; c.drawArc(x, y, x + size, y + size, from, sweep, false, line) }

    private fun path(p: List<Pair<Float, Float>>) = Path().apply { p.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x, y) } }
    private fun rule(x1: Float, y1: Float, x2: Float, y2: Float) { line.color = GRID; line.strokeWidth = 4f; c.drawLine(x1, y1, x2, y2, line) }

    /** The dark ground of one graph with its grid; [parts] = how many rows. */
    private fun grid(b: Box, parts: Int) {
        rect(b.x - 60, b.y, b.w + 120, b.h, 0x80141414.toInt())
        for (i in 0..6) rule(b.x + b.w * i / 6, b.y, b.x + b.w * i / 6, b.y + b.h)
        for (i in 1 until parts) rule(b.x - 60, b.y + b.h * i / parts, b.x + b.w + 60, b.y + b.h * i / parts)
    }

    /** A line with the area under it. [points] are in parts of the box, y from 0 (bottom) to 1. */
    private fun curve(b: Box, points: List<Pair<Double, Double>>, color: Int, width: Float, shade: Shader? = null, lineShade: Shader? = null) {
        if (points.size < 2) return
        val p = points.map { (x, y) -> (b.x + b.w * x.toFloat()) to (b.y + b.h * (1 - y.coerceIn(0.0, 1.0).toFloat())) }
        fill.color = if (shade != null) WHITE else color - HALF; fill.shader = shade
        c.drawPath(path(listOf(p.first().first to b.y + b.h) + p + (p.last().first to b.y + b.h)).apply { close() }, fill)
        fill.shader = null
        line.color = color; line.strokeWidth = width; line.shader = lineShade
        c.drawPath(path(p), line)
        line.shader = null
    }

    fun times(x: Float, w: Float, y: Float, size: Float, step: Long) { for (i in 0..6) text(Reporter.clock(end() - step * (6 - i), "HH:mm"), x + w * i / 6, y, size, Paint.Align.CENTER) }
    private fun end() = r.start + 3600

    /** [values] by minute, colored by what the macro did. [offset]: where in its minute a value belongs. */
    private fun colored(b: Box, values: List<Double>, offset: Double, low: Double, range: Double, from: Int, to: Int) {
        fun at(second: Int): Double { val m = (second / 60.0 - offset).coerceIn(0.0, values.size - 1.0); val i = m.toInt(); val next = values[minOf(i + 1, values.size - 1)]; return (values[i] + (next - values[i]) * (m - i) - low) / range }
        for (s in r.spans) {
            val a = maxOf(s.from, from); val z = minOf(s.to, to)
            if (a >= z) continue
            val stops = listOf(a) + values.indices.map { ((it + offset) * 60).toInt() }.filter { it > a && it < z } + z
            curve(b, stops.map { it / 3600.0 to at(it) }, s.doing.color, 6f)
        }
    }

    /** Parts without a hole, as first and last index. What was not read stays empty instead of a made-up line. */
    private fun parts(count: Int, there: (Int) -> Boolean): List<IntRange> = (0 until count).filter { there(it) && !(it > 0 && there(it - 1)) }.map { a -> a..(a until count).takeWhile(there).last() }

    private fun rate() {
        text("HONEY/SEC", RATE.x + RATE.w / 2, RATE.y + 16, 64f, Paint.Align.CENTER)
        val b = Box(RATE.x + 320, RATE.y + 130, 3600f, 800f)
        grid(b, 4)
        val top = maxOf(r.perSecond.filterNotNull().maxOrNull() ?: 0.0, 1000.0)
        for (i in 0..4) text(Hourly.short(top * (4 - i) / 4), b.x - 80, b.y + b.h * i / 4 - 28, 40f, Paint.Align.RIGHT)
        val rates = r.perSecond
        if (rates.all { it == null }) { if (r.known == 0 || (r.spans.lastOrNull()?.to ?: 0) > 150) unread(b) } // one reading at the start of an hour is no rate yet
        else for (p in parts(rates.size) { rates[it] != null }) {
            val flat = rates.map { maxOf(it ?: 0.0, 0.0) }.mapIndexed { i, v -> if (i in p) v else maxOf(rates[if (i < p.first) p.first else p.last]!!, 0.0) }
            colored(b, flat, 0.5, 0.0, top, p.first * 60, (p.last + 1) * 60)
        }
        axis(b, RATE)
    }

    private fun axis(b: Box, panel: Box) {
        for (i in 0..60) rule(b.x + b.w * i / 60, panel.y + panel.h - 130, b.x + b.w * i / 60, panel.y + panel.h - (if (i % 10 == 0) 90 else 110))
        times(b.x, b.w, panel.y + panel.h - 85, 44f, 600)
    }
    private fun unread(b: Box) { rect(b.x, b.y, b.w, b.h, 0x40cc0000); text("honey could not be read", b.x + b.w / 2, b.y + b.h / 2 - 30, minOf(60f, b.w / 18), Paint.Align.CENTER) }

    private fun bag() {
        text("BACKPACK", BAG.x + BAG.w / 2, BAG.y + 16, 64f, Paint.Align.CENTER)
        val b = Box(BAG.x + 320, BAG.y + 130, 3600f, 400f)
        grid(b, 2)
        for (i in 0..2) text("${100 - 50 * i}%", b.x - 80, b.y + b.h * i / 2 - 28, 40f, Paint.Align.RIGHT)
        fun shade(alpha: Int) = LinearGradient(0f, b.y, 0f, b.y + b.h, intArrayOf(0xff0000, 0xff8000, 0x41ff80).map { it or (alpha shl 24) }.toIntArray(), floatArrayOf(0f, 0.2f, 0.8f), Shader.TileMode.CLAMP)
        curve(b, r.bag.map { (at, v) -> at / 3600.0 to v }, WHITE, 6f, shade(0x80), shade(0xff))
        axis(b, BAG)
    }

    private fun buffs() {
        text("BUFF UPTIME", BUFFS.x + BUFFS.w / 2, BUFFS.y + 16, 64f, Paint.Align.CENTER)
        fun row(y: Int, h: Int, icon: String, ground: Int = 0): Box { val b = Box(BUFFS.x + 320, BUFFS.y + y, 3600f, h.toFloat()); grid(b, if (h == 280) 2 else 1); rule(b.x - 60, b.y + b.h + 10, b.x + b.w + 60, b.y + b.h + 10); if (ground != 0) rect(BUFFS.x + 75, b.y + b.h / 2 - 55, 110f, 110f, ground); picture(icon, BUFFS.x + 75, b.y + b.h / 2 - 55, 110f); return b }
        fun steps(b: Box, name: String, most: Int, color: Int) {
            val shade = LinearGradient(0f, b.y, 0f, b.y + b.h, color - 0x40000000, color and 0xffffff, Shader.TileMode.CLAMP)
            val points = r.buffs[name].orEmpty().map { (at, v) -> at / 600.0 to v / most }
            if (points.any { it.second > 0 }) curve(b, points, color, 4f, shade)
        }
        val boost = row(135, 280, "boost")
        text("x0-10", boost.x - 190, boost.y + 190, 44f, Paint.Align.CENTER)
        listOf("whiteboost" to WHITE, "redboost" to 0xffe46156.toInt(), "blueboost" to 0xff56a4e4.toInt()).forEachIndexed { i, (name, color) ->
            text("x%.3f".format(java.util.Locale.US, r.mean(name)), boost.x - 190, boost.y + 36 - 36 * i, 32f, Paint.Align.CENTER, color)
            steps(boost, name, 10, color)
        }
        listOf("haste" to 0xf0f0f0, "focus" to 0x22ff06, "bombcombo" to 0xa0a0a0, "balloonaura" to 0x3350c3, "inspire" to 0xf4ef14, "reindeerfetch" to 0xcc2c2c).forEachIndexed { i, (name, rgb) ->
            val b = row(435 + 300 * i, 280, name)
            val most = if (name == "inspire") maxOf(5, (r.buffs[name].orEmpty().values.maxOrNull() ?: 0.0).toInt().let { (it + 4) / 5 * 5 }) else 10
            text("x0-$most", b.x - 190, b.y + 190, 44f, Paint.Align.CENTER)
            text("x%.3f".format(java.util.Locale.US, r.mean(name)), b.x - 190, b.y, 32f, Paint.Align.CENTER, rgb or OPAQUE)
            steps(b, name, most, rgb or OPAQUE)
        }
        fun bars(b: Box, name: String, rgb: Int, most: Int) { for ((at, v) in r.buffs[name].orEmpty()) if (v > 0) { val h = (b.h * minOf(v, most.toDouble()) / most).toFloat(); rect(b.x + b.w * at / 600, b.y + b.h - h, 6f, h, rgb or 0x9f000000.toInt()) } }
        listOf("honeymark" to 0xffd119, "pollenmark" to 0xffe994, "festivemark" to 0xc84335).forEachIndexed { i, (name, rgb) -> bars(row(2235 + 140 * i, 120, name), name, rgb, if (name == "festivemark") 1 else 3) }
        listOf("popstar" to 0x0096ff, "melody" to 0xf0f0f0, "bear" to 0xb26f3e, "babylove" to 0x8de4f3, "jbshare" to 0xf9ccff, "guiding" to 0xffef8e).forEachIndexed { i, (name, rgb) -> bars(row(2655 + ROW * i, 110, name), name, rgb, 1) }
        // Not in Natro's own report: one row for each field that was boosted, as high as the boost was extended.
        r.boosted.forEachIndexed { i, field ->
            val name = BuffIcons.ofField(field)
            val b = row(2655 + ROW * (6 + i), 110, name, GOLD)
            val most = r.buffs.getValue(name).values.max().toInt()
            bars(b, name, 0x1fb514, most)
            if (most > 1) label("x$most", BUFFS.x + 190, b.y + b.h / 2 + 4, 44f)
        }
        axis(boost, buffBox)
    }

    /** The two small honey graphs in the right column. */
    fun hour(x: Float, y: Float) {
        val b = small(x, y); val v = r.honey
        if (v == null) return unread(b)
        val low = v.min(); val range = maxOf(v.max() - low, 1000.0)
        scale(b, low, range)
        for (p in parts(v.size) { it in r.read }) colored(b, List(v.size) { v[it.coerceIn(p)] }, 0.0, low, range, p.first * 60 - 30, p.last * 60 + 30)
        times(b.x, b.w, b.y + b.h + 14, 30f, 600)
    }
    fun half(x: Float, y: Float) {
        val b = small(x, y); val v = r.half.withIndex().filter { it.value != null }
        if (v.size < 2) return unread(b)
        val low = v.minOf { it.value!! }; val range = maxOf(v.maxOf { it.value!! } - low, 1000.0)
        scale(b, low, range); curve(b, v.map { it.index / 180.0 to (it.value!! - low) / range }, 0xff0e8bf0.toInt(), 6f); times(b.x, b.w, b.y + b.h + 14, 30f, 7200)
    }
    private fun small(x: Float, y: Float) = Box(x + 200, y, 1080f, 480f).also { grid(it, 4) }
    private fun scale(b: Box, low: Double, range: Double) { for (i in 0..4) text(Hourly.short(low + range * (4 - i) / 4), b.x - 70, b.y + b.h * i / 4 - 20, 28f, Paint.Align.RIGHT) }

    companion object {
        /** Only apps started the usual way have the system's fonts, and Typeface.create fails without them; so this builds one from the file. */
        private val BOLD: Typeface by lazy {
            val font = Font.Builder(File("/system/fonts/Roboto-Regular.ttf")).setWeight(700).setFontVariationSettings("'wght' 700").build()
            val families = arrayOf(FontFamily.Builder(font).build())
            Typeface::class.java.getDeclaredMethod("createFromFamilies", String::class.java, families.javaClass).apply { isAccessible = true }.invoke(null, "bss", families) as Typeface
        }
        const val WHITE = -1
        const val DIM = 0xccffffff.toInt()
        private const val OPAQUE = 0xff000000.toInt()
        private const val HALF = 0x7f000000
        private const val GRID = 0x40c0c0f0
        private const val W = 6000f
        private const val H = 5800f
        private const val ROW = 130 // from one low row of the buffs to the next
        private const val GOLD = 0xffccb94e.toInt()
        private const val SCALE = 1 / 3f // Natro's full size would need 140 MB
        private val RATE = Box(120f, 120f, 4080f, 1080f)
        private val BAG = Box(120f, 1320f, 4080f, 678f)
        private val BUFFS = Box(120f, 2118f, 4080f, 3562f)
        private val STATS = Box(4320f, 120f, 1560f, 5560f)
    }
}
