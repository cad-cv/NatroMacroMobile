// The fake game's inventory, Yes/No box and planters. Item names are painted from real ones (planters/titles.png).
package bss.engine

import javax.imageio.ImageIO

class FakeGarden(private val game: FakeBeeSwarm) {
    class Growing(val planter: String, val since: Long, val ready: Long)
    private val names = javaClass.getResource("/planters/titles.txt")!!.readText().trim().lines()
    private val picture = ImageIO.read(javaClass.getResource("/planters/titles.png"))
    /** From top to bottom, as on the phone. */
    val items = arrayListOf("Ticket", "Gumdrops", "Glitter", "Oil", "Treat", "Moon Charm", "Hard Wax", "Swirled Wax", "Silver Egg", "Royal Jelly", "Star Jelly", "Cobalt Bee Jelly", "Vicious Bee Jelly")
    val growing = HashMap<String, Growing>()
    val harvests = ArrayList<String>()
    /** Percent by nectar; a full one lasts 24 hours. */
    val nectar = LinkedHashMap<String, Double>()
    fun pass(seconds: Double) { if (nectar.isNotEmpty()) nectar.replaceAll { _, v -> maxOf(0.0, v - seconds / 864) } }
    var early = 0
    var slowness = 1.0 // how much longer planters take than Natro says
    var ignoredDrags = 0
    var field = ""
    private var open = false
    private var scroll = 0
    private var shown = 0 // what the last picture shows
    private var wheels = 0
    private var stillFrom = 0L
    private var stillTo = 0L
    var freezeEvery = 0 // after so many scrolls the picture stands still for two seconds
    val ageMs get() = if (game.clock.now < stillTo) (game.clock.now - stillFrom) / 1_000_000 else 20L
    private var question = ""
    private var refusedUntil = 0L
    private fun hours(planter: String) = Planters.grow(Field.all.keys.first { it.replace(" ", "").lowercase() == field }, planter.removeSuffix(" Planter")).hours

    fun own(vararg planters: String) = planters.forEach { items.add(8, it) }
    fun leave() { open = false; question = ""; field = "" }
    /** The harvest sign of a new planter takes some seconds to appear. */
    val sign get() = question == "" && growing[field]?.let { game.now() - it.since > 8 } == true

    fun pressE() {
        val g = growing[field]?.takeIf { sign } ?: return
        if (game.now() >= g.ready) harvest() else question = "early"
    }

    private fun harvest() {
        val name = Field.all.keys.first { it.replace(" ", "").lowercase() == field }
        growing[field]!!.let { g -> nectar.merge(Nectar.of(name)!!, (minOf(game.now(), g.ready) - g.since) * Planters.grow(name, g.planter.removeSuffix(" Planter")).nectar / 864) { a, b -> minOf(100.0, a + b) } }
        val g = growing.remove(field)!!; harvests += "${g.planter} in $field"; items.add(8, g.planter)
    }

    fun click(x: Int, y: Int): Boolean {
        if (question != "") {
            if (y in 305..346 && x in 325..465) {
                if (question == "early") { early++; harvest() }
                else if (growing.size >= 3 || field in growing) refusedUntil = game.now() + 5
                else { items.remove(question); growing[field] = Growing(question, game.now(), game.now() + (hours(question) * 3600 * slowness).toLong()) }
                question = ""
            } else if (y in 305..346 && x in 495..634) question = ""
            return true
        }
        if (x == 24 && y == 141) { open = !open; return true }
        return false
    }

    fun wheel(notches: Int) {
        if (open && freezeEvery > 0 && ++wheels % freezeEvery == 0 && game.clock.now >= stillTo) { stillFrom = game.clock.now; stillTo = stillFrom + 2_000_000_000 }
        if (open && question == "") scroll = (scroll - notches * 113).coerceIn(0, maxOf(0, items.size * 77 - 310))
    }

    fun drag(x: Int, y: Int) {
        if (!open || x > 82 || question != "") return
        if (ignoredDrags > 0) { ignoredDrags--; return }
        val item = items.getOrNull((y - 172 + scroll) / 77) ?: return
        if (item == "Gumdrops") game.unlock()
        if (item.endsWith("Planter") && game.place == FakeBeeSwarm.Place.PATCH) question = item
    }

    private companion object {
        val COLORS = mapOf("Comforting" to 0x7E9EB3, "Motivating" to 0x937DB3, "Satisfying" to 0xB398A7, "Refreshing" to 0x78B375, "Invigorating" to 0xB35951)
    }

    /** True if the box is open, which darkens everything else. */
    fun paint(px: IntArray): Boolean {
        fun fill(xs: IntRange, ys: IntRange, color: Int) { for (y in ys) for (x in xs) px[y * 960 + x] = color or (0xFF shl 24) }
        if (question != "") { fill(290..665, 193..355, 0x3283FF); fill(325..465, 305..346, 0x1B772B); fill(495..634, 305..346, 0xC9271C); return true }
        nectar.entries.filter { it.value > 0 }.forEachIndexed { i, (name, level) -> // the picture on the icon covers its middle
            val x = 28 * i
            fill(x..x + 26, 80..106, 0x20412D)
            fill(x..x + 26, 107 - Math.ceil(level * 0.27).toInt()..106, COLORS.getValue(name))
            fill(x + 5..x + 21, 82..106, 0xF0F0FF)
        }
        if (game.now() < refusedUntil) fill(656..945, 497..519, 0xC9291E)
        if (game.clock.now >= stillTo) shown = scroll
        if (open) for ((i, item) in items.withIndex()) {
            val top = 181 - 9 + i * 77 - shown
            for (y in 0 until 68) for (x in 0..263) if (top + y in 172..487) px[(top + y) * 960 + x] = when {
                x < 83 -> 0xFF787C78.toInt()
                y >= 27 -> 0xFFB8BCBA.toInt()
                else -> (228 * (1 - 0.83 * (if (x in 84..261) picture.raster.getSample(x - 84, names.indexOf(item) * 27 + y, 0) else 0) / 255.0)).toInt().let { it shl 16 or (it shl 8) or it or (0xFF shl 24) }
            }
        }
        return false
    }
}
