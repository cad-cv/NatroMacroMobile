// Planter trips: place, wait, harvest. Manual cycles (Natro's mp_Planter, mp_PlantPlanter, mp_HarvestPlanter) or automatic by
// nectar (ba_planter, rules in Nectar.kt). Gardener.work does one trip when one is due.
package bss.engine

/** [run] plays AHK text, [findSign] looks for an action sign nearby, [home] respawns and empties the bag. */
class Gardener(private val clock: Clock, private val input: Input, private val eyes: Eyes, private val session: Session,
               private val inventory: Inventory, private val run: (String) -> Unit, private val findSign: () -> Frame?, private val home: () -> Unit) {
    private val later = HashMap<Int, Long>() // slot: not before this time, whatever went wrong
    private val fails = HashMap<Int, Int>() // slot: failed trips in a row
    private var forgave = 0L
    private val skipped = mutableMapOf<String, Int>()
    private val missing = HashMap<String, Long>()

    /** A field where someone has a planter already. */
    private val taken = HashMap<String, Long>()
    /** The field we gathered in last; it gives its nectar by itself. */
    var here: String? = null

    /** One trip from the hive and back, if one is due. */
    fun work(): Boolean {
        val automatic = session.setting("PlanterMode") == "2"
        if (!automatic && session.setting("PlanterMode") != "1") return false
        dueSlot()?.let { n -> return trip(n) { harvest(n, planter(n)!!, field(n)) } }
        for (n in 1..Planters.SLOTS) if (planter(n) == null && ready(n)) {
            if (automatic) {
                val levels = levels()
                val interval = when {
                    on("AutomaticHarvestInterval") -> 0L
                    on("HarvestFullGrown") -> null
                    else -> Math.round((session.setting("HarvestInterval")?.toDoubleOrNull() ?: 2.0) * 3600).coerceAtLeast(1)
                }
                var plan = automaticPlan()
                fun next() = plan.schedule(levels, growing(), { session.setting("Last${it}Field") }, interval, skipped).firstOrNull()
                // Never sit there without any planter because of what went wrong before: forget it and try them all again.
                val next = next() ?: if (growing().isEmpty() && missing.size + taken.size > 0 && session.now() - forgave >= MISSED) {
                    forgave = session.now(); missing.clear(); taken.clear(); plan = automaticPlan()
                    next()
                } else null
                if (next == null) { fails.keys.removeAll { planter(it) == null }; return false }
                session.status("nectar " + plan.order.joinToString { (name, _) -> "$name ${(levels[name] ?: 0.0).toInt()}%" })
                // Replan after every trip so missing items and occupied fields are excluded immediately.
                return trip(n) { plant(n, next.field, next.planter, next.seconds, interval == null) }
            }
            val (field, choice) = choose(n) ?: run { fails.remove(n); null } ?: continue
            val full = cycle(n, "AutoFull") != "Timed"
            val hours = if (full) Planters.grow(field, choice).hours else Planters.HOURS[session.setting("MHarvestInterval") ?: "2 hours"] ?: 2.0
            return trip(n) { plant(n, field, choice, Math.round(hours * 3600), full) }
        }
        return false
    }

    private fun dueSlot() = (1..Planters.SLOTS).firstOrNull { planter(it) != null && session.now() >= time(it) && ready(it) }

    /** What [work] would harvest now, in words, or null. */
    fun due(): String? = if (session.setting("PlanterMode") !in listOf("1", "2")) null else dueSlot()?.let { "the ${Planters.title(planter(it)!!)} in ${field(it)}" }

    /** The same for another try after a failed trip. */
    fun again(): String? = if (session.setting("PlanterMode") !in listOf("1", "2")) null
        else (1..Planters.SLOTS).firstOrNull { it in fails && ready(it) && (planter(it) == null || session.now() >= time(it)) }?.let { "another try with a planter" }

    private var passedAt = 0L
    /** The slot whose planter is due in [field]. A planter placed after some drift can stand where only the gathering pattern comes by. */
    private fun dueIn(field: String) = (1..Planters.SLOTS).firstOrNull { planter(it) != null && field(it) == field && session.now() >= time(it) }

    fun looksFor(field: String) = session.now() - passedAt > PASS_AGAIN && dueIn(field) != null

    /** Harvests the planter whose sign was just seen while gathering in [field]; true if it is ours now. */
    fun passing(field: String): Boolean {
        passedAt = session.now()
        val n = dueIn(field) ?: return false
        try { return findSign()?.let(Signs::prompt) == true && reap(n, planter(n)!!, field) } catch (e: Lost) { session.status("${e.message}") }
        return false
    }

    private fun trip(n: Int, act: () -> Unit): Boolean {
        later[n] = session.now() + RETRY
        try { act() } catch (e: Lost) {
            input.releaseAll()
            val wait = failed(n)
            session.status("${e.message}; trying this planter again ${if (wait == 0L) "at once" else "in ${wait / 60} minutes"}")
        }
        inventory.close()
        home()
        return true
    }

    /** Planters matter more than a few minutes of gathering: twice more at once, then every few minutes for as long as it takes. */
    private fun failed(n: Int): Long {
        val times = (fails[n] ?: 0) + 1
        fails[n] = times
        return WAITS[minOf(times, WAITS.size) - 1].also { later[n] = session.now() + it }
    }

    private fun worked(n: Int) { later.remove(n); fails.remove(n) }

    private fun ready(n: Int) = (later[n] ?: 0) <= session.now()

    /** Icons move for a moment when their number changes, so the middle one of three looks counts. */
    private fun levels(): Map<String, Double> {
        val looks = List(3) { i -> if (i > 0) clock.sleep(400); Nectar.read(eyes.gameFrame(clock)) }
        return looks[0].keys.associateWith { name -> looks.map { it.getValue(name) }.sorted()[1] }
    }

    private fun growing() = (1..Planters.SLOTS).mapNotNull { n ->
        planter(n)?.let {
            val grow = Planters.grow(field(n), it)
            val gain = session.setting("PlanterEstPercent$n")?.toDoubleOrNull() ?: grow.yieldPercent(grow.seconds)
            Growing(it, field(n), gain, time(n) - session.now())
        }
    }

    private fun automaticPlan(): NectarPlan {
        val now = session.now()
        val preset = Nectar.PRESETS.getValue(session.setting("nPreset") ?: "Blue")
        fun chosen(name: String, default: Boolean) = session.setting(name)?.let { it == "1" } ?: default
        return NectarPlan(NectarPlan.order(session::setting),
            Planters.CHOICES.filter { chosen(Planters.key(it) + "PlanterCheck", Planters.key(it) in Nectar.PLANTERS) && (missing[it] ?: 0) <= now }.toSet(),
            Field.all.keys.filter { chosen(it.replace(" ", "") + "FieldCheck", it.replace(" ", "") in preset.fields) && (taken[it] ?: 0) <= now }.toSet(),
            session.setting("MaxAllowedPlanters")?.toIntOrNull() ?: Planters.SLOTS)
    }

    /** Field and planter of the slot's next cycle. No field and no planter can be used twice at once. */
    private fun choose(n: Int): Pair<String, String>? {
        val from = (session.setting("PlanterManualCycle$n")?.toIntOrNull() ?: 1).coerceIn(1, cycles(n))
        val used = (1..Planters.SLOTS).filter { planter(it) != null }
        for (i in 0 until cycles(n)) {
            val c = (from - 1 + i) % cycles(n) + 1
            val field = set("MSlot${n}Cycle${c}Field") ?: continue
            val planter = set("MSlot${n}Cycle${c}Planter") ?: continue
            if (used.any { field(it) == field || planter(it) == planter } || (missing[planter] ?: 0) > session.now()) continue
            session.save("PlanterManualCycle$n", "$c")
            return field to planter
        }
        return null
    }

    private fun plant(n: Int, field: String, planter: String, seconds: Long, full: Boolean) {
        val automatic = session.setting("PlanterMode") == "2"
        session.status("traveling to $field to place the ${Planters.title(planter)}")
        // A landing that keeps going wrong there may work in another field.
        if (automatic && (fails[n] ?: 0) >= 2) taken[field] = session.now() + BLOCKED
        run(path(field))
        clock.sleep(500)
        val landing = eyes.gameFrame(clock)
        if (Signs.read(landing).isNotEmpty()) throw Lost("missed the planter spot in $field")
        if (Signs.prompt(landing)) {
            if (freed(field)) return worked(n)
            if (automatic) { taken[field] = session.now() + BLOCKED; later.remove(n) } else later[n] = session.now() + MISSED
            return session.status("there is already a planter in $field")
        }
        val title = Planters.title(planter)
        when (inventory.take(title)) {
            Inventory.Take.IGNORED -> throw Lost("the game did not ask to place the $title")
            Inventory.Take.MISSING -> {
                // One we have had is still ours: the search missed it.
                missing[planter] = session.now() + if (session.setting(OWNED + Planters.key(planter)) == "1") MISSED else if (automatic) 6 * MISSING else MISSING
                later.remove(n)
                return session.status("the $title is missing in the inventory")
            }
            Inventory.Take.ASKED -> Unit
        }
        val now = session.now()
        val grow = Planters.grow(field, planter)
        val due = when {
            full -> now + seconds
            !automatic -> together(now + seconds)
            on("AutomaticHarvestInterval") -> now + seconds
            else -> (1..Planters.SLOTS).filter { planter(it) != null }.map(::time)
                .filter { it > now }.minOrNull()?.coerceAtMost(now + seconds) ?: now + seconds
        }
        val time = (due - now) / 3600.0
        // Saved before the tap: a stop right after it must not lose the planter.
        session.save("PlanterHarvestFull$n", if (full) "Full" else "Timed")
        session.save("PlanterHarvestTime$n", "$due")
        session.save("PlanterDuration$n", "${due - now}")
        session.save("PlanterEstPercent$n", grow.yieldPercent(minOf(grow.seconds, due - now)).toString())
        session.save("PlanterField$n", field)
        session.save("PlanterName$n", planter)
        if (!answer(yes = true)) { clear(n); throw Lost("the question about the $title stayed open") }
        var outside = false
        // The red message can be about something else, so the sign of the new planter decides; it takes about ten seconds.
        if (Hud.waitFor(eyes, clock, 2000) { f -> Hud.refused(f).also { if (it) outside = Messages.outsideField(f) } } &&
            (outside || !Hud.waitFor(eyes, clock, 12_000, Signs::prompt))) {
            clear(n)
            if (outside) throw Lost("missed $field with the $title")
            if (automatic) taken[field] = session.now() + BLOCKED
            failed(n)
            // One more try at once, then not too often: with three planters in the ground none would work.
            val wait = if (fails.getValue(n) < 2) 0 else MISSED
            for (slot in 1..Planters.SLOTS) if (slot == n || automatic && planter(slot) == null) later[slot] = session.now() + wait
            return session.status("the game did not accept the $title in $field; are 3 planters placed already?")
        }
        if (planter != "Paper" && planter != "Ticket") session.save(OWNED + Planters.key(planter), "1")
        if (automatic) {
            skipped.keys.toList().forEach { name ->
                if (name == Nectar.of(field)) skipped.remove(name) else skipped[name] = skipped.getValue(name) + 1
            }
            if (!full) synchronize(n, due)
        }
        session.save("Last${Nectar.of(field)}Field", field)
        worked(n)
        session.status("placed the $title in $field, harvest in ${"%.1f".format(java.util.Locale.ROOT, time)} hours")
    }

    /** At the sign of a planter that no slot knows: harvests it if it is ours and fully grown, because it takes one of our three places.
        One that still grows may have been placed by hand, so it stays. */
    private fun freed(field: String): Boolean {
        input.tap("E", eyes, clock)
        when (afterE()) {
            After.NOTHING -> return false
            After.QUESTION -> { if (!answer(yes = false)) throw Lost("the question about a planter in $field stayed open"); return false }
            After.GONE -> session.status("harvested a forgotten planter in $field")
        }
        missing.clear() // it is back in the inventory, whichever it was
        loot()
        return true
    }

    private fun synchronize(placed: Int, due: Long) {
        for (slot in 1..Planters.SLOTS) {
            val choice = planter(slot) ?: continue
            val reduction = time(slot) - due
            if (slot == placed || reduction !in 1L..599L || session.setting("PlanterHarvestFull$slot") == "Full") continue
            val grow = Planters.grow(field(slot), choice)
            val estimate = session.setting("PlanterEstPercent$slot")?.toDoubleOrNull() ?: grow.yieldPercent(grow.seconds)
            session.setting("PlanterDuration$slot")?.toLongOrNull()?.let {
                session.save("PlanterDuration$slot", (it - reduction).coerceAtLeast(1).toString())
            }
            session.save("PlanterHarvestTime$slot", "$due")
            session.save("PlanterEstPercent$slot", (estimate - grow.yieldPercent(reduction)).coerceAtLeast(0.0).toString())
        }
    }

    /** Timed planters that are due within 10 minutes of each other are harvested together. */
    private fun together(time: Long): Long = (1..Planters.SLOTS).filter { planter(it) != null }
        .map(::time).filter { it in time - 599 until time }.minOrNull() ?: time

    private fun harvest(n: Int, planter: String, field: String) {
        val title = Planters.title(planter)
        session.status("traveling to $field to harvest the $title")
        run(path(field))
        clock.sleep(500)
        if (findSign()?.let(Signs::prompt) != true) {
            if (inventory.find(title) == null) {
                throw Lost("no sign of the $title in $field")
            }
            clear(n)
            worked(n)
            return session.status("the $title is in the inventory, not in $field")
        }
        if (reap(n, planter, field)) loot()
    }

    fun loot() { if (session.setting("MGatherPlanterLoot") != "0") run(LOOT) }

    /** At the sign: harvests, or answers No if a full planter is wanted and it still grows. */
    private fun reap(n: Int, planter: String, field: String): Boolean {
        val title = Planters.title(planter)
        repeat(3) {
            input.tap("E", eyes, clock)
            when (afterE()) {
                After.NOTHING -> return@repeat
                After.QUESTION -> if (session.setting("PlanterHarvestFull$n") != "Timed") {
                    if (!answer(yes = false)) throw Lost("the question about the $title stayed open")
                    val wait = maxOf(600, (Planters.grow(field, planter).hours * 360).toLong()) // a tenth of its time
                    session.save("PlanterHarvestTime$n", "${session.now() + wait}")
                    worked(n)
                    session.status("the $title is still growing; coming back in ${wait / 60} minutes")
                    return false
                } else if (!answer(yes = true)) throw Lost("the question about the $title stayed open")
                After.GONE -> if (planter != "Paper" && planter != "Ticket") {
                    try {
                        if (inventory.find(title) == null) throw Lost("could not confirm the return of the $title")
                    } finally {
                        inventory.close()
                    }
                }
            }
            clear(n)
            worked(n)
            missing.remove(planter)
            if (planter != "Paper" && planter != "Ticket") session.save(OWNED + Planters.key(planter), "1")
            session.save("PlanterManualCycle$n", "${(session.setting("PlanterManualCycle$n")?.toIntOrNull() ?: 1) % cycles(n) + 1}")
            session.status("harvested the $title in $field")
            return true
        }
        throw Lost("the $title did not react")
    }

    private enum class After { QUESTION, GONE, NOTHING }

    /** The sign also goes dark when the question opens, so "gone" must last a moment. */
    private fun afterE(): After {
        val end = clock.ms() + 3000
        var goneFrom = -1L
        while (clock.ms() < end) {
            val f = eyes.clearFrame(clock) ?: throw Lost("the game is not on screen")
            if (Hud.question(f)) return After.QUESTION
            if (Signs.prompt(f) || !Hud.visible(f)) goneFrom = -1 else if (goneFrom < 0) goneFrom = clock.ms() else if (clock.ms() - goneFrom > 1200) return After.GONE
            clock.sleep(100)
        }
        return After.NOTHING
    }

    private fun answer(yes: Boolean): Boolean {
        // A lost frame is not an answer. Never tap through to the screen under a closing dialog.
        clock.sleep(250)
        var f = eyes.clearFrame(clock) ?: throw Lost("could not see the planter question")
        if (!Hud.question(f)) throw Lost("the planter question disappeared before the tap")
        repeat(4) {
            Hud.answer(input, yes)
            clock.sleep(650)
            f = eyes.clearFrame(clock) ?: throw Lost("could not confirm the planter answer")
            if (!Hud.question(f)) {
                if (!Hud.visible(f)) eyes.gameFrame(clock)
                return true
            }
        }
        return false
    }

    private fun clear(n: Int) { session.save("PlanterName$n", "None"); session.save("PlanterField$n", "None"); session.save("PlanterEstPercent$n", ""); session.save("PlanterDuration$n", "") }
    private fun on(name: String) = session.setting(name) == "1"
    private fun time(n: Int) = session.setting("PlanterHarvestTime$n")?.toLongOrNull() ?: 0
    private fun cycles(n: Int) = (session.setting("MSlot${n}MaxCycle")?.toIntOrNull() ?: 1).coerceIn(1, 9)
    private fun cycle(n: Int, name: String) = session.setting("MSlot${n}Cycle${session.setting("PlanterManualCycle$n") ?: "1"}$name")
    private fun set(name: String) = session.setting(name)?.takeIf { it.isNotBlank() && it != "None" }
    private fun planter(n: Int) = set("PlanterName$n")
    private fun field(n: Int) = set("PlanterField$n") ?: ""
    private fun path(field: String) = session.script("paths", "gtp-${field.replace(" ", "").lowercase()}")

    private companion object {
        const val RETRY = 120L
        val WAITS = listOf(0L, 0L, 120L, 300L) // seconds after the first, second, ... failure in a row
        const val MISSED = 600L
        const val OWNED = "PlanterOwned" // set for a planter that we have placed or harvested
        const val PASS_AGAIN = 120L
        const val BLOCKED = 1800L
        const val MISSING = 3600L
        /** nm_Move(1500 ms at speed 18, back and right), then nm_loot(9, 5, "left"). */
        val LOOT = "Sleep 1000\nnm_Walk(6.75, BackKey, RightKey)\nloop 5 {\n" +
            listOf("9, FwdKey", "1.5, LeftKey", "9, BackKey", "1.5, LeftKey").joinToString("") { "nm_Walk($it)\n" } + "}"
    }
}
