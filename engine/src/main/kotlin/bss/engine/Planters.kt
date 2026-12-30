// What planters there are and how they grow in each field, from Natro's tables (resources/planters.txt).
package bss.engine

object Planters {
    const val SLOTS = 3
    /** As in Natro's lists; the name in the inventory has "Planter" behind it. */
    val CHOICES = listOf("Plastic", "Candy", "Blue Clay", "Red Clay", "Tacky", "Pesticide", "Heat-Treated", "Hydroponic", "Petal", "Planter Of Plenty", "Paper", "Ticket")
    val HOURS = linkedMapOf("30 mins" to 0.5, "1 hour" to 1.0, "2 hours" to 2.0, "3 hours" to 3.0, "4 hours" to 4.0, "5 hours" to 5.0, "6 hours" to 6.0)
    fun title(choice: String) = if (choice == "Planter Of Plenty") choice else "$choice Planter"
    val TITLES = CHOICES.map(::title)

    /** The name that Natro's setting names use: "BlueClay", "PlanterOfPlenty". */
    fun key(choice: String) = choice.replace(Regex("[ -]"), "")

    /** How a planter grows in a field: its bonus for the nectar, its speed bonus, and the hours it takes. */
    class Grow(val nectar: Double, val speed: Double, val hours: Double) {
        val seconds = Math.round(hours * 3600)
        fun yieldPercent(duration: Long) = NectarPlan.percent(duration / 3600.0, nectar * speed)
    }

    /** Field to its planters, best first. */
    private val table = Planters::class.java.getResourceAsStream("/planters.txt")!!.reader().readLines().filter { !it.startsWith("#") }.associate { line ->
        val p = line.split("|")
        p[0] to p.drop(1).associate { cell ->
            val (nectar, speed, hours) = cell.substringAfter("=").split("/").map(String::toDouble)
            CHOICES.first { key(title(it)) == cell.substringBefore("=") } to Grow(nectar, speed, hours)
        }
    }

    private fun row(field: String) = table.getValue(field.replace(" ", "").lowercase())
    fun best(field: String) = row(field).keys.toList()
    fun grow(field: String, choice: String) = row(field).getValue(choice)
}
