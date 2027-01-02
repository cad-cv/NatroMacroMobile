// Every setting the user can change: Natro's config names, ranges and defaults. The dashboard draws its settings from this list.
package bss.engine

/** [choices] for a list, else a whole or decimal number from [min] to [max]; [secret] values are never shown. */
class Option(val name: String, val label: String, val group: String, val default: String, val choices: List<String> = emptyList(),
             val min: Double = 0.0, val max: Double = 0.0, val works: Boolean = true, val secret: Boolean = false,
             /** What the dashboard shows instead of [choices], in the same order. */ val shown: List<String> = emptyList()) {
    /** The value as it is stored, or an error that says what is allowed. */
    fun check(value: String): String {
        require(works) { "$label is not working yet" }
        if (name == "WebhookLink") return value.also { require(WEBHOOK.matches(it)) { "$label: paste the webhook link from Discord (https://discord.com/api/webhooks/...)" } }
        if (secret) return value.also { require(LINK.matches(it)) { "$label: paste a roblox.com or roblox:// link" } }
        if (choices.isNotEmpty()) return requireNotNull(choices.firstOrNull { it.equals(value, true) }) { "$label: choose ${choices.joinToString()}" }
        val n = value.toDoubleOrNull()
        require(n != null && n in min..max && (name == "MoveSpeedNum" || n % 1.0 == 0.0)) { "$label: a number from ${text(min)} to ${text(max)}" }
        return text(n)
    }

    private companion object {
        val LINK = Regex("(roblox://|https://(www\\.|web\\.)?roblox\\.com/)[\\w\\-./?=&%+:]+")
        val WEBHOOK = Regex("https://(ptb\\.|canary\\.)?discord(app)?\\.com/api/(v\\d+/)?webhooks/\\d+/[\\w-]+")
        fun text(n: Double) = if (n % 1.0 == 0.0) "${n.toLong()}" else "$n"
    }
}

object Options {
    const val SLOTS = 3
    /** What may end a visit to a field early; the rest of the visit follows after the trip. */
    const val INTERRUPT_PLANTERS = "GatherInterruptPlanters"
    const val INTERRUPT_COLLECT = "GatherInterruptCollect"
    const val INTERRUPT_BOOST = "GatherInterruptBoost"
    val PATTERNS = listOf("ActualPineSkirt", "ActualPineSkirtTrim", "Auryn", "CornerXSnake", "Diamonds", "e_lol", "Fork", "Kettle", "KettleMid", "Lines", "Skillet", "Slimline", "Snake", "Squares", "Stationary", "SuperCat", "XSnake") + Field.Setup.patterns
    private val PLACES = listOf("Center", "Upper Left", "Upper", "Upper Right", "Right", "Lower Right", "Lower", "Lower Left", "Left")
    /** Shown greyed out, so that nobody waits for something that never happens. */
    val LATER = listOf("Glitter on planters", "Ant and Robo Pass", "Blender", "Honeystorm", "Quests", "Bug runs", "Bosses", "Memory match", "Stickers")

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
        Option("TouchWalk", "Walk fields by touch (for a phone in use)", "General", "0", listOf("0", "1")),
        Option("PublicFallback", "Use a public server if the private one fails", "General", "0", listOf("0", "1")),
        Option("ConvertBalloon", "Make honey from the hive balloon", "General", "Gather", listOf("Never", "Every", "Always", "Gather")),
        Option("ConvertMins", "Minutes between balloons (for Every, also in a boost)", "General", "30", min = 1.0, max = 999.0),
        Option("MoveMethod", "Travel", "General", "Cannon", listOf("Cannon", "Walk"), works = false),
        Option("SprinklerType", "Sprinkler", "General", "Supreme", listOf("None", "Basic", "Silver", "Golden", "Diamond", "Supreme")),
        Option("KeyDelay", "Key delay (ms)", "General", "20", min = 10.0, max = 200.0)) +
        Jobs.COLLECT.map { (check, job) -> Option(check, job.title, "Collect", "0", listOf("0", "1")) } +
        (1..3).map { Option("FieldBooster$it", "Field booster $it", "Boost", "None", listOf("None") + Jobs.BOOST.keys) } +
        Option(INTERRUPT_PLANTERS, "Harvest planters as soon as they are due", "Gather interrupt", "0", listOf("0", "1")) +
        Option(INTERRUPT_COLLECT, "Go to dispensers and the Wealth Clock as soon as they are due", "Gather interrupt", "0", listOf("0", "1")) +
        Option(INTERRUPT_BOOST, "Use field boosters as soon as they are due", "Gather interrupt", "0", listOf("0", "1")) +
        Option("FieldBoosterMins", "Minutes between boosters", "Boost", "15", (0..12).map { "${it * 5}" }) +
        Option("TadSync", "This account", "Tad sync", "Off", TadSync.ROLES, shown = listOf("Off", "Leads", "Follows")) +
        Option("GlitterSlot", "Extend with glitter from hotbar slot (leader)", "Tad sync", "Off", listOf("Off") + (2..7).map { "$it" }) +
        Option("EnzymesSlot", "Use enzymes in a boost from hotbar slot", "Tad sync", "Off", listOf("Off") + (2..7).map { "$it" }) +
        Option("EnzymesMins", "Minutes between enzymes", "Tad sync", "10", min = 1.0, max = 60.0) +
        Option("SnowflakeSlot", "Use snowflakes while the leader makes honey, from hotbar slot", "Tad sync", "Off", listOf("Off") + (2..7).map { "$it" }) +
        Option("SnowflakeSecs", "Seconds between snowflakes", "Tad sync", "3", min = 1.0, max = 60.0) +
        Option("CoolBreezeSlot", "Hotbar slot with the snowflakes", "Cool Breeze", "Off", listOf("Off") + (2..7).map { "$it" }) +
        Option("DiceSlot", "Roll field dice from hotbar slot", "Field dice", "Off", listOf("Off") + Hotbar.SLOTS.map { "$it" }) +
        Option("DiceFor", "Roll until this is boosted", "Field dice", "Own", FieldDice.GOALS, shown = listOf("The field it is in", "Any blue field; everyone goes there")) +
        Option("DiceLimit", "Most dice in 15 minutes", "Field dice", "${FieldDice.LIMIT}", min = 1.0, max = 200.0) +
        Hotbar.SLOTS.flatMap { n -> listOf(
            Option("HotbarWhile$n", "Use the item", "Hotbar slot $n", "Never", listOf("Never", "Gathering", "At Hive", "Always"), shown = listOf("Never", "In the field", "At the hive", "Both")),
            Option("HotbarMins$n", "Minutes until the next use", "Hotbar slot $n", "${Hotbar.MINUTES.toInt()}", min = 1.0, max = 999.0)) } +
        Option("WebhookLink", "Discord webhook link", "Discord", "", secret = true) +
        Option("HourlyReport", "Send the hourly report", "Discord", "1", listOf("0", "1")) +
        Option("DiscordMessages", "Send messages", "Discord", "Problems", listOf("None", "Problems", "All")) +
        Option("DiscordName", "Name in Discord", "Discord", "Auto", listOf("Auto") + (1..9).map { "Clone $it" }) +
        Option("PlanterMode", "Planters", "Planters", "0", listOf("0", "1", "2"), shown = listOf("Off", "Manual", "Automatic (nectar)")) +
        Option("MGatherPlanterLoot", "Pick up the loot", "Planters", "1", listOf("0", "1"))

    /** Natro's Planters+. A preset brings its own priorities, limits and fields. */
    private fun automatic(own: (String) -> String?): List<Option> {
        val preset = Nectar.PRESETS.getValue(own("nPreset") ?: "Blue")
        val yesNo = listOf("0", "1")
        fun check(on: Boolean) = if (on) "1" else "0"
        return listOf(Option("nPreset", "Preset", "Automatic planters", "Blue", Nectar.PRESETS.keys.toList()),
            Option("MaxAllowedPlanters", "Planters at once", "Automatic planters", "3", (1..Planters.SLOTS).map { "$it" }),
            Option("HarvestInterval", "Harvest after (hours, or when grown)", "Automatic planters", "2", min = 1.0, max = 24.0),
            Option("HarvestFullGrown", "Harvest only when fully grown", "Automatic planters", "0", yesNo),
            Option("AutomaticHarvestInterval", "Harvest when the nectar is full enough", "Automatic planters", "0", yesNo)) +
            preset.order.flatMapIndexed { i, (nectar, least) -> listOf(
                Option("n${i + 1}priority", "Nectar ${i + 1}", "Nectar priority", nectar, (if (i == 0) emptyList() else listOf("None")) + Nectar.FIELDS.keys),
                Option("n${i + 1}minPercent", "Keep it above (%)", "Nectar priority", "$least", (1..9).map { "${it * 10}" })) } +
            Planters.CHOICES.map { Option(Planters.key(it) + "PlanterCheck", Planters.title(it), "Planters it may use", check(Planters.key(it) in Nectar.PLANTERS), yesNo) } +
            Nectar.FIELDS.flatMap { (nectar, fields) -> fields.map { f ->
                Option(f.replace(" ", "") + "FieldCheck", "$f ($nectar)", "Planter fields", check(f.replace(" ", "") in preset.fields), yesNo) } }
    }

    private val ofPreset = Nectar.PRESETS.getValue("Blue").order.indices.flatMap { listOf("n${it + 1}priority", "n${it + 1}minPercent") } +
        Nectar.FIELDS.values.flatten().map { it.replace(" ", "") + "FieldCheck" }

    /** One planter slot goes through its cycles in turn. Full (not Natro's default, Timed) never harvests early. */
    private fun planterSlot(n: Int, own: (String) -> String?) = (if (n == 1) listOf(Option("MHarvestInterval", "Harvest timed planters after", "Planters", "2 hours", Planters.HOURS.keys.toList())) else emptyList()) +
        listOf(Option("MSlot${n}MaxCycle", "Planters in turn", "Planter slot $n", "1", (1..9).map { "$it" })) +
        (1..(own("MSlot${n}MaxCycle")?.toIntOrNull() ?: 1).coerceIn(1, 9)).flatMap { c -> listOf(
            Option("MSlot${n}Cycle${c}Planter", "Planter $c", "Planter slot $n", "None", listOf("None") + Planters.CHOICES),
            Option("MSlot${n}Cycle${c}Field", "Field $c", "Planter slot $n", "None", listOf("None") + Field.all.keys),
            Option("MSlot${n}Cycle${c}AutoFull", "Harvest $c", "Planter slot $n", "Full", listOf("Full", "Timed"))) }

    /** Which pattern to use in a boosted field; only listed for accounts that take part. */
    private fun sync(own: (String) -> String?) = if (TadSync.role(own) == "Off" && !FieldDice.forBlue(own)) emptyList() else
        Field.all.keys.map { Option(TadSync.key(it), it, "Pattern in a boosted field", TadSync.OWN, listOf(TadSync.OWN) + PATTERNS) }

    /** Is there a token model on this phone? The daemon says so; without one AI gather cannot be turned on. */
    @Volatile var tokenModel = false

    /** Steps aside from the pattern for tokens. The list of kinds is long, so it only shows while this is on. */
    private fun aiGather(own: (String) -> String?) = listOf(Option("AIGather", "Step aside for tokens" + if (tokenModel) "" else " (needs a token model on the phone)", "AI gather", "0", listOf("0", "1"), works = tokenModel)) +
        if (own("AIGather") != "1") emptyList() else
            listOf(Option("AIGatherDistance", "Furthest step aside (tiles; at most ${Tokens.LOOSE.toInt()} without drift compensation)", "AI gather", "${Tokens.DISTANCE.toInt()}", (2..10).map { "$it" })) +
                TokenKind.all.values.map { Option(it.key, it.title, "Token priority: ${it.group.lowercase()}", it.priority, TokenKind.PRIORITIES.keys.toList()) }

    /** All options, with the defaults of the field that [own] has chosen for each slot. */
    fun all(own: (String) -> String?): List<Option> = general +
        when (own("PlanterMode")) { "1" -> (1..Planters.SLOTS).flatMap { planterSlot(it, own) }; "2" -> automatic(own); else -> emptyList() } + sync(own) + (1..SLOTS).flatMap { n ->
        val chosen = own("FieldName$n") ?: if (n == 1) "Sunflower" else "None"
        val field = if (chosen == "None") null else Field.named(chosen)
        listOf(Option("FieldName$n", "Field", "Field $n", if (n == 1) "Sunflower" else "None", (if (n == 1) emptyList() else listOf("None")) + Field.all.keys)) +
            if (field == null) emptyList() else FIELD.map { (key, name) -> forField(key, "$name$n", "Field $n", field.default(key), field.name in Field.CORNERS) }
    } + aiGather(own) // last, because its list is long

    fun find(name: String, own: (String) -> String?) = requireNotNull(all(own).firstOrNull { it.name.equals(name, true) }) { "unknown setting '$name'" }

    /** These belong to the account, so they stay when settings are copied to another clone. */
    private val PERSONAL = setOf("MoveSpeedNum", "HiveSlot", "HiveBees", "SprinklerType", "ServerLink", "TadSync", "GlitterSlot", "EnzymesSlot", "SnowflakeSlot", "CoolBreezeSlot", "DiceSlot", "DiceFor", "WebhookLink", "DiscordName") +
        Hotbar.SLOTS.flatMap { listOf("HotbarWhile$it", "HotbarMins$it") }

    /** Values that must never be printed or leave the phone. */
    fun secret(name: String) = general.any { it.secret && it.name.equals(name, true) }

    /** What copying one clone's settings changes in another: a value to store, or null to go back to the default. */
    fun copy(from: (String) -> String?): Map<String, String?> = all(from).filter { it.works && !it.secret && it.name !in PERSONAL && !it.name.startsWith("SyncPattern") }.associate { it.name to from(it.name) }

    /** Settings to forget when [name] changes: a new field or nectar preset brings its own defaults, as in Natro. */
    fun reset(name: String): List<String> = if (name == "nPreset") ofPreset else if (name.startsWith("FieldName")) FIELD.values.map { it + name.last() } else emptyList()

    private fun forField(key: String, name: String, group: String, default: String, corner: Boolean): Option {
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
            "drift" -> Option(name, if (corner) "Field drift compensation" else "Field drift compensation (needs a field with a solid corner)", group, default, onOff, works = corner)
            else -> Option(name, "Shift lock", group, default, onOff)
        }
    }
}
