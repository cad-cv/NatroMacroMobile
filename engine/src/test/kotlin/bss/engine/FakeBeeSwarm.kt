// A fake Bee Swarm for whole-loop tests: hives, cannon, field, bag, machines and trouble, painted on a screen (PLAN.md 8b).
package bss.engine

import java.io.File

/** Shows real sign templates on a painted screen. Places are steps of the story, not coordinates. */
class FakeBeeSwarm(val clock: FakeClock) : Input, Eyes, Session {
    enum class Place { HOME, SPAWN, HIVE, RAMP, CANNON, FIELD, MACHINE, PATCH, LOST }
    val held = LinkedHashSet<String>()
    val statuses = ArrayList<String>()
    val settings = HashMap<String, String>(mapOf("FieldName1" to "Pine Tree", "FieldUntilMins1" to "2", "HiveSlot" to "3"))
    var place = Place.HOME
    var bag = 0.0
    var honey = 0
    var joins = 0
    var respawns = 0
    var sprinklers = 0
    var firstSprinklerError: ((IntArray) -> Unit)? = null
    var errorAt = 1..1 // which taps on the sprinkler show it
    var shiftLock = false
    var tokenEyes: TokenEyes = NoTokens
    private var slotAt = Long.MIN_VALUE / 2
    var missBlue = false // the way home ends beside the blue cannon, at a shop
    var shopped = 0
    var publicJoins = 0
    var privateClosed = false // kicked from the private server, error 524
    var ignoreJoins = 0 // Roblox sometimes stays on its home screen
    var takenHives = emptySet<Int>()
    var hideCannon = 0
    var claimed = false
        set(yes) { if (yes && !field) ours = visitedSlot; field = yes }
    private var ours = 0 // the number of our hive
    var landsLeft = 0.0 // how far left of it the way home ends, in hives
    var missHome = 0 // ways home that end somewhere else
    var signMs = 0L // how long the sign takes after the last step back
    private var signFrom = 0L
    var deafJumps = 0 // jumps at the ramp that are too early or get lost
    private var onRoof = false
    private var leaving = false // on the way to the cannon
    var converting = false
    var balloon = 0.0 // seconds of work left in the hive balloon
    var balloonFill = 0.0 // what each gathering round adds
    var balloonTime = 0.0
    var holding = false
    var stray = "" // a planter in this field stands off the planter path, but the pattern comes by it for one second in five
    private var near = false
    private var visibleAt = Long.MAX_VALUE
    private var signAt = Long.MAX_VALUE
    private var menu = false
    private var question = false
    var popup = false
    var claimSeconds = 0 // how long the game takes to hand over a hive
    private var claimedAt = Long.MAX_VALUE
    var ignoredTaps = 0
    val garden = FakeGarden(this)

    fun appear(seconds: Int) { visibleAt = clock.now + seconds * 1_000_000_000L }

    init {
        clock.ticks += { ns ->
            garden.pass(ns / 1e9)
            if (place != Place.FIELD) near = false else if (held.any { it in "WASD" }) near = clock.now / 1_000_000_000 % 5 == 0L
            if (clock.now > claimedAt) { claimedAt = Long.MAX_VALUE; claimed = true }
            if (place == Place.FIELD && holding) bag = minOf(1.0, bag + ns / 1e9 * 0.012)
            if (health <= 0) { health = 1.0; bag = 0.0; place = Place.SPAWN; garden.field = "" }
            if (place != Place.HIVE) converting = false
            else for ((k, d) in listOf("A" to 1, "D" to -1)) if (k in held) along = (along + d * 7 * ns / 1e9 / 9.2).coerceIn(1.0, 6.0) // speed 28
            if (converting) if (bag > 0) { bag = maxOf(0.0, bag - ns / 1e9 * 0.1); if (bag == 0.0) honey++ } else { balloon -= ns / 1e9; balloonTime += ns / 1e9 }
            if (bag == 0.0 && balloon <= 0) converting = false
            if ("D" in held && place == Place.RAMP && clock.now > signAt) if (hideCannon > 0) signAt = Long.MAX_VALUE else place = Place.CANNON
        }
    }

    var boost: Boost? = null
    override fun boost() = boost?.takeIf { it.until > now() }
    override fun boosted(boost: Boost) { this.boost = boost }
    var boostMessage = "" // a real picture of the message after a booster
    private val message by lazy { javax.imageio.ImageIO.read(javaClass.getResource("/messages/$boostMessage.png")) }

    override fun setting(name: String) = settings[name]
    override fun save(name: String, value: String) { settings[name] = value }
    override fun now() = 1_800_000_000 + clock.now / 1_000_000_000
    override fun status(text: String) { statuses += text }
    override fun join(public: Boolean) {
        if (public) publicJoins++
        joins++; garden.leave(); claimed = false; heading = 0; place = Place.HOME; converting = false
        if (!public && privateClosed) return
        if (ignoreJoins > 0) ignoreJoins-- else { place = Place.SPAWN; visibleAt = clock.now + 20_000_000_000 }
    }

    /** Travel scripts are replaced by one marker walk each; the real files are covered by NatroFilesTest. */
    override fun script(folder: String, name: String) = when {
        name.startsWith("gtp") -> { garden.field = name.removePrefix("gtp-"); "nm_Walk(1, LeftKey)" }
        folder == "patterns" -> File(System.getProperty("natro"), "patterns/$name.ahk").readText()
        name.startsWith("gtc") || name.startsWith("gtb") -> { machine = name; "nm_Walk(1, LeftKey)" }
        name.startsWith("gtf") -> { leaving = true; "nm_Walk(1, FwdKey)\nnm_gotoCannon()\nSend \"{e down}\"\nSleep 100\nSend \"{e up}\"\nSleep 5000" }
        name == "wf-bamboo" -> "Send \"{e down}\"\nSleep 10\nSend \"{e up}\"\nnm_Walk(1, BackKey)" // the blue portal
        missBlue -> "Send \"{e down}\"\nSleep 10\nSend \"{e up}\"\nnm_Walk(1, BackKey)"
        name == "wf-pinetree-glide" -> "nm_Walk(1, BackKey)\nswitch HiveSlot" + File(System.getProperty("natro"), "paths/$name.ahk").readText().substringAfterLast("switch HiveSlot").substringBefore("\n}") // its real end
        else -> "nm_Walk(1, BackKey)"
    }

    private var along = 0.0 // where in the row of hives, in slots
    val visitedSlot get() = Math.round(along).toInt()
    private val besideHive get() = kotlin.math.abs(along - visitedSlot) > 0.35
    private var machine = ""
    private var locked = false // the Glue Dispenser is behind a door that a gumdrop opens
    private var door = false
    fun unlock() { door = place == Place.MACHINE }
    private var heading = 0 // camera, in steps of 45 degrees; 0 = towards the hives
    private val facingAway get() = heading.mod(8) == 4
    var deafToEsc = false
    var respawnSignMs = 0L
    var awayAfterRespawn = false // Roblox picks one of the two on every respawn
    var openView = false // looking away it shows the pads instead of the back of the hive
    var paleHive = false // another skin: not much of it is yellow
    var hideSignUntil = 0L // something covers the sign
    var earlyMachines = 0
    var offBy = 0 // steps between the landing and the machine
    private var usedAt = -1L
    private var stepsOff = 0
    private var looked = false
    var missMachines = 0
    val used = ArrayList<Pair<String, Long>>()
    override fun key(key: String, down: Boolean) {
        check(if (down) held.add(key) else held.remove(key)) { "$key twice" }
        if (!down) { if (key == "S" && place == Place.HIVE) signFrom = clock.now + signMs * 1_000_000; return }
        if (stick) { check(key in "WASD") { "$key while walking by touch" }; walkedByTouch = true }
        if (key == "SHIFT") shiftLock = !shiftLock
        if (place == Place.FIELD && key == "E" && !near) shopped++
        when {
            key == "ESC" -> if (deafToEsc) Unit else { menu = !menu; question = false }
            key == "PERIOD" -> heading++
            key == "COMMA" -> heading--
            place == Place.HIVE && heading.mod(8) != 0 && key in "WASD" -> place = Place.LOST
            key == "A" && place == Place.HIVE && garden.field != "" -> place = Place.PATCH
            key == "E" && place == Place.PATCH && garden.field != stray -> garden.pressE()
            key == "E" && place == Place.FIELD && near -> { garden.field = stray; garden.pressE() }
            key == "A" && place == Place.HIVE && machine != "" -> { place = Place.MACHINE; stepsOff = offBy; usedAt = -1; locked = machine == "gtc-gluedis"; door = false; if (missMachines > 0) { missMachines--; machine = "" } }
            locked && place == Place.MACHINE -> if (door && key == "W") locked = false
            key == "E" && place == Place.MACHINE && machine != "" && earlyMachines > 0 -> error("pressed E during a cooldown")
            key == "E" && place == Place.MACHINE && machine != "" && usedAt < 0 && stepsOff == 0 -> { used += machine to now(); usedAt = clock.now }
            place == Place.MACHINE && stepsOff > 0 && key in "WASD" -> stepsOff--
            key == "E" && place == Place.CANNON -> place = Place.FIELD
            key == "E" && place == Place.HIVE && !claimed && !besideHive && visitedSlot !in takenHives -> if (claimSeconds == 0) claimed = true else claimedAt = clock.now + claimSeconds * 1_000_000_000L
            key == "E" && place == Place.HIVE && claimed && (bag > 0 || balloon > 0) -> converting = !converting
            key == "W" && place == Place.SPAWN -> { along = 3.0; place = Place.HIVE }
            key == "D" && place == Place.SPAWN -> { along = 1.0; place = Place.HIVE }
            key == "W" && place == Place.HIVE && claimed && leaving -> { leaving = false; place = Place.RAMP; onRoof = false; signAt = Long.MAX_VALUE }
            key == "SPACE" && place == Place.RAMP && !onRoof -> if (deafJumps > 0) deafJumps-- else { onRoof = true; signAt = clock.now + 1_000_000_000 }
            key == "S" && place == Place.FIELD && !holding && bag > 0 -> { place = if (missHome-- > 0) Place.LOST else Place.HIVE; along = ours + landsLeft; signFrom = clock.now + signMs * 1_000_000; balloon += balloonFill; garden.field = "" }
        }
    }
    override fun click(x: Int, y: Int) {
        if (ignoredTaps > 0) { ignoredTaps--; return }
        if (x == Hud.SLOT_X && y == Hud.SLOT_Y) { if (place == Place.FIELD) sprinklers++; slotAt = clock.now; return }
        if (x == Hud.slotX(5) && y == Hud.SLOT_Y) { glitterTaps++; if (place == Place.FIELD && refuseGlitter-- <= 0) { glitters += now(); glitterAt = clock.now } else refusedAt = clock.now; return }
        if (x == Hud.slotX(3) && y == Hud.SLOT_Y) { snowflakes += clock.ms(); if (snowflakesShow) snowflakeAt = clock.now; return }
        if (x == Hud.slotX(4) && y == Hud.SLOT_Y) { enzymes += now(); if (enzymesShow) enzymesAt = clock.now; return }
        for (n in listOf(2, 6, 7)) if (x == Hud.slotX(n) && y == Hud.SLOT_Y) { items += Triple(n, now(), place); if (n !in emptySlots) itemAt[n] = clock.now; if (n == 6 && n !in emptySlots && ++dice == goodDie) fieldBoostAt = clock.now; return }
        if (!menu && garden.click(x, y)) return
        if (x == Camera.MENU_X && y == Camera.MENU_Y) { menu = !menu; question = false }
        else if (menu && !question && y == 205) question = true
        else if (question && y == 349) { question = false; menu = false; respawns++; garden.field = ""; hideCannon = maxOf(0, hideCannon - 1); place = if (claimed) Place.HIVE else Place.SPAWN; along = ours.toDouble(); signFrom = clock.now + respawnSignMs * 1_000_000; converting = false; if (looked) { looked = false; earlyMachines-- }; heading = if (awayAfterRespawn) 4 else 0 }
    }
    override fun drag(x1: Int, y1: Int, x2: Int, y2: Int, ms: Long) = garden.drag(x1, y1)
    override fun wheel(x: Int, y: Int, notches: Int) = garden.wheel(notches)
    override fun hold(x: Int, y: Int, down: Boolean) { holding = down }
    var classic = false // the menu shows the camera setting, on Classic
    private val cameraRow by lazy { javax.imageio.ImageIO.read(javaClass.getResource("/camera/classic-english.png")) }
    var dips = false // the capacity drops for 3 of every 5 seconds in the field, and the bag looks full
    var health = 1.0 // below 1 the game shows the health bar; at 0 we are back at the spawn without the bag
    var stick = false
    val glitters = ArrayList<Long>() // slot 5
    var glitterTaps = 0
    val enzymes = ArrayList<Long>() // slot 4
    var enzymesShow = true
    /** Slots 2, 6 (field dice) and 7: when and where they were tapped. */
    val items = ArrayList<Triple<Int, Long, Place>>()
    val emptySlots = HashSet<Int>()
    private val itemAt = HashMap<Int, Long>()
    var dice = 0
    var goodDie = 0 // the die that boosts our field
    var iconOf = "pinetree" // whose boost the icon shows
    private var fieldBoostAt = Long.MIN_VALUE / 2
    var hideIcon = false
    private val icons = HashMap<String, List<String>>()
    fun boostField() { fieldBoostAt = clock.now }
    private val boostIcon get() = icons.getOrPut(iconOf) { javaClass.getResource("/fields_boosted.txt")!!.readText().trim().lines().drop(1).chunked(28).first { it[0] == iconOf }.drop(1) }
    val snowflakes = ArrayList<Long>() // slot 3, in milliseconds
    var snowflakesShow = false // the slot goes dark after a tap
    var snowflakeAt = Long.MIN_VALUE / 2
    var leaderConverts = false
    var saidHoney = 0
    override fun makingHoney() { check(converting); saidHoney++ }
    override fun leaderMakesHoney() = leaderConverts
    private var enzymesAt = Long.MIN_VALUE / 2
    var refuseGlitter = 0
    private var glitterAt = Long.MIN_VALUE / 2
    private var refusedAt = Long.MIN_VALUE / 2
    var dropped = false // the game let go of the fingers and ignores them until they are pressed again
    var walkedByTouch = false
    var ring: Ring? = Ring.SMALL // the stick the game shows after a touch
    private val circle by lazy { ring?.let { r -> (0 until 960 * 540).filter { kotlin.math.hypot(it % 960.0 - r.x, it / 960 - r.y.toDouble()) in r.radius - 2.0..r.radius + 2.0 } }?.toIntArray() ?: IntArray(0) }
    override fun stick(ring: Ring?) {
        check(ring == null || holding && ring == this.ring) { "touches $ring, the stick is at ${this.ring}" }
        if (ring != null && !stick) dropped = false
        stick = ring != null
    }
    override fun releaseAll() { held.clear(); holding = false; stick = false }
    override fun ageMs() = garden.ageMs

    private val signs = Sign.entries.associateWith { s -> javaClass.getResourceAsStream("/signs/${s.file}.txt")!!.reader().readLines() }
    private val px = IntArray(960 * 540)
    override fun frame(): Frame {
        px.fill(0xFF101010.toInt())
        if (popup) { for (y in 28..106) for (x in 212..750) px[y * 960 + x] = 0xFF272930.toInt(); return Frame(960, 540, px, clock.now) }
        val button = 0xFF253776.toInt()
        if (question) for (y in 316..382) for (x in 191..465) px[y * 960 + x] = button
        else if (menu) for (y in 186..224) for (x in 785..905) px[y * 960 + x] = button
        if (menu && classic) cameraRow.let { r -> for (y in 0 until r.height) for (x in 0 until r.width) if (y + 150 < 540) px[(y + 150) * 960 + x + 60] = r.getRGB(x, y) }
        if (place == Place.HOME || menu || clock.now < visibleAt) return Frame(960, 540, px, clock.now)
        if (garden.paint(px)) return Frame(960, 540, px, clock.now)
        for (x in 475..532) for (y in 33..60) px[y * 960 + x] = 0xFFF0F0F0.toInt()
        for (x in 533..717) for (y in 33..57) px[y * 960 + x] = if (x - 533 < (if (place == Place.FIELD && dips && clock.now / 1_000_000_000 % 5 < 3) 1.0 else bag) * 185) 0xFF41FF86.toInt() else 0xFF6E6E6E.toInt()
        if (holding) for (i in circle) px[i] = 0xFFA0A0A0.toInt()
        if (health < 1) for (y in 36..56) for (x in 762..940) px[y * 960 + x] = when (x) { in 772..931 -> if (x - 774 < health * 157) 0xFFEC8F08.toInt() else 0xFF737676.toInt(); in 932..936 -> 0xFF141414.toInt(); else -> 0xFFB4C2C4.toInt() }
        if (sprinklers in errorAt && clock.now - slotAt < 3_000_000_000) firstSprinklerError?.invoke(px)
        if (clock.now - slotAt < 1_000_000_000) for (x in 285..300) for (y in 476..488) px[y * 960 + x] = -1
        if (clock.now - glitterAt < 840_000_000_000 || clock.now - refusedAt < 1_000_000_000) for (x in 533..548) for (y in 476..488) px[y * 960 + x] = -1
        else for (x in 517..563) for (y in 460..505) px[y * 960 + x] = 0xFFE0E8E4.toInt()
        for ((n, at) in itemAt) if (clock.now - at < 1_000_000_000) for (x in 0..15) for (y in 476..488) px[y * 960 + Hud.slotX(n) - 7 + x] = -1
        if (!hideIcon && clock.now - fieldBoostAt < 900_000_000_000) for (y in 0 until 27) for (x in 0 until 27) px[(80 + y) * 960 + 200 + x] = (boostIcon[y].substring(x * 6, x * 6 + 6).toIntOrNull(16) ?: 0xccb94e) or (0xFF shl 24)
        if (clock.now - snowflakeAt < 1_000_000_000) for (x in 409..424) for (y in 476..488) px[y * 960 + x] = -1
        if (clock.now - enzymesAt < 1_000_000_000) for (x in 471..486) for (y in 476..488) px[y * 960 + x] = -1
        else for (x in 455..501) for (y in 460..505) px[y * 960 + x] = 0xFFE0E8E4.toInt()
        if (boostMessage != "" && (place == Place.MACHINE && usedAt >= 0 && machine.startsWith("gtb") || clock.now - fieldBoostAt < 4_000_000_000)) for (y in 0 until 160) for (x in 0 until 320) px[(380 + y) * 960 + 640 + x] = message.getRGB(x, y)
        val sign = when {
            clock.now < hideSignUntil -> null
            place == Place.CANNON -> Sign.RED_CANNON
            place != Place.HIVE || !claimed && (besideHive || visitedSlot in takenHives) || claimed && (kotlin.math.abs(along - ours) > 0.35 || clock.now < signFrom) -> null
            !claimed -> if (claimedAt == Long.MAX_VALUE) Sign.CLAIM_HIVE else null
            converting -> Sign.STOP_MAKING
            bag > 0 || balloon > 0 -> Sign.MAKE_HONEY
            else -> Sign.COLLECT_POLLEN
        }
        if (sign != null) {
            val (x0, y0) = signs.getValue(sign)[0].split(" ").map(String::toInt)
            signs.getValue(sign).drop(1).forEachIndexed { j, row -> row.forEachIndexed { i, c ->
                px[(y0 + j) * 960 + x0 + i] = when (c) { '#' -> -1; '-' -> 0xFFC03020.toInt(); else -> 0xFF4B87C9.toInt() }
            } }
        }
        if (sign != null && sign != Sign.COLLECT_POLLEN || place == Place.MACHINE && !locked && machine != "" && earlyMachines == 0 && stepsOff == 0 && usedAt < 0 || place == Place.PATCH && garden.sign && garden.field != stray || place == Place.FIELD && near && stray in garden.growing) tapBox(px)
        if (place == Place.MACHINE && !locked && machine != "" && (earlyMachines > 0 || usedAt >= 0)) { if (earlyMachines > 0 && usedAt < 0) looked = true; for (y in 86..134) for (x in 331..631) px[y * 960 + x] = 0xFFC03020.toInt() }
        if (place == Place.HIVE) (if (!facingAway) (if (paleHive) 0.15 else 0.4) else if (openView) 0.08 else 0.0).let { part -> for (y in 150 until 290) for (x in 130 until 130 + (660 * part).toInt()) px[y * 960 + x] = 0xFFE6B41E.toInt() }
        if (place == Place.HIVE && facingAway && !openView) for (y in 280..400) for (x in 0..959) px[y * 960 + x] = 0xFFC88214.toInt()
        return Frame(960, 540, px, clock.now)
    }

    private val box = javaClass.getResourceAsStream("/signs/tapbox.txt")!!.reader().readLines()
    private fun tapBox(px: IntArray) = box.drop(1).forEachIndexed { j, row -> row.forEachIndexed { i, c ->
        px[(80 + j) * 960 + 324 + i] = if (c == 'o') 0xFF909095.toInt() else 0xFFEEEEF2.toInt()
    } }
}

/** Runs the macro for [minutes] of fake time, stops it like the Stop button, and checks that nothing stays held. */
fun FakeBeeSwarm.play(minutes: Int, trouble: () -> Unit = {}) {
    class Stop : InterruptedException()
    val end = clock.now + minutes * 60_000_000_000
    val watch: (Long) -> Unit = { if (clock.now > end) throw Stop() else trouble() }
    clock.ticks += watch
    val travel = Travel(clock, this, this) { }
    lateinit var host: ScriptHost
    host = ScriptHost(clock, this, this, Speed(28.0), { travel.gotoCannon(host) }, { }) { Buffs() }
    try { Macro(clock, this, this, this, host, tokenEyes) { bss.ahk.NatroVars.path(settings.getValue("HiveSlot").toInt(), 50, "Cannon") }.run() } catch (_: Stop) { releaseAll() }
    clock.ticks -= watch
}
