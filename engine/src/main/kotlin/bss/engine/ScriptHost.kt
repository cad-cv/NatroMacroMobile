// Connects the AHK interpreter to the phone: exact sleeps, and walking by distance instead of time.
package bss.engine

import bss.ahk.Host

/**
 * @param lateMs how long ago a change of [buffs] really happened when it is reported
 * @param buffs current buffs, or null while they cannot be read (then the plain speed is used, Natro's legacy mode)
 */
class ScriptHost(private val clock: Clock, private val input: Input, private val eyes: Eyes, var speed: Speed,
                 private val cannon: () -> Unit, private val log: (String) -> Unit, private val lateMs: Long = 0, private val buffs: () -> Buffs?) : Host {
    private val held = LinkedHashSet<String>()

    override fun nanos() = clock.nanos()
    override fun sleepUntil(at: Long) {
        // Stationary is a ten-second Sleep. Watch through long rests without moving a script's deadline
        // or interrupting the short holds and gaps used for key taps.
        while (watch != null && at - clock.nanos() > WATCH_NS) {
            rest(clock.nanos() + WATCH_NS)
            look(0.0, at)
        }
        rest(at)
    }

    /** A script can also walk by holding a key for some time. */
    private fun rest(at: Long) {
        val from = clock.nanos()
        clock.sleepUntil(at)
        if (aside == null) return
        val (right, forward) = heading() ?: return
        val studs = speedNow(0) * (clock.nanos() - from) / 1e9
        trail.move(right * studs, forward * studs, clock.nanos())
    }

    override fun gotoCannon() { forgetOwed(); cannon() }
    private val warned = HashSet<String>()
    override fun warn(message: String) { if (warned.add(message)) log("script: $message") }

    /** Asked before a script presses E, which could open a shop in the wrong place; it may throw to end the script. */
    var beforeE: (() -> Unit)? = null

    override fun key(key: String, down: Boolean) {
        if (down && key == "E") beforeE?.invoke()
        if (down) trail.key(key, clock.nanos())
        if (!(if (down) held.add(key) else held.remove(key))) return
        if (down && key in OPPOSITE && held.none { it != key && it in OPPOSITE }) waitForPicture()
        eyes.beat()?.let { changed[key] = it.count }
        input.key(key, down)
        if (down) when (key) { "PERIOD" -> turnOwed(1); "COMMA" -> turnOwed(-1); "E" -> forgetOwed() }
    }

    private val changed = HashMap<String, Long>() // the picture at the last press or release of each key
    override fun settle(key: String) = eyes.waitUntilSeen(clock, changed[key])

    // A game reads the keys once per picture, so a walk lasts a whole number of pictures: at 15 fps with haste a leg could be a tile too
    // long or too short, and that added up. Below 50 fps the walking keys therefore change right after a picture. Then the time between
    // two changes is the time that was really walked, and what a leg is short of is made up for by later ones.
    private var owedRight = 0.0 // studs, as seen through the camera
    private var owedForward = 0.0
    private fun forgetOwed() { owedRight = 0.0; owedForward = 0.0 }
    private fun turnOwed(steps: Int) = Spot(0, 0.0, 0.0, steps).toCamera(owedRight, owedForward).let { (r, f) -> owedRight = r; owedForward = f }

    /** The time between two pictures of a slow game in ns, 0 for a fast one. */
    private fun slow() = eyes.beat()?.period?.takeIf { it > FAST_NS }?.coerceAtMost(SLOWEST_NS) ?: 0L

    /** Waits until a new picture is there, unless one has just come. */
    private fun waitForPicture() {
        val period = slow()
        if (period == 0L) return
        val end = clock.nanos() + period * 2
        while (clock.nanos() < end && clock.nanos() - (eyes.beat() ?: return).at > JUST_NS) clock.sleepUntil(clock.nanos() + POLL_NS)
    }

    override fun walk(tiles: Double, hasteCap: Int) = stride(tiles * 4, hasteCap)

    private fun stride(way: Double, hasteCap: Int) {
        val along = heading()
        val target = if (along == null) way else maxOf(way / 2, way + owedRight * along.first + owedForward * along.second)
        fun early(v: Double) = if (along == null) 0.0 else minOf(v * slow() / 2e9, target / 2) // the nearest picture may come before the end
        var done = 0.0
        var counted = 0.0 // the part of it that the trail knows
        var t = clock.nanos()
        var v = speedNow(hasteCap)
        var walked = 0L // ns in this walk
        fun follow(now: Long) {
            if (aside == null) return
            // Patterns with a haste cap walk further than they say; the trail follows the character.
            val real = (done - counted) * if (hasteCap == 0) 1.0 else speedNow(0) / v
            heading()?.let { (right, forward) -> trail.move(right * real, forward * real, now) }
            counted = done
        }
        while (done < target - early(v)) {
            if (eyes.ageMs() > STALL_MS) {
                done -= v * minOf(eyes.ageMs() * 1_000_000, walked) / 1e9 // it stood still since the last picture
                waitForGame(); t = clock.nanos(); v = speedNow(hasteCap); continue
            }
            // Sleep in short steps, the last one exactly as long as the rest of the way needs.
            val step = minOf(STEP_NS, ((target - early(v) - done) / v * 1e9).toLong().coerceAtLeast(0) + 1)
            clock.sleepUntil(t + step)
            val now = clock.nanos()
            val next = speedNow(hasteCap)
            done += (v + next) / 2 * (now - t) / 1e9
            if (next != v) done += (next - v) * minOf(lateMs * 1_000_000, walked) / 1e9 // the new speed was there before it was seen
            walked += now - t
            v = next
            t = now
            follow(now)
            // Looking takes some milliseconds of walking. After a step aside this walk goes on where it stopped.
            if (done < target && look(target - done) { at -> done += v * (at - t) / 1e9; follow(at) }) { t = clock.nanos(); v = speedNow(hasteCap); walked = 0 }
        }
        if (along == null || slow() == 0L) return
        waitForPicture()
        done += v * (clock.nanos() - t) / 1e9
        follow(clock.nanos())
        owedRight += along.first * (way - done)
        owedForward += along.second * (way - done)
    }

    /** Asked while walking or resting, at most five times a second; it may throw to end the walk. Call [letGo] after that. */
    var watch: (() -> Unit)? = null
    private var watched = 0L

    /** Asked after [watch], and only when a pause does not harm the script: where to step aside to, or null. Needs [trail] to be started. */
    var aside: ((Leg) -> Aside?)? = null
    val trail = Trail()
    /** Stepping aside right now; [watch] is still asked. */
    var away = false
        private set

    /** True if we stepped aside. [left] studs of this walk are still to go; [until] is when a resting script goes on; [stopped] hears when the keys went up. */
    private fun look(left: Double, until: Long? = null, stopped: (Long) -> Unit = {}): Boolean {
        val w = watch ?: return false
        if (clock.nanos() - watched < WATCH_NS) return false
        watched = clock.nanos()
        w()
        val ask = aside ?: return false
        if (away || held.any { it !in OPPOSITE } || until != null && held.isNotEmpty()) return false
        val reach = if (until == null) Double.MAX_VALUE else ((until - clock.nanos()) / 1e9 - SPARE_S) * speedNow(0) / 2
        val (right, forward) = heading() ?: Pair(0.0, 0.0)
        stepAside(ask(Leg(right, forward, left, reach)) ?: return false, stopped)
        return true
    }

    /** Lets go of the script's keys, walks there and exactly the same way back, and presses them again. If [watch] ends it, they stay up. */
    private fun stepAside(to: Aside, stopped: (Long) -> Unit) {
        val keys = held.toList()
        keys.forEach { input.key(it, false) }
        stopped(clock.nanos()) // still with the keys of the script, for the direction
        held.clear()
        away = true
        try {
            val legs = to.legs()
            for ((k, studs) in legs) leg(k, studs)
            for ((k, studs) in legs.asReversed()) leg(k.map(OPPOSITE::getValue), studs)
        } finally { away = false }
        keys.forEach { key(it, true) }
    }

    private fun leg(keys: List<String>, studs: Double) {
        keys.forEach { key(it, true) }
        try { stride(studs, 0) } finally { keys.forEach { key(it, false) } }
    }

    /** Right and forward, of length 1, or null if the held keys do not move us. */
    private fun heading(): Pair<Double, Double>? {
        fun way(plus: String, minus: String) = (if (plus in held) 1.0 else 0.0) - (if (minus in held) 1.0 else 0.0)
        val right = way("D", "A")
        val forward = way("W", "S")
        val length = kotlin.math.hypot(right, forward)
        return if (length == 0.0) null else Pair(right / length, forward / length)
    }

    /** Releases every key that a script left down. */
    fun letGo() { held.toList().forEach { key(it, false) }; forgetOwed() }

    private fun speedNow(hasteCap: Int) = speed.now(buffs() ?: Buffs(), hasteCap)

    /** The game stopped drawing: let go, wait, and press the same keys again. */
    private fun waitForGame() {
        val keys = held.toList()
        val from = clock.ms()
        keys.forEach { input.key(it, false) }
        while (eyes.ageMs() > STALL_MS) {
            if (clock.ms() - from > GIVE_UP_MS) { held.clear(); throw GameStalled("no new picture for ${GIVE_UP_MS / 1000} s") }
            clock.sleep(20)
        }
        log("game stood still for ${clock.ms() - from} ms")
        keys.forEach { input.key(it, true) }
    }

    private companion object {
        const val WATCH_NS = 200_000_000L
        const val STEP_NS = 25_000_000L
        const val STALL_MS = 300L
        const val SLOWEST_NS = 150_000_000L // period between pictures that a walk still waits for
        const val FAST_NS = 20_000_000L
        const val JUST_NS = 4_000_000L
        const val POLL_NS = 1_000_000L
        const val GIVE_UP_MS = 10_000L // the other instance loading a game can take seconds
        const val SPARE_S = 0.5 // back this long before a resting script goes on
        val OPPOSITE = mapOf("W" to "S", "S" to "W", "A" to "D", "D" to "A")
    }
}

/** What a script is doing as seen through the camera: its direction ([right], [forward]; both 0 at rest), the studs [left] of this walk, and how
    far away we may go to be back in time. */
class Leg(val right: Double, val forward: Double, val left: Double, val reach: Double)

/** A step aside in studs, as seen through the camera. */
class Aside(val right: Double, val forward: Double) {
    /** The keys only know eight directions: first the part along a diagonal, then the rest straight on. */
    fun legs(): List<Pair<List<String>, Double>> {
        val side = if (right < 0) "A" else "D"
        val ahead = if (forward < 0) "S" else "W"
        val a = kotlin.math.abs(right)
        val b = kotlin.math.abs(forward)
        return listOf(listOf(ahead, side) to minOf(a, b) * kotlin.math.sqrt(2.0), listOf(if (a > b) side else ahead) to kotlin.math.abs(a - b))
            .filter { it.second >= SHORT }
    }
    /** The way there. */
    val length get() = legs().sumOf { it.second }

    private companion object { const val SHORT = 1.5 } // studs; a shorter key press can fall between two pictures of the game
}

class GameStalled(message: String) : Exception(message)
