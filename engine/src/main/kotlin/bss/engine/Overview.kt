// What the dashboard's overview says about one clone: the step of the round, planters in the ground and the next trips.
// Plain rules over the settings and the macro's status text, so they are tested on the PC (OverviewTest).
package bss.engine

object Overview {
    val STEPS = listOf("Travel", "Gather", "Go home", "Make honey")

    /** Index in [STEPS] for a status of Macro or Gardener, or -1 outside a round (joining, claiming, a problem). */
    fun step(status: String) = when {
        listOf("traveling to ", "used the ", "placed the ", "harvested the ", "pressed E ").any(status::startsWith) -> 0
        status.startsWith(GATHERING) -> 1
        status.endsWith("; going home") || status == "respawning" -> 2
        status.startsWith("making honey") -> 3
        else -> -1
    }

    /** While gathering: how full (%) the bag gets before going home. */
    fun leaveAt(status: String, setting: (String) -> String?): Int? {
        if (!status.startsWith(GATHERING)) return null
        val field = status.removePrefix(GATHERING)
        val n = (1..Options.SLOTS).firstOrNull { (setting("FieldName$it") ?: if (it == 1) "Sunflower" else "None") == field } ?: return null
        return (setting("FieldUntilPack$n") ?: Field.named(field).default("percent")).toIntOrNull()
    }

    /** [left] is in seconds until the harvest, 0 when it is due; [grown] is the percent of the planned time that has passed. */
    class Planted(val planter: String, val field: String, val left: Long, val grown: Int)

    fun planters(now: Long, setting: (String) -> String?): List<Planted> = (1..Planters.SLOTS).mapNotNull { n ->
        fun set(name: String) = setting(name + n)?.takeIf { it.isNotBlank() && it != "None" }
        val planter = set("PlanterName")?.takeIf { it in Planters.CHOICES } ?: return@mapNotNull null
        val field = set("PlanterField")?.takeIf { it in Field.all } ?: return@mapNotNull null
        val left = ((set("PlanterHarvestTime")?.toLongOrNull() ?: 0) - now).coerceAtLeast(0)
        // The planned time is not stored, but the expected nectar is, and that follows from the time (NectarPlan.percent).
        val grow = Planters.grow(field, planter)
        val seconds = (set("PlanterEstPercent")?.toDoubleOrNull()?.let { it * 864 / grow.nectar } ?: (grow.hours * 3600)).coerceAtLeast(1.0)
        Planted(Planters.title(planter), field, left, (100 - left * 100 / seconds).toInt().coerceIn(0, 100))
    }.sortedBy { it.left }
}

private const val GATHERING = "gathering in "
