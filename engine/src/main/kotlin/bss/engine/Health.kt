// Notices that our character died in a field, from the health bar at the top right, which the game shows only while hurt.
// Main entry points: Health.read (one picture) and Health.died (called again and again while gathering).
package bss.engine

/** Ends a pattern because the character died: it stands at the spawn now. */
class Died : Exception()

class Health {
    private var last: Double? = null
    private var goneAt = 0L
    private var missing = 0

    /** True once a low bar has been gone for a moment. Healing takes the bar through its upper part before it goes. */
    fun died(f: Frame, now: Long): Boolean {
        val level = read(f)
        if (level != null) { last = level; missing = 0; return false }
        if ((last ?: 1.0) > LOW) return false
        // A long gap between two misses (popup, recentering or lag) is not sustained evidence.
        if (++missing == 1) goneAt = now
        return missing >= 3 && now - goneAt >= GONE_MS
    }

    companion object {
        private const val LOW = 0.7 // two beetles can take the rest between two looks
        private const val GONE_MS = 1500L
        private const val LEFT = 774
        private const val RIGHT = 930
        private const val BORDER = 934
        private val ROWS = 42..50 step 4

        /** 0.0 to 1.0, or null without a bar. It goes from green over yellow to red; the rest is grey, or reddish while the screen flashes. */
        fun read(f: Frame): Double? {
            fun filled(x: Int) = f[x, 46].let { maxOf(it.r, it.g, it.b) - minOf(it.r, it.g, it.b) > 120 && it.b < 100 }
            // A scene of one bright color has neither the dark border nor this plain filling from top to bottom.
            fun plain(x: Int) = listOf<(Int) -> Int>({ it.r }, { it.g }, { it.b }).all { c -> ROWS.maxOf { c(f[x, it]) } - ROWS.minOf { c(f[x, it]) } <= 12 }
            fun light(x: Int, y: Int) = f[x, y].let { it.r + it.g + it.b }
            if (!filled(LEFT) || ROWS.any { light(BORDER, it) + 45 >= minOf(light(RIGHT - 2, it), light(BORDER + 4, it)) }) return null
            if ((LEFT + 2..RIGHT - 2 step 6).count { !plain(it) } > 4) return null
            return (LEFT..RIGHT).count(::filled) / (RIGHT - LEFT + 1.0)
        }
    }
}
