// Reads the pollen bar at the top of the game: is the game on screen, and how full is the bag?
package bss.engine

object Hud {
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
