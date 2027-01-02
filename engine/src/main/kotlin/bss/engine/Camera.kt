// Sets Roblox's touch camera mode to Classic. In "Follow" the camera turns while walking, so every path misses its goal.
// Entry points: Camera.setClassic() right after joining, before any key press (then the menu shows another setting); Camera.read.
package bss.engine

class Camera(private val clock: Clock, private val input: Input, private val eyes: Eyes, private val log: (String) -> Unit) {
    enum class Mode { FOLLOW, CLASSIC, OTHER }
    /** [y] is where to tap the arrows beside the value. */
    class Row(val y: Int, val mode: Mode)

    /** True if the mode is Classic now. Never fails: without this the macro may still work. */
    fun setClassic(): Boolean {
        val settings = openSettings() ?: run { log("could not open the menu to check the camera"); return false }
        clock.sleep(500)
        // Without the underline, only a readable camera row justifies acting on this page.
        val done = choose(if (settings) find() else eyes.clearFrame(clock)?.let(::read))
        repeat(3) {
            if (shows(0, Hud::visible)) return done
            input.click(MENU_X, MENU_Y)
            if (shows(3000, Hud::visible)) return done
        }
        return done // a respawn closes it too
    }

    /** True on the Settings page, false in the menu on a page we cannot tell, null if the menu did not open. */
    private fun openSettings(): Boolean? {
        for (attempt in 1..5) {
            if (shows(0, Hud::visible)) input.click(MENU_X, MENU_Y)
            if (!shows(3000) { !Hud.visible(it) }) continue
            clock.sleep(1000) // it slides in
            // While the game still loads, taps on the tab can get lost. Scrolling the wrong page for the row took 50 seconds.
            for (tap in 1..6) {
                // After joining, a message can hide the bar just like the menu does, and the tap on the logo gets lost.
                if (shows(0, Hud::visible)) break
                input.click(306, 119)
                if (shows(1500, ::settingsTab)) return true
                if (tap == 6 && !shows(0, Hud::visible)) return false
            }
        }
        return null
    }

    private fun choose(found: Row?): Boolean {
        val row = found ?: run { log("did not find the camera mode in the menu; is Roblox in English or Spanish?"); return false }
        if (row.mode == Mode.CLASSIC) return true
        log(if (row.mode == Mode.FOLLOW) "the camera was set to Follow; setting it to Classic" else "setting the camera to Classic")
        // Default, Classic, Follow, from left to right.
        repeat(3) {
            input.click(if (row.mode == Mode.FOLLOW) LEFT else RIGHT, row.y)
            clock.sleep(700)
            if (eyes.clearFrame(clock)?.let(::read)?.mode == Mode.CLASSIC) { log("the camera is on Classic"); return true }
        }
        log("could not set the camera to Classic")
        return false
    }

    private fun find(): Row? {
        repeat(12) {
            eyes.clearFrame(clock)?.let(::read)?.let { return it }
            input.drag(230, 460, 230, 260, 900)
            clock.sleep(1000)
        }
        repeat(12) { // a fast phone can fling past the row: back up in small steps
            eyes.clearFrame(clock)?.let(::read)?.let { return it }
            input.drag(230, 280, 230, 400, 900)
            clock.sleep(1000)
        }
        return eyes.clearFrame(clock)?.let(::read)
    }

    private fun shows(ms: Long, what: (Frame) -> Boolean) = Hud.waitFor(eyes, clock, ms, what)

    private class Word(val left: Int, val ink: List<DoubleArray>) {
        private val total = ink.sumOf { it.sum() }
        /** How much of the ink differs: 0 = same, about 1 = nothing there or another word. */
        fun score(f: Frame, y: Int): Double {
            var sum = 0.0
            for (j in ink.indices) for (i in ink[j].indices) {
                val p = f[left + i, y + j]
                sum += kotlin.math.abs((((p.r + p.g + p.b) / 3.0 - 45) / 210).coerceIn(0.0, 1.0) - ink[j][i])
            }
            return sum / total
        }
    }

    companion object {
        const val MENU_X = 52
        const val MENU_Y = 46
        private const val LEFT = 417
        private const val RIGHT = 879
        private val LANGUAGES = listOf("ES", "EN") // the clone's Roblox decides, whatever the phone's language
        private val words = Camera::class.java.getResourceAsStream("/camera.txt")!!.reader().readLines().drop(1).chunked(17).associate { rows ->
            val (name, left) = rows[0].split(" ")
            name to Word(left.toInt(), rows.drop(1).map { row -> DoubleArray(row.length) { row[it].digitToInt(16) / 15.0 } })
        }

        /** The open tab of the menu has a white line below its name. */
        fun settingsTab(f: Frame) = (152..154).any { y ->
            f[210, y].r < 200 && (230..385 step 5).count { x -> f[x, y].let { minOf(it.r, it.g, it.b) > 200 } } >= 30
        }

        /** The camera row of the open settings menu, or null if it is not on screen. */
        fun read(f: Frame): Row? {
            val (lang, y, score) = LANGUAGES.flatMap { l -> words.getValue("LABEL_$l").let { w -> (160..505).map { Triple(l, it, w.score(f, it)) } } }.minByOrNull { it.third }!!
            if (score > 0.5) return null
            fun value(name: String) = (-1..1).minOf { words.getValue("${name}_$lang").score(f, y + it) }
            return Row(y + 7, if (value("CLASSIC") < 0.7) Mode.CLASSIC else if (value("FOLLOW") < 0.7) Mode.FOLLOW else Mode.OTHER)
        }
    }
}
