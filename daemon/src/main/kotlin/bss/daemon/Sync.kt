// Tad sync between accounts: the current boost, for every clone on this phone; Peers.kt passes it on to other phones.
// Also: the leading account is making honey, so others can use snowflakes. Entry points: Sync.now, set, tell, honey, leaderMakesHoney.
package bss.daemon

import bss.engine.Boost
import bss.engine.Field
import bss.engine.TadSync

object Sync {
    @Volatile var boost: Boost? = null
        private set
    /** Told about every new boost; set by the dashboard's server, which knows the other phones. */
    @Volatile var tell: (Boost) -> Unit = {}

    fun now(): Boost? = boost?.takeIf { it.until > seconds() }

    /** False if it is the boost we know: two phones that tell each other must not go on forever. */
    fun set(new: Boost): Boolean {
        synchronized(this) {
            val old = now()
            if (old != null && old.field == new.field && kotlin.math.abs(old.until - new.until) <= SAME) return false
            boost = new
        }
        say("tad sync: ${new.field} for ${left(new)} s")
        tell(new)
        return true
    }

    @Volatile private var honeyAt = Long.MIN_VALUE / 2
    @Volatile private var toldAt = Long.MIN_VALUE / 2
    /** Passes it on to the other phones; must not wait for them. */
    @Volatile var tellHoney: () -> Unit = {}

    /** Only true for a few seconds after the last news, so a phone that goes off does not cost all snowflakes. */
    fun leaderMakesHoney() = ms() - honeyAt < HONEY_MS

    /** From our own macro every second ([ours]), or from another phone. */
    fun honey(ours: Boolean) {
        if (!leaderMakesHoney()) say("tad sync: the leader makes honey")
        honeyAt = ms()
        if (ours && ms() - toldAt >= TELL_MS) { toldAt = ms(); tellHoney() }
    }

    /** Between phones the time left travels, because their clocks can differ. */
    fun line(b: Boost) = "sync ${b.field.replace(" ", "")} ${left(b)}"
    fun command(field: String, left: Long) { set(Boost(Field.named(field).name, seconds() + left.coerceIn(0, TadSync.SECONDS))) }

    fun left(b: Boost) = (b.until - seconds()).coerceAtLeast(0)
    private fun seconds() = System.currentTimeMillis() / 1000
    private fun ms() = System.nanoTime() / 1_000_000
    private const val HONEY_MS = 8000L
    private const val TELL_MS = 3000L
    private const val SAME = 30
}
