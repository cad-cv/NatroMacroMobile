// Manual planters: place, wait, harvest, next cycle. Setting names, grow times and order are Natro's (mp_Planter,
// mp_PlantPlanter and mp_HarvestPlanter in natro_macro.ahk). Gardener.work does one trip when one is due.
package bss.engine

object Planters {
    const val SLOTS = 3
    /** As in Natro's lists; the name in the inventory has "Planter" behind it. */
    val CHOICES = listOf("Plastic", "Candy", "Blue Clay", "Red Clay", "Tacky", "Pesticide", "Heat-Treated", "Hydroponic", "Petal", "Planter Of Plenty", "Paper", "Ticket")
    val HOURS = linkedMapOf("30 mins" to 0.5, "1 hour" to 1.0, "2 hours" to 2.0, "3 hours" to 3.0, "4 hours" to 4.0, "5 hours" to 5.0, "6 hours" to 6.0)
    fun title(choice: String) = if (choice == "Planter Of Plenty") choice else "$choice Planter"
    val TITLES = CHOICES.map(::title)

    private val grow = Planters::class.java.getResourceAsStream("/planters.txt")!!.reader().readLines().filter { !it.startsWith("#") }.associate { line ->
        val p = line.split("|")
        p[0] to p.drop(1).associate { it.substringBefore("=") to it.substringAfter("=").toDouble() }
    }

    /** Hours until this planter is grown in this field. */
    fun hours(field: String, choice: String) = grow.getValue(field.replace(" ", "").lowercase()).getValue(title(choice).replace(Regex("[ -]"), ""))
}

/** [run] plays AHK text, [findSign] looks for an action sign nearby, [home] respawns and empties the bag. */
class Gardener(private val clock: Clock, private val input: Input, private val eyes: Eyes, private val session: Session,
               private val run: (String) -> Unit, private val findSign: () -> Frame?, private val home: () -> Unit) {
    private val inventory = Inventory(clock, input, eyes)
    private val later = HashMap<Int, Long>() // slot: not before this time, whatever went wrong
    private val missing = HashMap<String, Long>()

    /** One trip from the hive and back, if one is due. */
    fun work(): Boolean {
        if (session.setting("PlanterMode") != "1") return false
        for (n in 1..Planters.SLOTS) {
            if ((later[n] ?: 0) > session.now()) continue
            val planter = planter(n)
            if (planter != null && session.now() < (session.setting("PlanterHarvestTime$n")?.toLongOrNull() ?: 0)) continue
            val next = if (planter == null) choose(n) ?: continue else null
            later[n] = session.now() + RETRY
            try { if (next != null) plant(n, next.first, next.second) else harvest(n, planter!!, field(n)) } catch (e: Lost) {
                input.releaseAll()
                session.status("${e.message}; trying this planter again in ${RETRY / 60} minutes")
            }
            inventory.close()
            home()
            return true
        }
        return false
    }

    /** Field and planter of the slot's next cycle. No field and no planter can be used twice at once. */
    private fun choose(n: Int): Pair<String, String>? {
        val cycles = (session.setting("MSlot${n}MaxCycle")?.toIntOrNull() ?: 1).coerceIn(1, 9)
        val from = (session.setting("PlanterManualCycle$n")?.toIntOrNull() ?: 1).coerceIn(1, cycles)
        val used = (1..Planters.SLOTS).filter { planter(it) != null }
        for (i in 0 until cycles) {
            val c = (from - 1 + i) % cycles + 1
            val field = set("MSlot${n}Cycle${c}Field") ?: continue
            val planter = set("MSlot${n}Cycle${c}Planter") ?: continue
            if (used.any { field(it) == field || planter(it) == planter } || (missing[planter] ?: 0) > session.now()) continue
            session.save("PlanterManualCycle$n", "$c")
            return field to planter
        }
        return null
    }

    private fun plant(n: Int, field: String, planter: String) {
        val title = Planters.title(planter)
        session.status("traveling to $field to place the $title")
        run(path(field))
        clock.sleep(500)
        if (eyes.clearFrame(clock)?.let(Signs::prompt) == true) { later[n] = session.now() + BLOCKED; return session.status("there is already a planter in $field") }
        when (inventory.take(title)) {
            Inventory.Take.MISSING -> { missing[planter] = session.now() + MISSING; later.remove(n); return session.status("the $title is missing in the inventory") }
            Inventory.Take.IGNORED -> throw Lost("the game did not ask to place the $title")
            Inventory.Take.ASKED -> Unit
        }
        val full = session.setting("MSlot${n}Cycle${session.setting("PlanterManualCycle$n")}AutoFull") != "Timed"
        val hours = if (full) Planters.hours(field, planter) else Planters.HOURS[session.setting("MHarvestInterval") ?: "2 hours"] ?: 2.0
        // Saved before the tap: a stop right after it must not lose the planter.
        session.save("PlanterHarvestFull$n", if (full) "Full" else "Timed")
        session.save("PlanterHarvestTime$n", "${together(session.now() + (hours * 3600).toLong(), full)}")
        session.save("PlanterField$n", field)
        session.save("PlanterName$n", planter)
        if (!answer(yes = true)) { clear(n); throw Lost("the question about the $title stayed open") }
        if (Hud.waitFor(eyes, clock, 2000, Hud::refused)) {
            clear(n)
            later[n] = session.now() + BLOCKED
            return session.status("the game did not accept the $title in $field; are 3 planters placed already?")
        }
        later.remove(n)
        session.status("placed the $title in $field, ready in ${"%.1f".format(java.util.Locale.ROOT, hours)} hours")
    }

    /** Timed planters that are due within 5 minutes of each other are harvested together. */
    private fun together(time: Long, full: Boolean): Long = if (full) time else (1..Planters.SLOTS).filter { planter(it) != null }
        .mapNotNull { session.setting("PlanterHarvestTime$it")?.toLongOrNull() }.filter { it in time - 299 until time }.minOrNull() ?: time

    private fun harvest(n: Int, planter: String, field: String) {
        val title = Planters.title(planter)
        session.status("traveling to $field to harvest the $title")
        run(path(field))
        clock.sleep(500)
        if (findSign()?.let(Signs::prompt) != true) {
            if (inventory.find(title) == null) throw Lost("no sign of the $title in $field")
            clear(n)
            later.remove(n)
            return session.status("the $title is in the inventory, not in $field")
        }
        repeat(3) {
            input.key("E", true); clock.sleep(100); input.key("E", false)
            when (afterE()) {
                After.NOTHING -> return@repeat
                After.QUESTION -> if (session.setting("PlanterHarvestFull$n") != "Timed") {
                    answer(yes = false)
                    val wait = maxOf(600, (Planters.hours(field, planter) * 360).toLong()) // a tenth of its time
                    session.save("PlanterHarvestTime$n", "${session.now() + wait}")
                    later.remove(n)
                    return session.status("the $title is still growing; coming back in ${wait / 60} minutes")
                } else if (!answer(yes = true)) throw Lost("the question about the $title stayed open")
                After.GONE -> Unit
            }
            clear(n)
            later.remove(n)
            val cycles = (session.setting("MSlot${n}MaxCycle")?.toIntOrNull() ?: 1).coerceIn(1, 9)
            session.save("PlanterManualCycle$n", "${(session.setting("PlanterManualCycle$n")?.toIntOrNull() ?: 1) % cycles + 1}")
            session.status("harvested the $title in $field")
            if (session.setting("MGatherPlanterLoot") != "0") run(LOOT)
            return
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

    private fun clear(n: Int) { session.save("PlanterName$n", "None"); session.save("PlanterField$n", "None") }
    private fun set(name: String) = session.setting(name)?.takeIf { it.isNotBlank() && it != "None" }
    private fun planter(n: Int) = set("PlanterName$n")
    private fun field(n: Int) = set("PlanterField$n") ?: ""
    private fun path(field: String) = session.script("paths", "gtp-${field.replace(" ", "").lowercase()}")

    private companion object {
        const val RETRY = 600L
        const val BLOCKED = 1800L
        const val MISSING = 3600L
        /** nm_Move(1500 ms at speed 18, back and right), then nm_loot(9, 5, "left"). */
        val LOOT = "Sleep 1000\nnm_Walk(6.75, BackKey, RightKey)\nloop 5 {\n" +
            listOf("9, FwdKey", "1.5, LeftKey", "9, BackKey", "1.5, LeftKey").joinToString("") { "nm_Walk($it)\n" } + "}"
    }
}
