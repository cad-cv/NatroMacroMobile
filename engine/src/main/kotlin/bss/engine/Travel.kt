// Going to the red cannon, step by step like nm_gotoRamp and nm_gotoCannon in Natro.
package bss.engine

import bss.ahk.Interpreter
import bss.ahk.NatroVars
import bss.ahk.Parser

class Lost(message: String) : Exception(message)

class Travel(private val clock: Clock, private val input: Input, private val eyes: Eyes, private val log: (String) -> Unit) {
    fun sees(sign: Sign) = eyes.frame()?.let { sign in Signs.read(it) } == true

    /** From the ramp: jump onto the roof, hold right until the cannon sign shows, step back if it was passed. */
    fun gotoCannon(host: ScriptHost) {
        val run = { source: String -> Interpreter(host, KEYS).run(Parser.parse(source)) }
        run("Send \"{Space down}{\" RightKey \" down}\"\nSleep 100\nSend \"{Space up}\"\nWalk(2)\nSend \"{\" FwdKey \" down}\"\n" +
            "Walk(1.5)\nSend \"{\" FwdKey \" up}{\" RightKey \" up}\"")
        host.key("D", true)
        try {
            val end = clock.ms() + 10_000
            while (!sees(Sign.RED_CANNON)) {
                if (clock.ms() > end) throw Lost("the cannon sign did not show up")
                clock.sleep(15)
            }
        } finally { host.key("D", false) }
        repeat(9) {
            clock.sleep(500)
            if (sees(Sign.RED_CANNON)) return
            log("walked past the cannon, stepping back")
            run("nm_Walk(1.5, LeftKey)")
        }
        throw Lost("the cannon sign went away")
    }

    /** From the ramp: hold left until one of our hive signs shows, step back if it was passed (nm_findHiveSlot). */
    fun findHive(host: ScriptHost) {
        if (!atHive()) {
            host.key("A", true)
            try {
                val end = clock.ms() + 15_000
                while (!atHive()) {
                    if (clock.ms() > end) throw Lost("our hive did not show up")
                    clock.sleep(15)
                }
            } finally { host.key("A", false) }
        }
        repeat(9) {
            clock.sleep(500)
            if (atHive()) return
            log("walked past the hive, stepping back")
            Interpreter(host, KEYS).run(Parser.parse("nm_Walk(1.5, RightKey)"))
        }
        throw Lost("the hive sign went away")
    }

    /** Respawns through Roblox's menu; the phone version ignores Natro's "R" key. Ends at the spawn, facing the hives. */
    fun respawn() {
        input.releaseAll()
        input.key("ESC", true); clock.sleep(60); input.key("ESC", false)
        clock.sleep(1000)
        input.click(479, 205) // Respawn
        clock.sleep(700)
        input.click(328, 349) // confirm
        clock.sleep(RESPAWN_MS)
    }

    /** From the spawn to a hive pad (slotMove, natro_macro.ahk line 1558). True if a hive sign is up there. */
    fun spawnToHive(host: ScriptHost, slot: Int): Boolean {
        Interpreter(host, KEYS).run(Parser.parse(SLOT_MOVE[slot - 1]))
        clock.sleep(700)
        return HIVE_SIGNS.any(::sees)
    }

    /** Claims [preferred] or, if it is taken, the next free hive. Returns its number. */
    fun claimHive(host: ScriptHost, preferred: Int): Int {
        for (slot in listOf(preferred) + (1..6).filter { it != preferred }) {
            if (spawnToHive(host, slot)) {
                if (sees(Sign.CLAIM_HIVE)) { input.key("E", true); clock.sleep(100); input.key("E", false); clock.sleep(1500) }
                if (atHive()) { log("hive $slot is ours"); return slot }
            }
            log("hive $slot is taken")
            respawn()
        }
        throw Lost("no free hive found")
    }

    fun atHive() = sees(Sign.COLLECT_POLLEN) || sees(Sign.MAKE_HONEY) || sees(Sign.STOP_MAKING)

    private companion object {
        val KEYS = NatroVars.KEYS
        val HIVE_SIGNS = listOf(Sign.CLAIM_HIVE, Sign.COLLECT_POLLEN, Sign.MAKE_HONEY, Sign.STOP_MAKING)
        const val RESPAWN_MS = 7000L
        val SLOT_MOVE = listOf(
            "nm_Walk(4, RightKey)\nnm_Walk(20, RightKey, FwdKey)",
            "nm_Walk(13, FwdKey, RightKey)\nnm_Walk(6, FwdKey)",
            "nm_Walk(20, FwdKey)\nnm_Walk(4, BackKey)",
            "nm_Walk(13, LeftKey, FwdKey)\nnm_Walk(6, FwdKey)",
            "nm_Walk(4, LeftKey)\nnm_Walk(20, LeftKey, FwdKey)",
            "nm_Walk(12, LeftKey, FwdKey)\nnm_Walk(13, LeftKey)\nnm_Walk(10, LeftKey, FwdKey)")
    }
}
