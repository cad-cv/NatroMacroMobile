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
            clock.sleepUntil(clock.nanos() + WATCH_NS)
            look()
        }
        clock.sleepUntil(at)
    }
    override fun gotoCannon() = cannon()
    private val warned = HashSet<String>()
    override fun warn(message: String) { if (warned.add(message)) log("script: $message") }

    /** Asked before a script presses E, which could open a shop in the wrong place; it may throw to end the script. */
    var beforeE: (() -> Unit)? = null

    override fun key(key: String, down: Boolean) {
        if (down && key == "E") beforeE?.invoke()
        if (if (down) held.add(key) else held.remove(key)) input.key(key, down)
    }

    override fun walk(tiles: Double, hasteCap: Int) {
        val target = tiles * 4 // studs
        var done = 0.0
        var t = clock.nanos()
        var v = speedNow(hasteCap)
        var walked = 0L // ns in this walk
        while (done < target) {
            if (eyes.ageMs() > STALL_MS) {
                done -= v * minOf(eyes.ageMs() * 1_000_000, walked) / 1e9 // it stood still since the last picture
                waitForGame(); t = clock.nanos(); v = speedNow(hasteCap); continue
            }
            // Sleep in short steps, the last one exactly as long as the rest of the way needs.
            val step = minOf(STEP_NS, ((target - done) / v * 1e9).toLong() + 1)
            clock.sleepUntil(t + step)
            val now = clock.nanos()
            val next = speedNow(hasteCap)
            done += (v + next) / 2 * (now - t) / 1e9
            if (next != v) done += (next - v) * minOf(lateMs * 1_000_000, walked) / 1e9 // the new speed was there before it was seen
            walked += now - t
            v = next
            t = now
            if (done < target) look()
        }
    }

    /** Asked while walking or resting, at most five times a second; it may throw to end the walk. Call [letGo] after that. */
    var watch: (() -> Unit)? = null
    private var watched = 0L

    private fun look() {
        val w = watch ?: return
        if (clock.nanos() - watched < WATCH_NS) return
        watched = clock.nanos()
        w()
    }

    /** Releases every key that a script left down. */
    fun letGo() { held.toList().forEach { key(it, false) } }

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
        const val GIVE_UP_MS = 10_000L // the other instance loading a game can take seconds
    }
}

class GameStalled(message: String) : Exception(message)
