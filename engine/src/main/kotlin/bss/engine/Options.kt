// Every setting the user can change: Natro's config names, ranges and defaults. The dashboard draws its settings from this list.
package bss.engine

/** [choices] for a list, else a whole or decimal number from [min] to [max]; [secret] values are never shown. */
class Option(val name: String, val label: String, val group: String, val default: String, val choices: List<String> = emptyList(),
             val min: Double = 0.0, val max: Double = 0.0, val works: Boolean = true, val secret: Boolean = false) {
    /** The value as it is stored, or an error that says what is allowed. */
    fun check(value: String): String {
        require(works) { "$label is not working yet" }
        if (secret) return value.also { require(LINK.matches(it)) { "$label: paste a roblox.com or roblox:// link" } }
        if (choices.isNotEmpty()) return requireNotNull(choices.firstOrNull { it.equals(value, true) }) { "$label: choose ${choices.joinToString()}" }
        val n = value.toDoubleOrNull()
        require(n != null && n in min..max && (name == "MoveSpeedNum" || n % 1.0 == 0.0)) { "$label: a number from ${text(min)} to ${text(max)}" }
        return text(n)
    }

    private companion object {
        val LINK = Regex("(roblox://|https://(www\\.|web\\.)?roblox\\.com/)[\\w\\-./?=&%+:]+")
        fun text(n: Double) = if (n % 1.0 == 0.0) "${n.toLong()}" else "$n"
    }
}

object Options {
    const val SLOTS = 3
    val PATTERNS = listOf("Auryn", "CornerXSnake", "Diamonds", "e_lol", "Fork", "Lines", "Slimline", "Snake", "Squares", "Stationary", "SuperCat", "XSnake")
    private val PLACES = listOf("Center", "Upper Left", "Upper", "Upper Right", "Right", "Lower Right", "Lower", "Lower Left", "Left")
    /** Shown greyed out, so that nobody waits for something that never happens. */
    val LATER = listOf("Automatic planters", "Glitter on planters", "Ant and Robo Pass", "Blender", "Honeystorm", "Quests", "Bug runs", "Bosses", "Memory match", "Stickers", "AI gather")

    /** Natro's config names (plus the slot number) for the values in its field defaults. */
    val FIELD = mapOf("pattern" to "FieldPattern", "size" to "FieldPatternSize", "width" to "FieldPatternReps", "camera" to "FieldRotateDirection",
        "turns" to "FieldRotateTimes", "sprinkler" to "FieldSprinklerLoc", "distance" to "FieldSprinklerDist", "percent" to "FieldUntilPack",
        "gathertime" to "FieldUntilMins", "convert" to "FieldReturnType", "invertFB" to "FieldPatternInvertFB", "invertLR" to "FieldPatternInvertLR",
        "drift" to "FieldDriftCheck", "shiftlock" to "FieldPatternShift")

    private val general = listOf(
        Option("MoveSpeedNum", "Move speed (BSS stats, no buffs)", "General", "28", min = 10.0, max = 60.0),
        Option("HiveSlot", "Preferred hive slot", "General", "6", (1..6).map { "$it" }),
        Option("HiveBees", "Bees in the hive", "General", "50", min = 1.0, max = 50.0),
        Option("ServerLink", "Private server link", "General", "", secret = true),
        Option("ConvertBalloon", "Make honey from the hive balloon", "General", "Gather", listOf("Never", "Every", "Always", "Gather")),
        Option("ConvertMins", "Minutes between balloons (for Every)", "General", "30", min = 1.0, max = 999.0),
        Option("MoveMethod", "Travel", "General", "Cannon", listOf("Cannon", "Walk"), works = false),
        Option("SprinklerType", "Sprinkler", "General", "Supreme", listOf("Supreme", "Diamond", "Golden", "Silver", "Basic"), works = false),
        Option("KeyDelay", "Key delay (ms)", "General", "20", min = 10.0, max = 200.0)) +
        Jobs.COLLECT.map { (check, job) -> Option(check, job.title, "Collect", "0", listOf("0", "1")) } +
        (1..3).map { Option("FieldBooster$it", "Field booster $it", "Boost", "None", listOf("None") + Jobs.BOOST.keys) } +
        Option("FieldBoosterMins", "Minutes between boosters", "Boost", "15", (0..12).map { "${it * 5}" }) +
        Option("PlanterMode", "Use planters", "Planters", "0", listOf("0", "1")) +
        Option("MHarvestInterval", "Harvest timed planters after", "Planters", "2 hours", Planters.HOURS.keys.toList()) +
        Option("MGatherPlanterLoot", "Pick up the loot", "Planters", "1", listOf("0", "1"))

    /** One planter slot goes through its cycles in turn. Full (not Natro's default, Timed) never harvests early. */
    private fun planterSlot(n: Int, own: (String) -> String?) = listOf(Option("MSlot${n}MaxCycle", "Planters in turn", "Planter slot $n", "1", (1..9).map { "$it" })) +
        (1..(own("MSlot${n}MaxCycle")?.toIntOrNull() ?: 1).coerceIn(1, 9)).flatMap { c -> listOf(
            Option("MSlot${n}Cycle${c}Planter", "Planter $c", "Planter slot $n", "None", listOf("None") + Planters.CHOICES),
            Option("MSlot${n}Cycle${c}Field", "Field $c", "Planter slot $n", "None", listOf("None") + Field.all.keys),
            Option("MSlot${n}Cycle${c}AutoFull", "Harvest $c", "Planter slot $n", "Full", listOf("Full", "Timed"))) }

    /** All options, with the defaults of the field that [own] has chosen for each slot. */
    fun all(own: (String) -> String?): List<Option> = general +
        (if (own("PlanterMode") == "1") (1..Planters.SLOTS).flatMap { planterSlot(it, own) } else emptyList()) + (1..SLOTS).flatMap { n ->
        val chosen = own("FieldName$n") ?: if (n == 1) "Sunflower" else "None"
        val field = if (chosen == "None") null else Field.named(chosen)
        listOf(Option("FieldName$n", "Field", "Field $n", if (n == 1) "Sunflower" else "None", (if (n == 1) emptyList() else listOf("None")) + Field.all.keys)) +
            if (field == null) emptyList() else FIELD.map { (key, name) -> forField(key, "$name$n", "Field $n", field.default(key)) }
    }

    fun find(name: String, own: (String) -> String?) = requireNotNull(all(own).firstOrNull { it.name.equals(name, true) }) { "unknown setting '$name'" }

    /** Settings to forget when [name] changes: a new field brings its own defaults, as in Natro. */
    fun reset(name: String): List<String> = if (name.startsWith("FieldName")) FIELD.values.map { it + name.last() } else emptyList()

    private fun forField(key: String, name: String, group: String, default: String): Option {
        val onOff = listOf("0", "1")
        return when (key) {
            "pattern" -> Option(name, "Pattern", group, default, PATTERNS)
            "size" -> Option(name, "Pattern size", group, default, listOf("XS", "S", "M", "L", "XL"))
            "width" -> Option(name, "Pattern width", group, default, (1..9).map { "$it" })
            "camera" -> Option(name, "Turn camera", group, default, listOf("None", "Left", "Right"))
            "turns" -> Option(name, "Camera turns", group, default, (1..4).map { "$it" })
            "sprinkler" -> Option(name, "Sprinkler spot", group, default, PLACES)
            "distance" -> Option(name, "Sprinkler distance", group, default, (1..10).map { "$it" })
            "percent" -> Option(name, "Leave when the bag is (%)", group, default, (1..20).map { "${it * 5}" })
            "gathertime" -> Option(name, "Leave after (minutes)", group, default, min = 1.0, max = 9999.0)
            "convert" -> Option(name, "Way home", group, default, listOf("Walk", "Reset"))
            "invertFB" -> Option(name, "Swap forward and back", group, default, onOff)
            "invertLR" -> Option(name, "Swap left and right", group, default, onOff)
            "drift" -> Option(name, "Field drift compensation", group, default, onOff, works = false)
            else -> Option(name, "Shift lock", group, default, onOff, works = false)
        }
    }
}
