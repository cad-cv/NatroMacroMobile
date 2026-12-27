// The whole loop in a fake Bee Swarm on a fake clock: hives, cannon, field, bag, and trouble (PLAN.md 8b).
package bss.engine

import bss.ahk.NatroVars
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shows real sign templates on a painted screen. Places are steps of the story, not coordinates. */
private class FakeBeeSwarm(val clock: FakeClock) : Input, Eyes, Session {
    enum class Place { HOME, SPAWN, HIVE, RAMP, CANNON, FIELD, MACHINE, LOST }
    val held = LinkedHashSet<String>()
    val statuses = ArrayList<String>()
    val settings = HashMap<String, String>(mapOf("FieldName1" to "Pine Tree", "FieldUntilMins1" to "2", "HiveSlot" to "3"))
    var place = Place.HOME
    var bag = 0.0
    var honey = 0
    var joins = 0
    var respawns = 0
    var ignoreJoins = 0 // Roblox sometimes stays on its home screen
    var takenHives = emptySet<Int>()
    var hideCannon = 0
    var claimed = false
    var converting = false
    var holding = false
    private var visibleAt = Long.MAX_VALUE
    private var signAt = Long.MAX_VALUE
    private var menu = false
    private var question = false
    var popup = false
    var claimSeconds = 0 // how long the game takes to hand over a hive
    private var claimedAt = Long.MAX_VALUE
    var ignoredTaps = 0

    fun appear(seconds: Int) { visibleAt = clock.now + seconds * 1_000_000_000L }

    init {
        clock.ticks += { ns ->
            if (clock.now > claimedAt) { claimedAt = Long.MAX_VALUE; claimed = true }
            if (place == Place.FIELD && holding) bag = minOf(1.0, bag + ns / 1e9 * 0.012)
            if (converting) { bag = maxOf(0.0, bag - ns / 1e9 * 0.1); if (bag == 0.0) { converting = false; honey++ } }
            if ("D" in held && place == Place.RAMP && clock.now > signAt) if (hideCannon > 0) signAt = Long.MAX_VALUE else place = Place.CANNON
        }
    }

    override fun setting(name: String) = settings[name]
    override fun save(name: String, value: String) { settings[name] = value }
    override fun now() = 1_800_000_000 + clock.now / 1_000_000_000
    override fun status(text: String) { statuses += text }
    override fun join() {
        joins++; claimed = false; heading = 0; place = Place.HOME; converting = false
        if (ignoreJoins > 0) ignoreJoins-- else { place = Place.SPAWN; visibleAt = clock.now + 20_000_000_000 }
    }

    /** Travel scripts are replaced by one marker walk each; the real files are covered by NatroFilesTest. */
    override fun script(folder: String, name: String) = when {
        folder == "patterns" -> File(System.getProperty("natro"), "patterns/$name.ahk").readText()
        name.startsWith("gtc") || name.startsWith("gtb") -> { machine = name; "nm_Walk(1, LeftKey)" }
        name.startsWith("gtf") -> "nm_Walk(1, FwdKey)\nnm_gotoCannon()\nSend \"{e down}\"\nSleep 100\nSend \"{e up}\"\nSleep 5000"
        else -> "nm_Walk(1, BackKey)"
    }

    var visitedSlot = 0
    private var machine = ""
    private var heading = 0 // camera, in steps of 45 degrees; 0 = towards the hives
    private val facingAway get() = heading.mod(8) == 4
    var awayAfterRespawn = false // Roblox picks one of the two on every respawn
    var earlyMachines = 0
    var offBy = 0 // steps between the landing and the machine
    private var usedAt = -1L
    private var stepsOff = 0
    private var looked = false
    var missMachines = 0
    val used = ArrayList<Pair<String, Long>>()
    override fun key(key: String, down: Boolean) {
        check(if (down) held.add(key) else held.remove(key)) { "$key twice" }
        if (!down) return
        when {
            key == "ESC" -> { menu = !menu; question = false }
            key == "PERIOD" -> heading++
            key == "COMMA" -> heading--
            place == Place.HIVE && heading.mod(8) != 0 && key in "WASD" -> place = Place.LOST
            key == "A" && place == Place.HIVE && machine != "" -> { place = Place.MACHINE; stepsOff = offBy; usedAt = -1; if (missMachines > 0) { missMachines--; machine = "" } }
            key == "E" && place == Place.MACHINE && machine != "" && earlyMachines > 0 -> error("pressed E during a cooldown")
            key == "E" && place == Place.MACHINE && machine != "" && usedAt < 0 && stepsOff == 0 -> { used += machine to now(); usedAt = clock.now }
            place == Place.MACHINE && stepsOff > 0 && key in "WASD" -> stepsOff--
            key == "E" && place == Place.CANNON -> place = Place.FIELD
            key == "E" && place == Place.HIVE && !claimed && visitedSlot !in takenHives -> if (claimSeconds == 0) claimed = true else claimedAt = clock.now + claimSeconds * 1_000_000_000L
            key == "E" && place == Place.HIVE && claimed && bag > 0 -> converting = true
            key == "W" && place == Place.SPAWN -> { visitedSlot = 3; place = Place.HIVE }
            key == "D" && place == Place.SPAWN -> { visitedSlot = 1; place = Place.HIVE }
            key == "W" && place == Place.HIVE && claimed -> { place = Place.RAMP; signAt = clock.now + 1_000_000_000 }
            key == "S" && place == Place.FIELD && !holding && bag > 0 -> place = Place.HIVE
        }
    }
    override fun click(x: Int, y: Int) {
        if (ignoredTaps > 0) { ignoredTaps--; return }
        if (menu && !question && y == 205) question = true
        else if (question && y == 349) { question = false; menu = false; respawns++; hideCannon = maxOf(0, hideCannon - 1); place = if (claimed) Place.HIVE else Place.SPAWN; converting = false; if (looked) { looked = false; earlyMachines-- }; heading = if (awayAfterRespawn) 4 else 0 }
    }
    override fun drag(x1: Int, y1: Int, x2: Int, y2: Int, ms: Long) = Unit
    override fun wheel(x: Int, y: Int, notches: Int) = Unit
    override fun hold(x: Int, y: Int, down: Boolean) { holding = down }
    override fun releaseAll() { held.clear(); holding = false }
    override fun ageMs() = 20L

    private val signs = Sign.entries.associateWith { s -> javaClass.getResourceAsStream("/signs/${s.file}.txt")!!.reader().readLines() }
    override fun frame(): Frame {
        val px = IntArray(960 * 540) { 0xFF101010.toInt() }
        if (popup) { for (y in 28..106) for (x in 212..750) px[y * 960 + x] = 0xFF272930.toInt(); return Frame(960, 540, px, clock.now) }
        val button = 0xFF253776.toInt()
        if (question) for (y in 316..382) for (x in 191..465) px[y * 960 + x] = button
        else if (menu) for (y in 186..224) for (x in 785..905) px[y * 960 + x] = button
        if (place == Place.HOME || menu || clock.now < visibleAt) return Frame(960, 540, px, clock.now)
        for (x in 475..532) for (y in 33..60) px[y * 960 + x] = 0xFFF0F0F0.toInt()
        for (x in 533..717) for (y in 33..57) px[y * 960 + x] = if (x - 533 < bag * 185) 0xFF41FF86.toInt() else 0xFF6E6E6E.toInt()
        val sign = when {
            place == Place.CANNON -> Sign.RED_CANNON
            place != Place.HIVE || !claimed && visitedSlot in takenHives -> null
            !claimed -> if (claimedAt == Long.MAX_VALUE) Sign.CLAIM_HIVE else null
            converting -> Sign.STOP_MAKING
            bag > 0 -> Sign.MAKE_HONEY
            else -> Sign.COLLECT_POLLEN
        }
        if (sign != null) {
            val (x0, y0) = signs.getValue(sign)[0].split(" ").map(String::toInt)
            signs.getValue(sign).drop(1).forEachIndexed { j, row -> row.forEachIndexed { i, c ->
                px[(y0 + j) * 960 + x0 + i] = when (c) { '#' -> -1; '-' -> 0xFFC03020.toInt(); else -> 0xFF4B87C9.toInt() }
            } }
        }
        if (sign != null && sign != Sign.COLLECT_POLLEN || place == Place.MACHINE && machine != "" && earlyMachines == 0 && stepsOff == 0 && usedAt < 0) tapBox(px)
        if (place == Place.MACHINE && machine != "" && (earlyMachines > 0 || usedAt >= 0)) { if (earlyMachines > 0 && usedAt < 0) looked = true; for (y in 86..134) for (x in 331..631) px[y * 960 + x] = 0xFFC03020.toInt() }
        if (place == Place.HIVE && facingAway) for (y in 280..400) for (x in 0..959) px[y * 960 + x] = 0xFFC88214.toInt()
        return Frame(960, 540, px, clock.now)
    }

    private val box = javaClass.getResourceAsStream("/signs/tapbox.txt")!!.reader().readLines()
    private fun tapBox(px: IntArray) = box.drop(1).forEachIndexed { j, row -> row.forEachIndexed { i, c ->
        px[(80 + j) * 960 + 324 + i] = if (c == 'o') 0xFF909095.toInt() else 0xFFEEEEF2.toInt()
    } }
}

class MacroTest {
    private class Stop : InterruptedException()
    private val clock = FakeClock()
    private val game = FakeBeeSwarm(clock)

    /** Runs the macro for [minutes] of fake time and checks that it ends with nothing held. */
    private fun play(minutes: Int, game: FakeBeeSwarm = this.game, trouble: () -> Unit = {}) {
        val clock = game.clock
        val end = clock.now + minutes * 60_000_000_000
        clock.ticks += { if (clock.now > end) throw Stop() else trouble() }
        val travel = Travel(clock, game, game) { }
        lateinit var host: ScriptHost
        host = ScriptHost(clock, game, game, Speed(28.0), { travel.gotoCannon(host) }, { }) { Buffs() }
        try { Macro(clock, game, game, game, host) { NatroVars.path(3, 50, "Cannon") }.run() } catch (_: Stop) { game.releaseAll() }
    }

    @Test fun farmsRoundAfterRound() {
        play(15)
        assertTrue("${game.honey} rounds; ${game.statuses}", game.honey >= 5)
        assertEquals("${game.statuses}", 1, game.joins)
        assertEquals("${game.statuses}", 0, game.respawns)
    }

    @Test fun joinsAgainWhenTheLinkIsIgnored() {
        game.ignoreJoins = 1
        play(10)
        assertEquals(2, game.joins)
        assertTrue(game.honey >= 1)
    }

    @Test fun takesAnotherHive() {
        game.takenHives = setOf(3)
        play(10)
        assertEquals("1", game.settings["HiveSlot"])
        assertTrue(game.honey >= 1)
    }

    @Test fun respawnsWhenTheCannonIsNotFound() {
        game.hideCannon = 1
        play(10)
        assertEquals(1, game.respawns)
        assertTrue("${game.statuses}", game.honey >= 1)
    }

    @Test fun visitsDispensersAndBoostersOnTime() {
        game.settings += mapOf("HoneyDisCheck" to "1", "BlueberryDisCheck" to "1", "FieldBooster1" to "Red", "FieldBooster2" to "Mountain")
        play(150)
        val times = game.used.groupBy({ it.first }, { it.second })
        assertEquals("${game.used}", setOf("gtc-honeydis", "gtc-blueberrydis", "gtb-red", "gtb-mountain"), times.keys)
        assertEquals(1, times["gtc-blueberrydis"]!!.size)
        assertTrue("$times", times["gtc-honeydis"]!!.size in 2..3 && times["gtc-honeydis"]!!.zipWithNext().all { (a, b) -> b - a in 3601..4300 })
        assertTrue("$times", times["gtb-red"]!!.size >= 2 && times["gtb-red"]!!.zipWithNext().all { (a, b) -> b - a > 2700 })
        assertTrue("$times", (times["gtb-red"]!! + times["gtb-mountain"]!!).sorted().zipWithNext().all { (a, b) -> b - a > 900 })
        assertTrue("still farms", game.honey >= 20)
    }

    @Test fun turnsTheCameraBackAfterARespawn() {
        game.awayAfterRespawn = true
        game.settings["HoneyDisCheck"] = "1"
        play(130)
        assertTrue("${game.used}", game.used.size in 2..3)
        assertEquals("${game.statuses}", 1, game.joins)
        assertTrue("${game.honey}", game.honey >= 20)
    }

    @Test fun comesBackLaterWhenItIsTooEarly() {
        game.settings["HoneyDisCheck"] = "1"
        game.earlyMachines = 1
        play(40)
        assertEquals("${game.statuses}", 1, game.used.size)
        assertEquals("${game.statuses}", 2, game.respawns) // one per visit
    }

    @Test fun aLostHiveMeansJoiningAgain() {
        game.hideCannon = 1
        var done = false
        play(20) { if (!done && "respawning" in game.statuses) { done = true; game.claimed = false } }
        assertTrue("${game.statuses}", game.joins >= 2 && game.honey >= 1)
    }

    @Test fun looksAroundWhenItLandsAStepOff() {
        game.settings["TreatDisCheck"] = "1"
        game.offBy = 3
        play(40)
        assertEquals("${game.statuses}", 1, game.used.size)
        assertTrue("used the Treat Dispenser" in game.statuses && game.respawns == 1)
    }

    @Test fun respawnsEvenIfRobloxMissesTaps() {
        game.hideCannon = 1
        game.ignoredTaps = 2
        play(10)
        assertEquals("${game.statuses}", 1 to 1, game.respawns to game.joins)
        assertTrue(game.honey >= 1)
    }

    @Test fun startsInTheMiddleOfAGame() {
        game.claimed = true
        game.awayAfterRespawn = true
        game.place = FakeBeeSwarm.Place.FIELD
        game.appear(5) // the pollen bar is covered for a moment
        play(10)
        assertEquals("${game.statuses}", 0 to 1, game.joins to game.respawns)
        assertTrue("claiming a hive" !in game.statuses && game.honey >= 1)
    }

    @Test fun startsWithRobloxsMenuStillOpen() {
        for (question in listOf(false, true)) {
            val game = FakeBeeSwarm(FakeClock())
            game.claimed = true
            game.place = FakeBeeSwarm.Place.HIVE
            game.appear(0)
            game.key("ESC", true); game.key("ESC", false)
            if (question) game.click(479, 205)
            play(10, game)
            assertEquals("${game.statuses}", 0 to 1, game.joins to game.respawns)
            assertTrue(game.honey >= 1)
        }
    }

    @Test fun waitsForASlowClaim() {
        for (seconds in listOf(3, 7, 12)) {
            val game = FakeBeeSwarm(FakeClock())
            game.claimSeconds = seconds
            play(10, game)
            if (seconds < 10) assertEquals("$seconds s: ${game.statuses}", 0, game.statuses.count { "taken" in it })
            assertEquals("3", game.settings["HiveSlot"])
            assertTrue(game.honey >= 1)
        }
    }

    @Test fun waitsWhileAMessageCoversTheSigns() {
        play(20) { game.popup = clock.now / 1_000_000_000 % 60 in 0..5 } // six seconds of every minute, at any point of the loop
        assertEquals("${game.statuses}", 0, game.statuses.count { "taken" in it })
        assertEquals("${game.statuses}", 1, game.joins)
        assertTrue("${game.honey} rounds, ${game.respawns} respawns", game.honey >= 6 && game.respawns <= 3)
    }

    @Test fun triesTwiceThenWaits() {
        game.settings["TreatDisCheck"] = "1"
        game.missMachines = 2
        play(50)
        assertEquals(emptyList<Any>(), game.used)
        assertEquals("${game.statuses}", 2, game.respawns)
        assertTrue("${game.statuses}", game.honey >= 5)
    }

    @Test fun rejoinsAfterADisconnectAtAnyMoment() {
        var next = clock.now + 47_000_000_000
        play(60) { if (clock.now > next) { next += 211_000_000_000; game.place = FakeBeeSwarm.Place.HOME } }
        assertTrue("${game.joins}", game.joins >= 10)
        assertTrue("${game.honey} rounds", game.honey >= 5)
    }
}
