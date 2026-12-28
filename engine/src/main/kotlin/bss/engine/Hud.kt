// Reads the pollen bar (is the game on screen, how full is the bag) and the boxes that can cover the game.
package bss.engine

object Hud {
    /** A Roblox message such as "You joined ..." covers the pollen bar and the signs for some seconds. */
    fun popup(f: Frame) = listOf(34, 38, 100, 104).all { y -> (560..740 step 12).all { x ->
        f[x, y].let { it.r in 37..41 && it.g in 39..43 && it.b in 46..50 } } }

    /** Roblox's own menu is open (its dark blue "Resume" button). */
    fun menu(f: Frame) = button(f, 795..895, listOf(190, 194, 216, 220))
    /** The question whether to respawn is open (its "Respawn" button). */
    fun respawnQuestion(f: Frame) = button(f, 200..460, listOf(322, 328, 366, 372))

    /** The game's own blue box with a green "Yes" and a red "No", for planters and other items. */
    fun question(f: Frame) = listOf(330 to 310, 330 to 341, 460 to 310, 460 to 341).all { (x, y) -> f[x, y].let { it.g > 75 && it.g > it.r * 2 && it.g > it.b * 1.8 } } &&
        listOf(500 to 310, 500 to 341, 630 to 310, 630 to 341).all { (x, y) -> f[x, y].let { it.r > 130 && it.r > it.g * 3 && it.r > it.b * 3 } }

    fun answer(input: Input, yes: Boolean) = if (yes) input.click(394, 326) else input.click(564, 326)

    /** A red message at the bottom right, such as "You can only have 3 Planters active at a time". */
    fun refused(f: Frame) = (430..515).windowed(3, 2).any { rows -> rows.all { y -> (660..940 step 7).count { x ->
        f[x, y].let { it.r in 185..215 && it.g in 28..52 && it.b in 18..42 } } >= 39 } }

    const val SLOT_X = 292
    const val SLOT_Y = 482
    /** The middle of slot 1 to 7 of the hotbar. */
    fun slotX(slot: Int) = SLOT_X + 62 * (slot - 1)

    /** A slot of the hotbar goes dark with a white "0s" for about a second after its item was used, also if the game refuses it. */
    fun slotUsed(f: Frame, slot: Int = 1): Boolean {
        val dx = slotX(slot) - SLOT_X
        val edge = (466..498 step 4).flatMap { y -> listOf(273, 276, 308, 311).map { x -> f[x + dx, y] } }
        return edge.count { maxOf(it.r, it.g, it.b) < 150 } >= edge.size * 0.6 &&
            (472..492).sumOf { y -> (280..305).count { x -> f[x + dx, y].let { minOf(it.r, it.g, it.b) > 215 } } } >= 25
    }

    /** Looks every 100 ms, for at most [ms], until [what] is on screen. */
    fun waitFor(eyes: Eyes, clock: Clock, ms: Long, what: (Frame) -> Boolean): Boolean {
        val end = clock.ms() + ms
        while (eyes.clearFrame(clock)?.let(what) != true) { if (clock.ms() >= end) return false; clock.sleep(100) }
        return true
    }

    private fun button(f: Frame, xs: IntRange, ys: List<Int>) = ys.all { y -> (xs step 5).count { x ->
        f[x, y].let { it.r < 70 && it.g in 35..85 && it.b in 85..150 && it.b - it.r in 42..105 } } >= xs.count() / 5 * 0.95 }

    /** On our hive pad after a respawn: true if the camera looks away, because then the back of the hive fills the bottom. */
    fun facesAway(f: Frame): Boolean {
        val points = (290 until 390 step 4).flatMap { y -> (180 until 760 step 4).map { x -> f[x, y] } }
        return points.count { it.r > 25 && it.r >= it.g && it.g > it.b * 1.6 && it.g > it.r * 0.6 } > points.size * 0.8
    }

    private const val Y = 55 // below the numbers printed on the bar
    private const val LEFT = 533
    private const val RIGHT = 717
    private const val HIDDEN = 2.5 // the first pixels of the bar are under the label
    private val LABEL = listOf(485, 500, 515, 526) // the white "Pollen" label left of the bar

    /** False on loading screens, in Roblox's menu, on the home screen and when disconnected: all of these hide or dim the bar. */
    fun visible(f: Frame) = LABEL.all { f[it, 57].let { p -> minOf(p.r, p.g, p.b) > 160 } } && (LEFT..RIGHT step 8).count { filled(f[it, Y]) || empty(f[it, Y]) } >= 20

    /** 0.0 to 1.0. The filled part goes from green over olive (dullest, spread 59) to red; the rest is grey (spread up to 25). */
    fun bag(f: Frame): Double {
        var x = LEFT
        while (x <= RIGHT && filled(f[x, Y])) x++
        return if (x == LEFT) 0.0 else (x - LEFT + HIDDEN) / (RIGHT - LEFT + 1 + HIDDEN)
    }

    private fun spread(p: Int) = maxOf(p.r, p.g, p.b) - minOf(p.r, p.g, p.b)
    private fun filled(p: Int) = spread(p) > 40 && maxOf(p.r, p.g, p.b) > 120
    private fun empty(p: Int) = spread(p) <= 40 && maxOf(p.r, p.g, p.b) in 60..210
}

/** The screen once no Roblox message covers it. */
fun Eyes.clearFrame(clock: Clock): Frame? {
    val end = clock.ms() + 15_000
    while (true) { val f = frame() ?: return null; if (!Hud.popup(f) || clock.ms() > end) return f; clock.sleep(200) }
}
