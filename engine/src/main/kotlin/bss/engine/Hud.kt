// Reads the pollen bar at the top of the game: is the game on screen, and how full is the bag?
package bss.engine

object Hud {
    /** A Roblox message such as "You joined ..." covers the pollen bar and the signs for some seconds. */
    fun popup(f: Frame) = listOf(34, 38, 100, 104).all { y -> (560..740 step 12).all { x ->
        f[x, y].let { it.r in 37..41 && it.g in 39..43 && it.b in 46..50 } } }

    /** Roblox's own menu is open (its dark blue "Resume" button). */
    fun menu(f: Frame) = button(f, 795..895, listOf(190, 194, 216, 220))
    /** The question whether to respawn is open (its "Respawn" button). */
    fun respawnQuestion(f: Frame) = button(f, 200..460, listOf(322, 328, 366, 372))

    private fun button(f: Frame, xs: IntRange, ys: List<Int>) = ys.all { y -> (xs step 5).count { x ->
        f[x, y].let { it.r < 70 && it.g in 35..85 && it.b in 85..150 && it.b - it.r in 55..105 } } >= xs.count() / 5 * 0.95 }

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
