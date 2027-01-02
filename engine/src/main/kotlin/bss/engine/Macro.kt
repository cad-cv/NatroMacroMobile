// The whole loop for one instance: join, claim a hive, fly to a field, gather, walk home, make honey; recover from anything.
package bss.engine

import bss.ahk.Interpreter
import bss.ahk.Parser

/** What the macro needs besides the screen and keys. */
interface Session {
    fun setting(name: String): String?
    fun save(name: String, value: String)
    fun script(folder: String, name: String): String
    /** Restarts the game straight into the private server; [public] or without a link into any public one. */
    fun join(public: Boolean = false)
    /** Unix time in seconds. */
    fun now(): Long
    fun status(text: String)
    /** Report an item use without changing the current step or ending its time in the hourly report. */
    fun note(text: String) = status(text)
    /** Tad sync: the field that is boosted now, and the news that we have boosted one. */
    fun boost(): Boost? = null
    fun boosted(boost: Boost) = Unit
    /** Tad sync: the leading account says every second that it makes honey, and the others ask if it does. */
    fun makingHoney() = Unit
    fun leaderMakesHoney() = false
}

/** Ends a pattern because a planter's sign came by. */
private class Passing : Exception()

/** Ends a pattern because the bag is full; a lap can take 46 seconds. */
private class Full : Exception()

/** Ends a pattern because a trip is due that may interrupt gathering. */
private class Errand(val what: String) : Exception()

/** Ends a pattern because another field is boosted (TadSync). */
private class Called(val field: String) : Exception()

class Macro(private val clock: Clock, private val input: Input, private val eyes: Eyes, private val session: Session, private val host: ScriptHost,
            private val tokenEyes: TokenEyes = NoTokens, private val vars: () -> Map<String, Any>) {
    private val travel = Travel(clock, input, eyes, session::status)
    private val camera = Camera(clock, input, eyes, session::status)
    private val inventory = Inventory(clock, input, eyes)
    private val gardener = Gardener(clock, input, eyes, session, inventory, { run(it) }, ::findSign, ::recover)
    private val glitter = Glitter(clock, input, eyes, session)
    private val enzymes = Enzymes(clock, input, session)
    private val snowflakes = Snowflakes(clock, input, session)
    private val hotbar = Hotbar(clock, input, session)
    private val dice = FieldDice(clock, input, session)
    private val tokens = Tokens(clock, tokenEyes, session, host.trail)
    private var hive = 0
    private var fresh = false // just joined, so we stand at the spawn and own no hive
    private var turnBack = "" // camera turn to undo before any walk home
    private var joined = false // by this macro, since it was started
    private var steady = false // the touch camera is on Classic
    private var gathered = false // since the last time the balloon was emptied
    private var fieldIndex = 0
    private var ring: Ring? = null // of the on-screen stick, as last seen in this visit to a field
    private var missed = false
    private var rest: Long? = null // of a visit that a trip interrupted, in ms
    private var lastBooster: String? = null
    private var failures = 0 // since the last field
    private var sprinklers = "" // where ours stand, see placeSprinklers
    private var strays = 0 // ways home in a row that missed our hive

    /** Runs until interrupted. After a failure it respawns; after three without a field between them, three missed ways home in a row, or without a hive, it joins again. */
    fun run() {
        // Whoever opened the game may have left the camera on "Follow". Before any key press, or the menu hides the setting.
        // Walking by touch needs that setting for sure, and only a new join shows it for sure.
        if (inGame() && !touchWalk()) camera.setClassic()
        while (true) {
            try {
                if (failures >= 3 || strays >= 3 || (touchWalk() && !joined) || !stillInGame()) {
                    if (!rejoin()) continue
                    failures = 0
                    strays = 0
                }
                if (hive == 0) claim() else if (failures > 0) recover()
                while (called() == null) if (!gardener.work()) visit(Jobs.due(session.now(), lastBooster, session::setting) ?: break)
                called().let { boost ->
                    if (boost != null) cycle(TadSync.field(boost.field, session::setting), boost.until) else { cycle(field()); if (rest == null) fieldIndex++ }
                }
                failures = 0
            } catch (e: Exception) {
                if (e is InterruptedException) throw e
                input.releaseAll()
                if (e is NoHive) failures = 3 else failures++
                session.status("problem $failures: ${e.message ?: e}")
                turnBack = ""
                if (failures > 3) clock.sleep(10_000) // joining fails too: no use in trying several times a second
            }
        }
    }

    /** Tad sync: the boost to farm, if this account takes part and enough of it is left. */
    private fun called(): Boost? = if (TadSync.role(session::setting) == "Off" && !FieldDice.forBlue(session::setting)) null else session.boost()?.takeIf(glitter::worth)

    /** [until]: farm a boosted field to the end of its boost instead of the field's own time. */
    private fun cycle(field: Field, until: Long? = null) {
        session.status("traveling to ${field.name}")
        host.trail.travel()
        host.trail.shiftLock = field.shiftLock
        run(session.script("paths", field.path))
        session.status("gathering in ${field.name}")
        gathered = true
        gardener.here = field.name
        glitter.use(field.name)
        placeSprinklers(field)
        run(field.turn)
        turnBack = field.turnBack
        if (field.shiftLock) press("SHIFT")
        val reason = try { gather(field, until) } catch (e: Called) {
            turnBack = "" // a respawn turns the camera back
            session.status("${e.field} is boosted; going there")
            null
        } catch (_: Died) {
            turnBack = ""
            sprinklers = ""
            session.status("died in ${field.name}; going back")
            clock.sleep(6000).let { null } // the game puts us at the spawn first
        } finally { if (field.shiftLock) press("SHIFT") } // it is a toggle
        failures = 0 // it works again; joining would cost the hour of the report
        if (reason == null) return hop()
        glitter.leaving(field.name)
        run(turnBack)
        turnBack = ""
        session.status("$reason; going home")
        if (field.walkBack && walkHome(field)) {
            strays++
            travel.findHive(host)
            strays = 0
            convert()
        } else recover()
    }

    /** Back to the hive on the way to a boosted field. Most of the boost would be gone after making honey, so a bag with room is kept. */
    private fun hop() {
        session.status("respawning")
        if (!travel.backToHive(host)) throw Lost("not at hive $hive after respawning")
        val f = eyes.gameFrame(clock)
        if (Hud.bag(f) >= ROOM || byTheClock() && balloonIsDue()) convert()
    }

    /** Right after using a booster: the message says which field it was. */
    private fun announce() {
        val at = session.now()
        var field: String? = null
        Hud.waitFor(eyes, clock, 6000) { f -> field = Messages.boosted(f); field != null }
        val f = field ?: return session.status("could not read which field was boosted")
        session.status("$f is boosted; everyone farms there")
        glitter.restart()
        session.boosted(Boost(f, at + TadSync.SECONDS))
    }

    /** Natro's way to the hives. The one from Pine Tree presses E blindly at the blue cannon; a few steps beside it is the Royal Jelly shop. */
    private fun walkHome(field: Field): Boolean {
        class NoCannon : Exception()
        if (field.name == "Pine Tree") host.beforeE = { if (!findBlueCannon()) throw NoCannon() } // others press E at a portal or have no such key
        val way = session.script("paths", field.home)
        try {
            run(way)
            // Natro's ways end right at hive 3 if it is ours. With much haste the landing can be off; then on to the ramp, as for every other hive.
            if (hive == 3 && "case 3" in way && !travel.arrived()) run("nm_Walk(5, FwdKey)\nnm_Walk(1.5, BackKey)\nnm_Walk(35, RightKey)\nnm_Walk(2.7, BackKey)")
        } catch (_: NoCannon) {
            host.letGo()
            run("loop 4\nSend \"{\" ZoomOut \"}\"\nSend \"{\" RotRight \" 3}\"") // Dully's path has zoomed in and turned; a respawn leaves both
            session.status("could not find the blue cannon")
            return false
        } finally { host.beforeE = null }
        return true
    }

    private fun findBlueCannon(): Boolean {
        fun look() = travel.sees(Sign.BLUE_CANNON)
        if (Hud.waitFor(eyes, clock, 600) { Signs.sees(it, Sign.BLUE_CANNON) }) return true
        for ((key, tiles) in listOf("BackKey" to 2, "FwdKey" to 4, "BackKey" to 2, "LeftKey" to 2, "RightKey" to 4)) {
            run("nm_Walk($tiles, $key)\nSleep 400")
            if (look()) return true
        }
        return false
    }

    /** nm_setSprinkler, but only if they do not stand there yet. Sprinklers that come in numbers are placed in a jump, as in Natro. */
    private fun placeSprinklers(field: Field) {
        val type = session.setting("SprinklerType") ?: "Supreme"
        if (type == "None") return
        val way = field.toSprinkler()
        run(way)
        // They stay until we place some elsewhere, respawn or leave the game.
        val here = "${field.name} $type ${travel.lives} $way"
        if (sprinklers == here) return
        sprinklers = ""
        val steps = field.sprinklerSteps(type)
        val jump = steps.isNotEmpty()
        var all = placeOne(jump, first = true)
        for (step in steps.dropLast(1)) {
            run(step)
            all = placeOne(jump) && all
        }
        if (jump) run(steps.last())
        if (all) sprinklers = here
    }

    /** The slot darkens even on refusal. Wait for the previous cooldown and message to clear before attributing either to a tap. */
    private fun placeOne(jump: Boolean, first: Boolean = false): Boolean {
        var reacted = false
        val delays = if (jump) listOf(200L, 150L, 250L) else listOf(0L, 0L)
        for (delay in delays) {
            if (!Hud.waitFor(eyes, clock, 4000) { Hud.visible(it) && !Hud.slotUsed(it) && !Hud.refused(it) }) break
            if (jump) input.key("SPACE", true)
            try {
                if (jump) clock.sleep(delay - TAP_MS)
                input.click(Hud.SLOT_X, Hud.SLOT_Y)
            } finally { if (jump) input.key("SPACE", false) }
            reacted = Hud.waitFor(eyes, clock, 1000) { Hud.visible(it) && Hud.slotUsed(it) }
            var outside = false
            // The message can be late at low fps. Only the first one tells that the trip missed; the others can be a step over the edge.
            if (Hud.waitFor(eyes, clock, 1500) { f -> Hud.refused(f).also { if (it) outside = Messages.outsideField(f) } }) {
                if (outside && first) throw Lost("the sprinkler says we are outside the field")
                if (outside || !jump) break
            } else if (reacted) return true
        }
        session.note(if (reacted) "could not place a sprinkler" else "the sprinkler in the first slot did not react")
        return false
    }

    /** One dispenser or booster: two tries, then it waits for its next turn. Starts and ends at the hive. */
    private fun visit(job: Job) {
        if (job in Jobs.BOOST.values) lastBooster = job.title
        for (attempt in 1..2) {
            session.status("traveling to the ${job.title}${if (attempt == 2) " (attempt 2)" else ""}")
            var early = false
            val there = try {
                run(session.script("paths", job.path))
                clock.sleep(300)
                if (job.key != null) {
                    if (!inventory.use(job.key)) throw Lost("no ${job.key} in the inventory")
                    run(job.enter)
                }
                val f = findSign()
                early = f?.let(Signs::cooldown) == true
                f?.let(Signs::prompt) == true
            } catch (e: Lost) { input.releaseAll(); session.status(e.message!!); false }
            if (there) {
                val sure = use()
                session.status(if (sure) "used the ${job.title}" else "pressed E at the ${job.title}, but it shows no waiting time")
                if (job in Jobs.BOOST.values && (TadSync.role(session::setting) == "Lead" || FieldDice.forBlue(session::setting))) announce()
                run(job.after)
            } else session.status(if (early) "the ${job.title} is not ready yet" else "no sign of the ${job.title}")
            val wait = if (there) job.seconds else if (early) job.seconds / 3 else job.retry
            if (there || early || attempt == 2) session.save(job.done, "${session.now() - job.seconds + wait}")
            recover()
            if (there || early) return
        }
        session.status("could not use the ${job.title}")
    }

    /** The picture with a sign on it. A landing can be a step off, even on top of the machine, so it looks around a little. */
    private fun findSign(): Frame? {
        fun look() = eyes.gameFrame(clock).takeIf { (Signs.prompt(it) || Signs.cooldown(it)) && Signs.read(it).isEmpty() }
        look()?.let { return it }
        clock.sleep(300) // the sign can slide in after the landing
        look()?.let { return it }
        for ((key, tiles) in listOf("BackKey" to 2, "FwdKey" to 4, "BackKey" to 2, "LeftKey" to 2, "RightKey" to 4)) {
            run("nm_Walk($tiles, $key)\nSleep 400")
            look()?.let { return it }
        }
        return null
    }

    /** Presses E; true once the sign turns into a waiting time. */
    private fun use(): Boolean {
        repeat(3) {
            press("E")
            clock.sleep(700)
            val f = eyes.clearFrame(clock) ?: return false
            if (Signs.cooldown(f)) return true
            if (!Hud.visible(f) || !Signs.prompt(f) || Signs.read(f).isNotEmpty()) return false
        }
        return false
    }

    private fun gather(field: Field, until: Long?): String {
        val pattern = session.script("patterns", field.pattern)
        val health = Health()
        val end = clock.ms() + ((if (until == null) rest else null) ?: (field.minutes * 60_000).toLong())
        if (until == null) rest = null
        fun goesOn() = if (until == null) clock.ms() < end else session.now() < (session.boost()?.takeIf { it.field == field.name }?.until ?: until) // a glitter moves the end
        fun leave() = called()?.takeIf { it.field != field.name }?.let { throw Called(it.field) }
        val recenter = field.recenter()
        var centred = clock.ms()
        val bag = BagWatch(field.percent)
        var looked = clock.ms()
        // Shift lock needs the keyboard. Without the camera on Classic a walk by touch would be a curve.
        val byTouch = touchWalk() && steady && !field.shiftLock
        ring = null
        missed = false
        dice.arrive()
        val forTokens = tokens.start(recenter != null, byTouch)
        try {
            while (goesOn()) {
                leave()
                // Again for every lap: a key from the trip that arrives late (GOTCHAS) makes the game drop the fingers.
                if (byTouch) tool(false, true)
                tool(true, byTouch)
                try {
                    val planter = gardener.looksFor(field.name)
                    host.watch = watch@{
                        val now = clock.ms()
                        val sample = now - looked >= 1000
                        if (sample) { leave(); looked = now }
                        val f = eyes.freshFrame()?.takeIf(Hud::visible) ?: return@watch
                        if (health.died(f, now)) throw Died()
                        if (planter && Signs.prompt(f)) throw Passing()
                        if (sample && bag.full(f, now) && !host.away) throw Full() // from a token we go back first
                        if (sample && until == null && !host.away) errand()?.let { throw Errand(it) } // a boost is worth more
                        glitter.look(f, field.name)
                        enzymes.look(f, field.name)
                        snowflakes.look(f)
                        hotbar.look(f, field = true)
                        dice.look(f, field.name)
                    }
                    if (forTokens || tokenEyes.collecting) tokens.lap()
                    host.aside = if (forTokens) tokens::aside else if (tokenEyes.collecting) { _ -> null } else null
                    run(pattern, field.patternVars())
                } catch (_: Passing) {
                    host.watch = null
                    host.aside = null
                    host.letGo()
                    tool(false, byTouch)
                    val ours = gardener.passing(field.name)
                    tool(true, byTouch)
                    if (ours) gardener.loot()
                    session.status("gathering in ${field.name}")
                    centred = 0
                } catch (_: Full) {
                    host.letGo()
                    return "the bag is full"
                } catch (e: Errand) {
                    host.letGo()
                    rest = (end - clock.ms()).takeIf { it >= WORTH_IT_MS }
                    return "${e.what} is due"
                } catch (e: Exception) {
                    if (e is Called || e is Died) host.letGo()
                    throw e
                } finally { host.watch = null; host.aside = null }
                if (recenter != null && clock.ms() - centred > CENTRE_MS) { run(recenter); centred = clock.ms() }
                val f = eyes.gameFrame(clock)
                if (bag.full(f, clock.ms())) return "the bag is full"
                if (balloonCalls(until != null)) return "the balloon is due"
            }
        } finally {
            tool(false, byTouch)
            if (tokens.steps > 0) session.note("AI gather: ${tokens.steps} steps aside, ${tokens.found} tokens picked up")
        }
        return if (until != null) "the boost is over" else "gathered ${field.minutes.toInt()} minutes"
    }

    /** Capacity bonuses can disappear for several seconds. Require sustained readings across lap boundaries. */
    private class BagWatch(private val percent: Int) {
        private var last = -1L
        private var fullFrom = -1L
        private var seen = -1.0
        private var changed = 0L

        fun full(f: Frame, now: Long): Boolean {
            val level = Hud.bag(f)
            if (last >= 0 && now - last > 2500) changed += now - last // nobody could look
            // Bees converting in the field can keep the bag hovering. Any real change counts.
            if (kotlin.math.abs(level - seen) > 0.004) { seen = level; changed = now }
            if (now - changed > NO_CHANGE_MS) throw Lost("no pollen for ${NO_CHANGE_MS / 60_000} minutes")
            if (level * 100 < percent - 2) fullFrom = -1
            else if (fullFrom < 0 || now - last > 2500) fullFrom = now
            last = now
            return fullFrom >= 0 && now - fullFrom >= FULL_MS
        }
    }

    private fun tool(on: Boolean, byTouch: Boolean) {
        if (on) input.hold(TOOL_X, TOOL_Y, true)
        if (byTouch) input.stick(if (on) ring() else null)
        if (!on) input.hold(TOOL_X, TOOL_Y, false)
    }

    /** Where the stick is; it appears after the first touch. Null if it does not show up: then the keys walk until the next lap, better than touching a wrong place. */
    private fun ring(): Ring? {
        clock.sleep(500)
        val end = clock.ms() + 1000
        while (true) {
            eyes.freshFrame()?.let(Ring::find)?.let { ring = it; return it }
            if (clock.ms() >= end) break
            clock.sleep(100)
        }
        if (ring == null && !missed) { missed = true; session.note("the on-screen stick did not show up; walking with the keys") }
        return ring
    }

    /** At the hive (nm_convert): press E until the bag is empty, at most five minutes; then the balloon, if it is its turn. */
    private fun convert() {
        if (!travel.atHive()) throw Lost("not at the hive")
        session.status("making honey")
        val balloon = (byTheClock() || called() == null) && balloonIsDue(home = called() == null) // a balloon can take ten minutes; a boost waits only for "Every"
        if (called() == null) gathered = false
        if (!emptied(5 * 60_000) { bag, signs -> glitter.due() != null || bag == 0.0 && (!balloon || Sign.MAKE_HONEY !in signs) }) throw Lost("the bag did not empty in 5 minutes")
        if (!balloon) return
        if (travel.sees(Sign.STOP_MAKING)) session.status("making honey from the balloon")
        // The game goes on converting the balloon in the hive. A big one can take longer than this; the rest waits for the next round.
        // Only "Collect Pollen" says that nothing is left. A sign that cannot be read for a moment once counted too, and the balloon was forgotten.
        var blind = 0
        emptied(10 * 60_000) { _, signs ->
            blind = if (signs.isEmpty()) blind + 1 else 0
            calledAway() || Sign.COLLECT_POLLEN in signs || blind > 8
        }
        if (calledAway()) { gathered = true; return } // the rest comes later
        session.save("LastConvertBalloon", "${session.now()}")
    }

    /** Presses E when the game offers it. True once [done] held for three looks, a second apart; false after [ms]. */
    private fun emptied(ms: Long, done: (Double, Set<Sign>) -> Boolean): Boolean {
        val end = clock.ms() + ms
        var looks = 0
        while (clock.ms() < end) {
            enzymes.use(eyes)
            hotbar.use(eyes)
            val f = eyes.gameFrame(clock)
            val signs = Signs.read(f)
            snowflakes.look(f)
            if (Sign.STOP_MAKING in signs && TadSync.role(session::setting) == "Lead") session.makingHoney()
            looks = if (done(Hud.bag(f), signs)) looks + 1 else 0
            if (looks >= 3) return true
            if (looks == 0 && Sign.MAKE_HONEY in signs) press("E")
            clock.sleep(1000)
        }
        return false
    }

    /** "Every": the balloon has its turn every few minutes, whatever field or boost is on. */
    private fun byTheClock() = session.setting("ConvertBalloon") == "Every"

    /** Leaves the balloon alone: for a boost, or with "Every" only for the glitter that extends one. */
    private fun calledAway() = if (byTheClock()) glitter.due() != null else called() != null

    /** A trip that is due and may interrupt gathering, in words. The main loop makes it once we are home. */
    private fun errand(): String? {
        fun may(name: String) = session.setting(name) == "1"
        return gardener.again() // whatever the switch says: an empty place for a planter costs more than the way
            ?: (if (may(Options.INTERRUPT_PLANTERS)) gardener.due() else null)
            ?: (if (may(Options.INTERRUPT_BOOST)) Jobs.boosterDue(session.now(), lastBooster, session::setting) else null)?.let { "the ${it.title}" }
            ?: (if (may(Options.INTERRUPT_COLLECT)) Jobs.collectDue(session.now(), session::setting) else null)?.let { "the ${it.title}" }
    }

    /** "Every" in the field: time to go home for the balloon. Not at the end of a boost, when the glitter is used and the way back is not worth it. */
    private fun balloonCalls(boosted: Boolean) = byTheClock() && balloonIsDue() && !(boosted && (session.boost()?.let { it.until - session.now() } ?: 0) < BOOST_ENDS)

    /** [home]: we are at the hive anyway and no boost waits. Then a third of the time is enough, or it would be left there until the next way home. */
    private fun balloonIsDue(home: Boolean = false): Boolean {
        val since = session.now() - (session.setting("LastConvertBalloon")?.toLongOrNull() ?: 0)
        return when (session.setting("ConvertBalloon")) {
            "Always" -> true
            "Never" -> false
            "Every" -> since > setting("ConvertMins", 30.0) * if (home) 20 else 60
            else -> gathered || since > 2700 // "Gather": after every field, not after short trips
        }
    }

    private fun recover() {
        session.status("respawning")
        if (!travel.backToHive(host)) throw Lost("not at hive $hive after respawning")
        convert()
    }

    private fun claim() {
        if (!fresh) { // started in the middle of a game: a respawn ends on our hive if we have one
            session.status("looking for our hive")
            if (travel.backToHive(host)) { hive = setting("HiveSlot", 6.0).toInt(); return convert() }
        }
        fresh = false
        session.status("claiming a hive")
        hive = travel.claimHive(host, setting("HiveSlot", 6.0).toInt().coerceIn(1, 6))
        session.save("HiveSlot", "$hive")
        convert()
    }

    private fun rejoin(): Boolean {
        hive = 0
        // The private server comes first every time, so the next join after a stay on a public one goes back to it.
        val fallback = session.setting("PublicFallback") == "1" && !session.setting("ServerLink").isNullOrBlank()
        val tries = if (fallback) JOIN_MS.take(2).map { it to false } + JOIN_MS.take(2).map { it to true } else JOIN_MS.map { it to false }
        for ((patience, public) in tries) {
            session.status(if (public) "the private server did not open; joining a public server" else "joining the game")
            session.join(public)
            val end = clock.ms() + patience
            clock.sleep(5000)
            while (clock.ms() < end) {
                if (inGame()) { clock.sleep(4000); if (inGame()) { fresh = true; joined = true; sprinklers = ""; steady = camera.setClassic(); return true } }
                clock.sleep(1000)
            }
            session.status("the game did not open")
        }
        session.status("waiting 5 minutes before trying to join again")
        clock.sleep(5 * 60_000)
        return false
    }

    /** Something can cover the pollen bar for a moment; leaving the game for that would cost a minute and the hive. */
    private fun stillInGame(): Boolean {
        val end = clock.ms() + PATIENCE_MS
        do {
            val f = eyes.clearFrame(clock)
            if (f != null) {
                if (Hud.visible(f) || Hud.menu(f) || Hud.respawnQuestion(f)) return true
                if (Hud.question(f)) { Hud.answer(input, yes = false); clock.sleep(500) } // stopped while placing a planter
            }
            if (clock.ms() > end) return false
            clock.sleep(250)
        } while (true)
    }

    private fun inGame() = eyes.clearFrame(clock)?.let(Hud::visible) == true
    private fun press(key: String) = input.tap(key, eyes, clock)
    private fun touchWalk() = session.setting("TouchWalk") == "1"
    private fun setting(name: String, default: Double) = session.setting(name)?.toDoubleOrNull() ?: default
    private fun run(source: String, extra: Map<String, Any> = emptyMap()) { if (source.isNotEmpty()) Interpreter(host, vars() + extra).run(Parser.parse(source)) }

    /** FieldName1 to FieldName3 in turn, like Natro's rotation. */
    private fun field(): Field {
        val slots = (1..Options.SLOTS).filter { n -> session.setting("FieldName$n").let { !it.isNullOrBlank() && it != "None" } }.ifEmpty { listOf(1) }
        val n = slots[fieldIndex % slots.size]
        return Field.named(session.setting("FieldName$n") ?: "Sunflower").with { key -> Options.FIELD[key]?.let { session.setting(it + n) } }
    }

    private companion object {
        private const val BOOST_ENDS = 150 // seconds
        const val ROOM = 0.5 // of the bag
        const val TAP_MS = 60L // the game acts when the finger lifts
        const val TOOL_X = 700
        const val TOOL_Y = 400
        const val FULL_MS = 10_000L // off the field the capacity drops, and the bag looks full for some seconds
        const val WORTH_IT_MS = 60_000L // less than this of an interrupted visit is not worth the way back
        const val CENTRE_MS = 90_000L // drift grows slowly; the way to the corner and back takes about five seconds
        const val NO_CHANGE_MS = 180_000L // stuck somewhere off the field
        /** A join takes about 20 s. Roblox sometimes ignores the link and stays on its home screen. */
        val JOIN_MS = listOf(45_000L, 75_000L, 120_000L)
        const val PATIENCE_MS = 8000L
    }
}
