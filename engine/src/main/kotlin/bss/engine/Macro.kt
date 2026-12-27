// The whole loop for one instance: join, claim a hive, fly to a field, gather, walk home, make honey; recover from anything.
package bss.engine

import bss.ahk.Interpreter
import bss.ahk.Parser

/** What the macro needs besides the screen and keys. */
interface Session {
    fun setting(name: String): String?
    fun save(name: String, value: String)
    fun script(folder: String, name: String): String
    /** Restarts the game straight into the private server or the public game. */
    fun join()
    /** Unix time in seconds. */
    fun now(): Long
    fun status(text: String)
}

class Macro(private val clock: Clock, private val input: Input, private val eyes: Eyes, private val session: Session, private val host: ScriptHost,
            private val vars: () -> Map<String, Any>) {
    private val travel = Travel(clock, input, eyes, session::status)
    private var hive = 0
    private var turnBack = "" // camera turn to undo before any walk home
    private var fieldIndex = 0
    private var lastBooster: String? = null

    /** Runs until interrupted. Every failure ends in a respawn; three in a row in a fresh join. */
    fun run() {
        var failures = 0
        while (true) {
            try {
                if (!inGame()) rejoin()
                if (hive == 0) claim()
                while (true) visit(Jobs.due(session.now(), lastBooster, session::setting) ?: break)
                cycle(field())
                fieldIndex++
                failures = 0
            } catch (e: Exception) {
                if (e is InterruptedException) throw e
                input.releaseAll()
                failures++
                session.status("problem $failures: ${e.message ?: e}")
                turnBack = ""
                if (failures >= 3 || !inGame()) { rejoin(); failures = 0 } else recover()
            }
        }
    }

    private fun cycle(field: Field) {
        session.status("traveling to ${field.name}")
        run(session.script("paths", "gtf-${field.file}"))
        session.status("gathering in ${field.name}")
        run(field.sprinkler(setting("MoveSpeedNum", 28.0)))
        run(field.turn)
        turnBack = field.turnBack
        val reason = gather(field)
        run(turnBack)
        turnBack = ""
        session.status("$reason; going home")
        if (field.walkBack) {
            run(session.script("paths", "wf-${field.file}"))
            travel.findHive(host)
            convert()
        } else recover()
    }

    /** One dispenser or booster: two tries, then it waits for its next turn. Starts and ends at the hive. */
    private fun visit(job: Job) {
        if (job in Jobs.BOOST.values) lastBooster = job.title
        for (attempt in 1..2) {
            session.status("traveling to the ${job.title}${if (attempt == 2) " (attempt 2)" else ""}")
            val there = try {
                run(session.script("paths", job.path))
                clock.sleep(300)
                eyes.frame()?.let(Signs::prompt) == true
            } catch (e: Lost) { input.releaseAll(); session.status(e.message!!); false }
            if (there) {
                press("E")
                run(job.after)
                session.status("used the ${job.title}")
            }
            if (there || attempt == 2) session.save(job.done, "${session.now() - if (there) 0 else job.seconds - job.retry}")
            recover()
            if (there) return
        }
        session.status("could not use the ${job.title}")
    }

    private fun gather(field: Field): String {
        val pattern = session.script("patterns", field.pattern)
        val end = clock.ms() + (field.minutes * 60_000).toLong()
        var fullest = 0.0
        var lastGain = clock.ms()
        input.hold(TOOL_X, TOOL_Y, true)
        try {
            while (clock.ms() < end) {
                run(pattern, field.patternVars())
                val f = eyes.frame()?.takeIf(Hud::visible) ?: throw Lost("the game is not on screen")
                val bag = Hud.bag(f)
                if (bag * 100 >= field.percent - 2) return "the bag is ${(bag * 100).toInt()}% full"
                if (bag > fullest + 0.004) { fullest = bag; lastGain = clock.ms() }
                if (clock.ms() - lastGain > NO_GAIN_MS) throw Lost("no pollen for ${NO_GAIN_MS / 60_000} minutes")
            }
        } finally { input.hold(TOOL_X, TOOL_Y, false) }
        return "gathered ${field.minutes.toInt()} minutes"
    }

    /** At the hive: press E until the bag is empty (nm_convert), at most five minutes. */
    private fun convert() {
        if (!travel.atHive()) throw Lost("not at the hive")
        session.status("making honey")
        val end = clock.ms() + 5 * 60_000
        var empty = 0
        while (clock.ms() < end) {
            val f = eyes.frame()?.takeIf(Hud::visible) ?: throw Lost("the game is not on screen")
            val signs = Signs.read(f)
            if (Sign.MAKE_HONEY in signs) press("E")
            empty = if (Hud.bag(f) == 0.0 && Sign.MAKE_HONEY !in signs) empty + 1 else 0
            if (empty >= 3 && Sign.STOP_MAKING !in signs) return
            clock.sleep(1000)
        }
        throw Lost("the bag did not empty in 5 minutes")
    }

    private fun recover() {
        session.status("respawning")
        travel.respawn()
        if (!travel.spawnToHive(host, hive)) throw Lost("did not reach hive $hive after respawning")
        convert()
    }

    private fun claim() {
        session.status("claiming a hive")
        hive = travel.claimHive(host, setting("HiveSlot", 6.0).toInt().coerceIn(1, 6))
        session.save("HiveSlot", "$hive")
        convert()
    }

    private fun rejoin() {
        hive = 0
        repeat(JOIN_TRIES) {
            session.status("joining the game")
            session.join()
            val end = clock.ms() + JOIN_MS
            clock.sleep(5000)
            while (clock.ms() < end) {
                if (inGame()) { clock.sleep(4000); if (inGame()) return }
                clock.sleep(1000)
            }
            session.status("the game did not open")
        }
        session.status("waiting 5 minutes before trying to join again")
        clock.sleep(5 * 60_000)
    }

    private fun inGame() = eyes.ageMs() < 5000 && eyes.frame()?.let(Hud::visible) == true
    private fun press(key: String) { input.key(key, true); clock.sleep(100); input.key(key, false) }
    private fun setting(name: String, default: Double) = session.setting(name)?.toDoubleOrNull() ?: default
    private fun run(source: String, extra: Map<String, Any> = emptyMap()) { if (source.isNotEmpty()) Interpreter(host, vars() + extra).run(Parser.parse(source)) }

    /** FieldName1 to FieldName3 in turn, like Natro's rotation. */
    private fun field(): Field {
        val slots = (1..Options.SLOTS).filter { n -> session.setting("FieldName$n").let { !it.isNullOrBlank() && it != "None" } }.ifEmpty { listOf(1) }
        val n = slots[fieldIndex % slots.size]
        return Field.named(session.setting("FieldName$n") ?: "Sunflower").with { key -> Options.FIELD[key]?.let { session.setting(it + n) } }
    }

    private companion object {
        const val TOOL_X = 700
        const val TOOL_Y = 400
        const val NO_GAIN_MS = 180_000L
        const val JOIN_MS = 75_000L
        const val JOIN_TRIES = 3
    }
}
