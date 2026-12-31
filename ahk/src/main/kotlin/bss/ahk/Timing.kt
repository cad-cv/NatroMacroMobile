// Sends keys at the times a script means. Taps are held long enough for the game to see them, and that extra time is
// taken off the next sleep, so a cannon flight keeps the timing of the original file.
package bss.ahk

class Timing(private val host: Host, tapHoldMs: Int, tapGapMs: Int) {
    private val hold = tapHoldMs * 1_000_000L
    private val gap = tapGapMs * 1_000_000L
    private val downAt = LinkedHashMap<String, Long>()
    private val upAt = HashMap<String, Long>()
    /** Where the script should be in time. Real time may be ahead of it after taps; the next sleep catches up. */
    private var due = host.nanos()

    val held: Set<String> get() = downAt.keys

    fun send(actions: List<KeyAction>) = actions.forEachIndexed { i, it ->
        // Two walking keys go down together: waiting between them would walk a little the wrong way.
        if (it.down == true && it.key in MOVE && downAt.keys.none { k -> k in MOVE })
            actions.drop(i).takeWhile { a -> a.down == true && a.key in MOVE }.forEach { a -> rested(a.key) }
        if (it.down != false) down(it.key)
        if (it.down != true) up(it.key)
    }

    /** The game must notice that a key was up before it goes down again. */
    private fun rested(key: String) { if (key !in downAt) upAt[key]?.let { host.sleepUntil(it + gap); if (host.nanos() - it < RECENT) settle(key) } }

    private fun down(key: String) {
        if (key in downAt) return
        rested(key)
        host.key(key, true)
        downAt[key] = host.nanos()
    }

    private fun up(key: String) {
        val since = downAt[key] ?: return
        if (key !in MOVE) { host.sleepUntil(since + hold); settle(key) } // walking keys are timed by Walk, never stretch them
        host.key(key, false)
        downAt -= key
        upAt[key] = host.nanos()
    }

    /** Not while walking: the character would go further than the script says. */
    private fun settle(key: String) { if (downAt.keys.none { it in MOVE }) host.settle(key) }

    fun sleep(ms: Double) {
        if (ms <= 0) return
        due += (ms * 1e6).toLong()
        host.sleepUntil(due)
    }

    fun walk(tiles: Double, hasteCap: Int) {
        if (tiles > 0) host.walk(tiles, hasteCap)
        resync()
    }

    /** Forget time still owed: distance on the ground does not depend on it. */
    fun resync() { due = host.nanos() }

    fun releaseAll(): Set<String> {
        val left = downAt.keys.toSet()
        left.forEach { host.key(it, false) }
        downAt.clear()
        return left
    }

    private companion object {
        val MOVE = setOf("W", "A", "S", "D")
        const val RECENT = 500_000_000L
    }
}
