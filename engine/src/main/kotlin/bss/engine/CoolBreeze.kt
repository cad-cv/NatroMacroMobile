// Keeps Cool Breeze up for the whole server with few snowflakes: the chosen accounts take turns, one snowflake every few seconds.
// One timer for all of them, on the phone whose dashboard has the switch (daemon: Breeze.kt). Entry points: CoolBreeze.run (the timer), BreezeTap.use (one account's turn).
package bss.engine

/** What the dashboard shows. [next]: who is next, or null while nobody can; [troubles]: why an account does not take part right now. */
class BreezeState(val on: Boolean, val every: Int, val clones: List<Int>, val next: Int?, val leftMs: Long, val troubles: Map<Int, String>, val stopped: String)

/**
 * Accounts go by their number on this dashboard; number 1 is the main one and never takes part.
 * @param known all accounts on this dashboard
 * @param ask null if the account could use a snowflake now, else why not
 * @param use one turn, see [BreezeTap.use]; an exception means that nobody knows if it was used
 */
class CoolBreeze(private val clock: Clock, private val setting: (String) -> String?, private val save: (String, String) -> Unit, private val known: () -> Collection<Int>,
                 private val ask: (Int) -> String?, private val use: (Int) -> String, private val note: (String) -> Unit) {
    private var at = clock.ms() // the next turn; always a whole number of intervals after the one before, so nothing adds up
    private var tapped = Long.MIN_VALUE / 2 // the turn of the last snowflake
    private var last = 0 // who used it
    private var planned: Int? = null
    private var stopped = ""
    private val troubles = HashMap<Int, String>()
    private val misses = HashMap<Int, Int>() // in a row

    private val on get() = setting(ON) == "1"
    private val every get() = setting(EVERY)?.toIntOrNull()?.takeIf { it in LIMITS } ?: SECONDS
    private val clones get() = (setting(CLONES) ?: "2,3").split(',').mapNotNull { it.toIntOrNull() }.filter { it != MAIN }.distinct().sorted()
    private fun out(id: Int) = (misses[id] ?: 0) >= TRIES
    /** Who could be next: after the last one, then around. */
    private fun line() = clones.filterNot(::out).let { l -> l.filter { it > last } + l.filter { it <= last } }

    @Synchronized fun switch(yes: Boolean) {
        if (yes == on) return
        if (yes) {
            require(clones.isNotEmpty()) { "choose at least one clone for Cool Breeze" }
            misses.clear(); troubles.clear(); stopped = ""; last = 0; planned = null
            at = maxOf(clock.ms(), tapped + every * 1000) // off and on again must not cost extra snowflakes
        }
        save(ON, if (yes) "1" else "0")
        note(if (yes) "on: clones ${clones.joinToString()} in turn, every $every s" else "off")
    }

    @Synchronized fun interval(seconds: String) {
        val n = seconds.toIntOrNull()
        require(n != null && n in LIMITS) { "Seconds between snowflakes: a whole number from ${LIMITS.first} to ${LIMITS.last}" }
        save(EVERY, "$n")
        at = maxOf(clock.ms(), tapped + n * 1000)
    }

    @Synchronized fun choose(list: String) {
        val ids = list.split(',').map { requireNotNull(it.toIntOrNull()) { "clones must be numbers with commas, such as 2,3" } }
        require(MAIN !in ids) { "clone $MAIN is the main account and never uses snowflakes for Cool Breeze" }
        for (id in ids) require(id in known()) { "there is no clone $id" }
        save(CLONES, ids.distinct().sorted().joinToString(","))
        for (gone in misses.keys + troubles.keys - ids.toSet()) { misses.remove(gone); troubles.remove(gone) }
        if (planned !in ids) planned = null
    }

    @Synchronized fun state() = BreezeState(on, every, clones, if (on) planned ?: line().firstOrNull { it !in troubles } else null, (at - clock.ms()).coerceAtLeast(0),
        clones.filter { it in troubles || out(it) }.associateWith { if (out(it)) OUT else troubles.getValue(it) }, stopped)

    /** Until interrupted. */
    fun run() { while (true) if (on) turn() else clock.sleep(200) }

    /** Waits for the next turn and takes it. Returns early if the user changes something meanwhile. */
    private fun turn() {
        val due = synchronized(this) { at }
        // Asking an account that is gone takes seconds, so that happens before its turn: then the other one is still on time.
        if (!wait(due, AHEAD_MS)) return
        var chosen = synchronized(this) { line() }.firstOrNull(::ready)
        synchronized(this) { planned = chosen }
        if (!wait(due, 0)) return synchronized(this) { planned = null }
        val asked = HashSet<Int>()
        while (chosen != null) {
            asked += chosen
            if (take(chosen, due)) break
            chosen = synchronized(this) { line() }.firstOrNull { it !in asked && ready(it) }
            if (!synchronized(this) { on && (chosen == null || chosen in clones) }) break
        }
        synchronized(this) {
            planned = null
            if (at == due) at = due + every * 1000L * maxOf(1, 1 + (clock.ms() - due) / (every * 1000L)) // skips turns that are over, never makes up for them
            if (on && clones.all(::out)) { switch(false); stopped = "every chosen clone is out of snowflakes"; note("stopped: $stopped") }
        }
    }

    /** False if the turn at [due] does not count any more. */
    private fun wait(due: Long, before: Long): Boolean {
        while (true) {
            if (synchronized(this) { !on || at != due }) return false
            val left = due - before - clock.ms()
            if (left <= 0) return true
            clock.sleep(minOf(left, 100))
        }
    }

    private fun ready(id: Int): Boolean {
        val no = try { ask(id) } catch (e: Exception) { if (e is InterruptedException) throw e; e.message ?: "$e" }
        trouble(id, no)
        return no == null
    }

    /** True if this turn is over; false only if certainly no snowflake was used, so somebody else may. */
    private fun take(id: Int, due: Long): Boolean {
        if (synchronized(this) { id !in clones }) return false
        val said = try { use(id) } catch (e: Exception) { if (e is InterruptedException) throw e; trouble(id, e.message ?: "$e"); null }
        synchronized(this) {
            if (said == BreezeTap.USED) misses.remove(id)
            if (said == BreezeTap.MISSED || said == BreezeTap.DARK) { misses.merge(id, 1, Int::plus); if (out(id)) note("clone $id is out of snowflakes: its slot did not react $TRIES times in a row") }
            if (said == null || said == BreezeTap.USED || said == BreezeTap.MISSED) { last = id; tapped = due; return true }
        }
        if (said != BreezeTap.DARK) trouble(id, said)
        return false
    }

    @Synchronized private fun trouble(id: Int, text: String?) {
        val before = if (text == null) troubles.remove(id) else troubles.put(id, text)
        if (before != text) note("clone $id ${if (text == null) "takes part again" else "cannot use a snowflake: $text"}")
    }

    companion object {
        const val ON = "BreezeOn"
        const val EVERY = "BreezeSecs"
        const val CLONES = "BreezeClones"
        const val OUT = "out of snowflakes"
        const val MAIN = 1
        const val SECONDS = 9
        val LIMITS = 5..60 // an account on another phone that does not answer costs a few seconds
        private const val AHEAD_MS = 3000L
        private const val TRIES = 3 // one look can miss the slot's dark second
    }
}

/** One account's side: taps the slot with the snowflakes (CoolBreezeSlot) and looks if it reacts. Runs beside the macro, which goes on walking, making honey or traveling. */
class BreezeTap(private val clock: Clock, private val input: Input, private val eyes: Eyes, private val setting: (String) -> String?) {
    private fun slot() = setting("CoolBreezeSlot")?.toIntOrNull()

    /** Why it cannot use a snowflake now, or null. */
    fun trouble(): String? = when {
        // On another phone's dashboard the main account can have another number, so it also says no by itself.
        TadSync.role(setting) == "Lead" -> "it is the leading account"
        slot() == null -> "no hotbar slot chosen in its settings"
        eyes.freshFrame(Hud.BAR_ROWS)?.let(Hud::visible) != true -> "the game is not on screen" // also while a menu or a message hides the bar
        eyes.freshFrame(QUESTION)?.let(Hud::question) != false -> "the game is asking something"
        else -> null
    }

    /** [USED], [MISSED] (tapped, but nothing happened), [DARK] (not tapped: the slot never gets ready) or why it did not tap. */
    @Synchronized fun use(): String {
        trouble()?.let { return it }
        val slot = slot()!!
        fun look() = eyes.freshFrame(SLOTS)
        var end = clock.ms() + DARK_MS
        var f = look()
        while (f == null || Hud.slotUsed(f, slot)) {
            if (clock.ms() >= end) return if (f == null) "the game stands still" else DARK
            clock.sleep(LOOK_MS)
            f = look()
        }
        val red = Hud.refused(f) // about something else, so it will tell us nothing
        trouble()?.let { return it }
        input.click(Hud.slotX(slot), Hud.SLOT_Y)
        end = clock.ms() + ANSWER_MS
        var dark = false
        while (clock.ms() < end) {
            look()?.let {
                if (!red && Hud.refused(it)) return MISSED // the slot goes dark for that too
                if (!dark && Hud.slotUsed(it, slot)) { dark = true; end = clock.ms() + REFUSED_MS }
            }
            clock.sleep(LOOK_MS)
        }
        return if (dark) USED else MISSED
    }

    companion object {
        const val USED = "used"
        const val MISSED = "missed"
        const val DARK = "dark"
        private val QUESTION = 310..341
        private val SLOTS = 430..519 // the hotbar and the red messages
        private const val LOOK_MS = 100L
        private const val DARK_MS = 1500L
        private const val ANSWER_MS = 1500L
        private const val REFUSED_MS = 700L
    }
}
