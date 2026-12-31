// Reads the pollen bar (is the game on screen, how full is the bag) and the boxes that can cover the game.
package bss.engine

object Hud {
    /** A Roblox message such as "You joined ..." covers the pollen bar and the signs for some seconds. */
    fun popup(f: Frame) = listOf(34, 38, 100, 104).all { y -> (560..740 step 12).count { x ->
        f[x, y].let { it.r in 37..41 && it.g in 39..43 && it.b in 46..50 } } >= 15 }

    /** Roblox's own menu is open (its dark blue "Resume" button). */
    fun menu(f: Frame) = button(f, 795..895, listOf(190, 194, 216, 220), 244)
    /** The question whether to respawn is open (its "Respawn" button). */
    fun respawnQuestion(f: Frame) = button(f, 200..460, listOf(322, 328, 366, 372), 305)

    /** The game's own blue box with a green "Yes" and a red "No", for planters and other items. */
    fun question(f: Frame): Boolean {
        // Sample the blue panel around both buttons. The game also draws a slightly darker version.
        if (listOf(320, 480, 642).any { x -> f[x, 328].let { it.r !in 35..65 || it.g !in 105..145 || it.b < 215 } }) return false
        fun corners(left: Int, right: Int, matches: (Int) -> Boolean) =
            listOf(f[left, 310], f[left, 341], f[right, 310], f[right, 341]).count(matches) >= 3
        return corners(330, 460) { it.g > 75 && it.g > it.r * 2 && it.g > it.b * 1.8 } &&
            corners(500, 630) { it.r > 130 && it.r > it.g * 3 && it.r > it.b * 3 }
    }

    fun answer(input: Input, yes: Boolean) = if (yes) input.click(394, 326) else input.click(564, 326)

    /** The box is a little transparent: 201, 41, 30 in front of white, 177, 36, 25 in front of black. */
    internal fun redMessage(p: Int) = p.r in 170..215 && p.g in 28..60 && p.b in 18..50 && p.r - p.g >= 130

    /** A red message at the bottom right, such as "You can only have 3 Planters active at a time". */
    fun refused(f: Frame): Boolean {
        // Slot 7 and AUTO can cover the left end. Require a band with a right edge, not a red scene.
        var rows = 0
        for (y in 430..519) {
            if (redMessage(f[940, y]) && !redMessage(f[953, y]) && (700..938 step 7).count { redMessage(f[it, y]) } >= 33) {
                if (++rows == 3) return true
            } else rows = 0
        }
        return false
    }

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

    private fun button(f: Frame, xs: IntRange, ys: List<Int>, outside: Int): Boolean {
        fun blue(p: Int) = p.r < 70 && p.g in 35..85 && p.b in 85..150 && p.b - p.r in 42..105
        // A blue wall can fill the entire sample. Check that the button ends before the next row.
        val samples = xs step 5
        return ys.all { y -> samples.count { blue(f[it, y]) } >= samples.count() * 0.90 } &&
            samples.count { blue(f[it, outside]) } < samples.count() / 2
    }

    /** On our hive pad after a respawn: true if the camera looks away. It either sticks behind the hive, whose back then fills the bottom, or it looks
        out over the pads: then hardly anything is as yellow as a hive (0.07 to 0.10 of the picture, else 0.31 to 0.51; clone 1, 2026-12-31). */
    fun facesAway(f: Frame): Boolean = comb(f) < 0.2

    /** How much of the picture looks like the front of a hive, 0 to 1. */
    fun comb(f: Frame): Double {
        if (behindTheHive(f)) return 0.0
        var hits = 0
        var total = 0
        for (y in COMB_ROWS step 4) for (x in 130 until 790 step 4) {
            val p = f[x, y]
            if (p.r > 25 && p.r >= p.g && p.g > p.b * 1.4 && p.g > p.r * 0.55) hits++
            total++
        }
        return hits.toDouble() / total
    }
    private val COMB_ROWS = 150 until 290

    private fun behindTheHive(f: Frame): Boolean {
        var hits = 0
        var total = 0
        for (y in 290 until 390 step 4) for (x in 180 until 760 step 4) {
            val p = f[x, y]
            if (p.r > 25 && p.r >= p.g && p.g > p.b * 1.6 && p.g > p.r * 0.6) hits++
            total++
        }
        return hits > total * 0.8
    }

    private const val Y = 55 // below the numbers printed on the bar
    /** Smallest strip containing both the bar and its label, also used by the dashboard. */
    val BAR_ROWS = Y - 1..57
    private const val LEFT = 533
    private const val RIGHT = 717
    private const val HIDDEN = 2.5 // the first pixels of the bar are under the label
    private val LABEL = listOf(485, 500, 515, 526) // the white "Pollen" label left of the bar

    /** False on loading screens, in Roblox's menu, on the home screen and when disconnected: all of these hide or dim the bar. */
    fun visible(f: Frame): Boolean {
        if (LABEL.count { f[it, 57].let { p -> minOf(p.r, p.g, p.b) > 160 } } < 3) return false
        // A blank light grey panel can match both the label and the old empty-bar test.
        return (LEFT..RIGHT step 8).count { x -> bar(f, x) { filled(it) || empty(it) } } >= 20
    }

    /** The three rows below the numbers agree even when text or a stray pixel cuts through one row. */
    private inline fun bar(f: Frame, x: Int, test: (Int) -> Boolean): Boolean {
        val a = test(f[x, Y])
        val b = test(f[x, Y + 1])
        return if (a == b) a else test(f[x, Y - 1])
    }

    /** 0.0 to 1.0. Bridge an isolated damaged column within the fill, never a gap into a second patch. */
    fun bag(f: Frame): Double {
        var end = LEFT
        for (x in LEFT..RIGHT) {
            if (bar(f, x, ::filled)) end = x + 1
            else if (x > end) break
        }
        return if (end == LEFT) 0.0 else (end - LEFT + HIDDEN) / (RIGHT - LEFT + 1 + HIDDEN)
    }

    private fun spread(p: Int) = maxOf(p.r, p.g, p.b) - minOf(p.r, p.g, p.b)
    private fun filled(p: Int) = spread(p) > 40 && maxOf(p.r, p.g) > 120 && p.b < maxOf(p.r, p.g)
    private fun empty(p: Int) = spread(p) <= 40 && maxOf(p.r, p.g, p.b) in 60..160
}

/** Never act on a frozen picture. Allow brief rendering stalls without treating them as a disconnect. */
internal fun Eyes.freshFrame(rows: IntRange? = null): Frame? {
    if (ageMs() > 500) return null
    return if (rows == null) frame() else strip(rows)
}

/** A brief fade or an unreadable bar should cost a second, not the bag and a respawn. */
internal fun Eyes.gameFrame(clock: Clock): Frame {
    val end = clock.ms() + 1000
    do {
        val f = clearFrame(clock)
        if (f != null && Hud.visible(f)) return f
        if (clock.ms() >= end) throw Lost("the game is not on screen")
        clock.sleep(100)
    } while (true)
}

/** A persistent overlay is not evidence that a sign or dialog underneath has disappeared. */
fun Eyes.clearFrame(clock: Clock): Frame? {
    val start = clock.ms()
    while (true) {
        val f = freshFrame()
        if (f != null && !Hud.popup(f)) return f
        if (clock.ms() - start >= if (f == null) 1500 else 15_000) return null
        clock.sleep(if (f == null) 100 else 200)
    }
}
