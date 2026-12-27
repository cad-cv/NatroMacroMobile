// Planter trips: place, wait, harvest. Manual cycles (Natro's mp_Planter, mp_PlantPlanter, mp_HarvestPlanter) or automatic by
// nectar (ba_planter, rules in Nectar.kt). Gardener.work does one trip when one is due.
package bss.engine

/** [run] plays AHK text, [findSign] looks for an action sign nearby, [home] respawns and empties the bag. */
class Gardener(private val clock: Clock, private val input: Input, private val eyes: Eyes, private val session: Session,
               private val inventory: Inventory, private val run: (String) -> Unit, private val findSign: () -> Frame?, private val home: () -> Unit) {
    private val later = HashMap<Int, Long>() // slot: not before this time, whatever went wrong
    private val missing = HashMap<String, Long>()

    /** A field where someone has a planter already. */
    private val taken = HashMap<String, Long>()
    /** The field we gathered in last; it gives its nectar by itself. */
    var here: String? = null

    /** One trip from the hive and back, if one is due. */
    fun work(): Boolean {
        val automatic = session.setting("PlanterMode") == "2"
        if (!automatic && session.setting("PlanterMode") != "1") return false
        val levels = if (automatic) levels() else emptyMap()
        if (automatic && on("AutomaticHarvestInterval")) harvestBeforeItRunsOver(levels)
        for (n in 1..Planters.SLOTS) if (planter(n) != null && session.now() >= time(n) && ready(n)) return trip(n) { harvest(n, planter(n)!!, field(n)) }
        for (n in 1..Planters.SLOTS) if (planter(n) == null && ready(n)) {
            if (automatic) {
                val plan = automaticPlan()
                val next = plan.next(levels, growing(), { session.setting("Last${it}Field") }, here) ?: return false
                session.status("nectar " + plan.order.joinToString { (name, _) -> "$name ${(levels[name] ?: 0.0).toInt()}%" })
                return trip(n) { plant(n, next.field, next.planters) { choice -> automaticHours(plan, next, choice, levels) } }
            }
            val next = choose(n) ?: continue
            return trip(n) { plant(n, next.first, listOf(next.second)) { choice ->
                if (cycle(n, "AutoFull") != "Timed") Planters.grow(next.first, choice).hours else Planters.HOURS[session.setting("MHarvestInterval") ?: "2 hours"] ?: 2.0 } }
        }
        return false
    }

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
            session.status("${e.message}; trying this planter again in ${(later.getValue(n) - session.now() + 30) / 60} minutes")
        }
        inventory.close()
        home()
        return true
    }

    private fun ready(n: Int) = (later[n] ?: 0) <= session.now()

    /** Icons move for a moment when their number changes, so the middle one of three looks counts. */
    private fun levels(): Map<String, Double> {
        val looks = List(3) { i -> if (i > 0) clock.sleep(400); Nectar.read(eyes.clearFrame(clock) ?: throw Lost("the game is not on screen")) }
        return looks[0].keys.associateWith { name -> looks.map { it.getValue(name) }.sorted()[1] }
    }

    private fun growing() = (1..Planters.SLOTS).mapNotNull { n -> planter(n)?.let { Growing(it, field(n), session.setting("PlanterEstPercent$n")?.toDoubleOrNull()
        ?: Planters.grow(field(n), it).let { g -> NectarPlan.percent(g.hours, g.nectar) }) } }

    private fun automaticPlan(): NectarPlan {
        val now = session.now()
        val preset = Nectar.PRESETS.getValue(session.setting("nPreset") ?: "Blue")
        fun chosen(name: String, default: Boolean) = session.setting(name)?.let { it == "1" } ?: default
        return NectarPlan(NectarPlan.order(session::setting),
            Planters.CHOICES.filter { chosen(Planters.key(it) + "PlanterCheck", Planters.key(it) in Nectar.PLANTERS) && (missing[it] ?: 0) <= now }.toSet(),
            Field.all.keys.filter { chosen(it.replace(" ", "") + "FieldCheck", it.replace(" ", "") in preset.fields) && (taken[it] ?: 0) <= now }.toSet(),
            session.setting("MaxAllowedPlanters")?.toIntOrNull() ?: Planters.SLOTS)
    }

    private fun automaticHours(plan: NectarPlan, next: Planting, planter: String, levels: Map<String, Double>): Double {
        val grow = Planters.grow(next.field, planter)
        val total = (levels[next.nectar] ?: 0.0) + growing().filter { it.nectar == next.nectar }.sumOf { it.percent }
        return when {
            on("AutomaticHarvestInterval") -> plan.automaticHours(next.nectar, grow, total)
            on("HarvestFullGrown") -> grow.hours
            else -> minOf(grow.hours, session.setting("HarvestInterval")?.toDoubleOrNull() ?: 2.0)
        }
    }

    private fun harvestBeforeItRunsOver(levels: Map<String, Double>) {
        val growing = growing()
        for (n in 1..Planters.SLOTS) if (planter(n) != null && time(n) > session.now()) {
            val nectar = Nectar.of(field(n))
            if (NectarPlan.overfull(levels[nectar] ?: 0.0, growing.filter { it.nectar == nectar }.sumOf { it.percent })) {
                session.status("$nectar is nearly full")
                session.save("PlanterHarvestFull$n", "Timed")
                session.save("PlanterHarvestTime$n", "${session.now()}")
            }
        }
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

    /** Places the first of [planters] that we have. */
    private fun plant(n: Int, field: String, planters: List<String>, hours: (String) -> Double) {
        val automatic = session.setting("PlanterMode") == "2"
        session.status("traveling to $field to place the ${Planters.title(planters[0])}")
        run(path(field))
        clock.sleep(500)
        if (eyes.clearFrame(clock)?.let(Signs::prompt) == true) {
            if (automatic) { taken[field] = session.now() + BLOCKED; later.remove(n) } else later[n] = session.now() + BLOCKED
            return session.status("there is already a planter in $field")
        }
        val planter = planters.firstOrNull { choice ->
            val title = Planters.title(choice)
            // One look through the whole inventory tells about all of them.
            val take = if (choice != planters[0] && title !in inventory.seen) Inventory.Take.MISSING else inventory.take(title)
            if (take == Inventory.Take.IGNORED) throw Lost("the game did not ask to place the $title")
            if (take == Inventory.Take.MISSING) {
                missing[choice] = session.now() + if (automatic) 6 * MISSING else MISSING
                session.status("the $title is missing in the inventory")
            }
            take == Inventory.Take.ASKED
        } ?: run { later.remove(n); return }
        val title = Planters.title(planter)
        val time = hours(planter)
        val full = if (automatic) on("HarvestFullGrown") && !on("AutomaticHarvestInterval") else cycle(n, "AutoFull") != "Timed"
        // Saved before the tap: a stop right after it must not lose the planter.
        session.save("PlanterHarvestFull$n", if (full) "Full" else "Timed")
        session.save("PlanterHarvestTime$n", "${together(session.now() + (time * 3600).toLong(), full)}")
        session.save("PlanterEstPercent$n", "%.1f".format(java.util.Locale.ROOT, NectarPlan.percent(time, Planters.grow(field, planter).nectar)))
        session.save("PlanterField$n", field)
        session.save("PlanterName$n", planter)
        if (!answer(yes = true)) { clear(n); throw Lost("the question about the $title stayed open") }
        if (Hud.waitFor(eyes, clock, 2000, Hud::refused)) {
            clear(n)
            for (slot in 1..Planters.SLOTS) if (slot == n || automatic && planter(slot) == null) later[slot] = session.now() + BLOCKED
            return session.status("the game did not accept the $title in $field; are 3 planters placed already?")
        }
        session.save("Last${Nectar.of(field)}Field", field)
        later.remove(n)
        session.status("placed the $title in $field, harvest in ${"%.1f".format(java.util.Locale.ROOT, time)} hours")
    }

    /** Timed planters that are due within 10 minutes of each other are harvested together. */
    private fun together(time: Long, full: Boolean): Long = if (full) time else (1..Planters.SLOTS).filter { planter(it) != null }
        .map(::time).filter { it in time - 599 until time }.minOrNull() ?: time

    private fun harvest(n: Int, planter: String, field: String) {
        val title = Planters.title(planter)
        session.status("traveling to $field to harvest the $title")
        run(path(field))
        clock.sleep(500)
        if (findSign()?.let(Signs::prompt) != true) {
            if (inventory.find(title) == null) {
                if (field == here) later[n] = session.now() + BLOCKED // we may come by it while gathering there
                throw Lost("no sign of the $title in $field")
            }
            clear(n)
            later.remove(n)
            return session.status("the $title is in the inventory, not in $field")
        }
        if (reap(n, planter, field)) loot()
    }

    fun loot() { if (session.setting("MGatherPlanterLoot") != "0") run(LOOT) }

    /** At the sign: harvests, or answers No if a full planter is wanted and it still grows. */
    private fun reap(n: Int, planter: String, field: String): Boolean {
        val title = Planters.title(planter)
        repeat(3) {
            input.key("E", true); clock.sleep(100); input.key("E", false)
            when (afterE()) {
                After.NOTHING -> return@repeat
                After.QUESTION -> if (session.setting("PlanterHarvestFull$n") != "Timed") {
                    answer(yes = false)
                    val wait = maxOf(600, (Planters.grow(field, planter).hours * 360).toLong()) // a tenth of its time
                    session.save("PlanterHarvestTime$n", "${session.now() + wait}")
                    later.remove(n)
                    session.status("the $title is still growing; coming back in ${wait / 60} minutes")
                    return false
                } else if (!answer(yes = true)) throw Lost("the question about the $title stayed open")
                After.GONE -> Unit
            }
            clear(n)
            later.remove(n)
            missing.remove(planter)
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
        repeat(4) {
            clock.sleep(250)
            Hud.answer(input, yes)
            clock.sleep(400)
            if (eyes.clearFrame(clock)?.let(Hud::question) != true) return true
        }
        return false
    }

    private fun clear(n: Int) { session.save("PlanterName$n", "None"); session.save("PlanterField$n", "None"); session.save("PlanterEstPercent$n", "") }
    private fun on(name: String) = session.setting(name) == "1"
    private fun time(n: Int) = session.setting("PlanterHarvestTime$n")?.toLongOrNull() ?: 0
    private fun cycles(n: Int) = (session.setting("MSlot${n}MaxCycle")?.toIntOrNull() ?: 1).coerceIn(1, 9)
    private fun cycle(n: Int, name: String) = session.setting("MSlot${n}Cycle${session.setting("PlanterManualCycle$n") ?: "1"}$name")
    private fun set(name: String) = session.setting(name)?.takeIf { it.isNotBlank() && it != "None" }
    private fun planter(n: Int) = set("PlanterName$n")
    private fun field(n: Int) = set("PlanterField$n") ?: ""
    private fun path(field: String) = session.script("paths", "gtp-${field.replace(" ", "").lowercase()}")

    private companion object {
        const val RETRY = 600L
        const val PASS_AGAIN = 120L
        const val BLOCKED = 1800L
        const val MISSING = 3600L
        /** nm_Move(1500 ms at speed 18, back and right), then nm_loot(9, 5, "left"). */
        val LOOT = "Sleep 1000\nnm_Walk(6.75, BackKey, RightKey)\nloop 5 {\n" +
            listOf("9, FwdKey", "1.5, LeftKey", "9, BackKey", "1.5, LeftKey").joinToString("") { "nm_Walk($it)\n" } + "}"
    }
}
