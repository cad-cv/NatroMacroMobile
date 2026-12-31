// Going to the red cannon, step by step like nm_gotoRamp and nm_gotoCannon in Natro.
package bss.engine

import bss.ahk.Interpreter
import bss.ahk.NatroVars
import bss.ahk.Parser
import kotlin.math.abs

open class Lost(message: String) : Exception(message)
/** Every hive looked taken. With the camera on "Follow" the walks miss them all, and only a new join lets us set it for sure. */
class NoHive : Lost("no free hive found")

class Travel(private val clock: Clock, private val input: Input, private val eyes: Eyes, private val log: (String) -> Unit) {
    fun sees(sign: Sign) = eyes.freshFrame(Signs.ROWS)?.let { Signs.sees(it, sign) } == true

    /** From the ramp: jump onto the roof, hold right until the cannon sign shows, step back if it was passed. */
    fun gotoCannon(host: ScriptHost) {
        val run = { source: String -> Interpreter(host, KEYS).run(Parser.parse(source)) }
        run("Send \"{Space down}{\" RightKey \" down}\"\nSleep 100\nSend \"{Space up}\"\nWalk(2)\nSend \"{\" FwdKey \" down}\"\n" +
            "Walk(1.5)\nSend \"{\" FwdKey \" up}{\" RightKey \" up}\"")
        var jump = clock.ms() + JUMP_MS
        approach(host, "D", 10_000, "the cannon sign did not show up", { Signs.sees(it, Sign.RED_CANNON) }) {
            if (clock.ms() > jump) { // too early the first time: we push against the edge of the roof
                log("jumping onto the roof again")
                host.key("SPACE", true)
                try { clock.sleep(100) } finally { host.key("SPACE", false) }
                jump = clock.ms() + JUMP_MS
            }
        }
        repeat(9) {
            clock.sleep(500)
            if (shows(250) { Signs.sees(it, Sign.RED_CANNON) }) return
            log("walked past the cannon, stepping back")
            run("nm_Walk(1.5, LeftKey)")
        }
        throw Lost("the cannon sign went away")
    }

    /** Stop moving while a notification hides the sign or the display stalls. A fast walk can pass a hive in half a second. */
    private fun approach(host: ScriptHost, key: String, ms: Long, miss: String, found: (Frame) -> Boolean, moving: () -> Unit = {}) {
        var end = clock.ms() + ms
        val limit = end + 15_000
        var held = false
        try {
            while (clock.ms() <= end) {
                val f = eyes.freshFrame(34..Signs.ROWS.last)
                if (f == null || Hud.popup(f)) {
                    if (held) { host.key(key, false); held = false }
                    val paused = clock.ms()
                    val clear = eyes.clearFrame(clock) ?: throw Lost("the game is not on screen")
                    if (found(clear)) return
                    end = minOf(limit, end + clock.ms() - paused)
                } else {
                    if (found(f)) return
                    if (!held) { host.key(key, true); held = true }
                    moving()
                }
                clock.sleep(15)
            }
            throw Lost(miss)
        } finally { if (held) host.key(key, false) }
    }

    private fun ours(f: Frame) = OUR_SIGNS.any { Signs.sees(f, it) }

    /** The sign of our hive; it takes a moment after the last step. */
    fun arrived() = shows(1000, ::ours)

    /** From the ramp: hold left until one of our hive signs shows, step back if it was passed (nm_findHiveSlot). */
    fun findHive(host: ScriptHost) {
        if (!arrived()) approach(host, "A", 15_000, "our hive did not show up", ::ours)
        repeat(9) {
            clock.sleep(500)
            if (shows(250, ::ours)) return
            log("walked past the hive, stepping back")
            Interpreter(host, KEYS).run(Parser.parse("nm_Walk(1.5, RightKey)"))
        }
        throw Lost("the hive sign went away")
    }

    /** Counts our respawns: each one takes the sprinklers away. */
    var lives = 0
        private set

    /** Respawns and ends on our hive pad with the camera towards the hive, as the travel paths expect. False if we own no hive. */
    fun backToHive(host: ScriptHost): Boolean {
        respawn()
        return backAtHive(host)
    }

    private fun comb(): Double {
        val f = eyes.gameFrame(clock)
        if (!ours(f)) throw Lost("the hive sign went away")
        return Hud.comb(f)
    }

    private fun backAtHive(host: ScriptHost): Boolean {
        // A slow spawn can show the bar before the sign. Do not start claiming another hive on that first frame.
        if (!shows(3000, ::ours)) return false
        fun facingHive(f: Frame) = ours(f) && !Hud.facesAway(f)
        if (shows(200, ::facingHive)) return true
        var before = comb()
        repeat(2) {
            log("turning the camera to the hive")
            Interpreter(host, KEYS).run(Parser.parse("Send \"{\" RotRight \" 4}\"\nSleep 500"))
            // A late turn must not immediately trigger a second half-turn that undoes it.
            if (shows(1000, ::facingHive)) return true
            // A hive with another skin may never look like one; then the better one of the two views is it.
            val now = comb()
            if (now > before * 1.3) return true
            before = now
        }
        throw Lost("the camera still faces away from the hive")
    }

    /** Respawns through Roblox's menu; the phone version ignores Natro's "R" key. Ends on our hive pad, or at the spawn without a hive. */
    fun respawn() {
        lives++
        input.releaseAll()
        repeat(4) { i ->
            val start = eyes.clearFrame(clock) ?: throw Lost("the game is not on screen")
            if (!Hud.menu(start) && !Hud.respawnQuestion(start)) {
                // The logo opens the same menu as ESC. Keys can be late or lost while someone uses the phone.
                if (i % 2 == 0) input.click(Camera.MENU_X, Camera.MENU_Y) else input.tap("ESC", eyes, clock, 60)
                if (!shows(3000, Hud::menu)) return@repeat
                clock.sleep(400) // it slides in
            }
            if (!shows(0, Hud::respawnQuestion)) input.click(479, 205)
            if (!shows(2000, Hud::respawnQuestion)) return@repeat
            clock.sleep(300)
            input.click(328, 349)
            clock.sleep(700)
            // A missing image cannot confirm the tap. Re-read the dialog before attempting another reset.
            if (shows(1200) { !Hud.respawnQuestion(it) && !Hud.menu(it) }) return clock.sleep(RESPAWN_MS)
        }
        throw Lost("could not respawn")
    }

    private fun shows(ms: Long, what: (Frame) -> Boolean) = Hud.waitFor(eyes, clock, ms, what)

    /** From the spawn to a hive pad (slotMove, natro_macro.ahk line 1558). True if a hive sign is up there. */
    fun spawnToHive(host: ScriptHost, slot: Int): Boolean {
        Interpreter(host, KEYS).run(Parser.parse(SLOT_MOVE[slot - 1]))
        clock.sleep(700)
        return eyes.clearFrame(clock)?.let { f -> Signs.read(f).any { it in HIVE_SIGNS } } == true
    }

    /** Claims [preferred] or, if it is taken, walks along the hives to the next free one. Returns its number. */
    fun claimHive(host: ScriptHost, preferred: Int): Int {
        repeat(2) {
            val pressed = claimInRow(host, preferred) { return it }
            respawn()
            if (backAtHive(host)) return (pressed ?: preferred).also { log("hive $it is ours after all") } // the game was slow to say so
        }
        throw NoHive()
    }

    /** From the spawn to [first] and on from hive to hive, without a respawn. Null if none was free, or the number of one that did not answer. */
    private inline fun claimInRow(host: ScriptHost, first: Int, ours: (Int) -> Unit): Int? {
        var at = first
        for (slot in row(first)) {
            if (slot == first) {
                // Roblox ignores the first key after a touch while it changes from touch to keyboard; the way to the hives was lost that way.
                input.tap("W", eyes, clock, 150); clock.sleep(1000)
                spawnToHive(host, slot)
            } else {
                // A step back first, because some hives stick out further. Slot 3 is reached with one already.
                if (at == first && first != 3) Interpreter(host, KEYS).run(Parser.parse("nm_Walk(1.5, BackKey)"))
                Interpreter(host, KEYS).run(Parser.parse("nm_Walk(${"%.1f".format(java.util.Locale.ROOT, HIVE_TILES * abs(slot - at))}, ${if (slot > at) "LeftKey" else "RightKey"})"))
            }
            at = slot
            if (!shows(1000) { Signs.sees(it, Sign.CLAIM_HIVE) }) { log("hive $slot is taken"); continue }
            repeat(2) {
                if (sees(Sign.CLAIM_HIVE)) input.tap("E", eyes, clock)
                if (shows(4000, ::ours)) { log("hive $slot is ours"); ours(slot) }
            }
            return slot
        }
        return null
    }

    fun atHive() = shows(1000, ::ours)

    private companion object {
        val KEYS = NatroVars.KEYS
        val OUR_SIGNS = setOf(Sign.COLLECT_POLLEN, Sign.MAKE_HONEY, Sign.STOP_MAKING)
        val HIVE_SIGNS = OUR_SIGNS + Sign.CLAIM_HIVE
        const val RESPAWN_MS = 7000L
        const val JUMP_MS = 2500L // a good jump shows the sign well before
        const val HIVE_TILES = 9.2 // from one hive to the next (nm_claimHiveSlot)
        /** Hive 1 is on the right, 6 on the left: first to the nearer end, then back and on to the other one. */
        fun row(first: Int): List<Int> { val (right, left) = (first - 1 downTo 1).toList() to (first + 1..6).toList()
            return listOf(first) + if (right.size <= left.size) right + left else left + right }
        val SLOT_MOVE = listOf(
            "nm_Walk(4, RightKey)\nnm_Walk(20, RightKey, FwdKey)",
            "nm_Walk(13, FwdKey, RightKey)\nnm_Walk(6, FwdKey)",
            "nm_Walk(20, FwdKey)\nnm_Walk(4, BackKey)",
            "nm_Walk(13, LeftKey, FwdKey)\nnm_Walk(6, FwdKey)",
            "nm_Walk(4, LeftKey)\nnm_Walk(20, LeftKey, FwdKey)",
            "nm_Walk(12, LeftKey, FwdKey)\nnm_Walk(13, LeftKey)\nnm_Walk(10, LeftKey, FwdKey)")
    }
}
