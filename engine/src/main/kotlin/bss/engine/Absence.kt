// What happens to the game's timers while an account is not in the game: planters stop growing and the Wealth Clock's hour starts
// again. Entry points: Absence.restarted() when the app starts again, Absence.seen() while the game is on screen.
package bss.engine

class Absence(private val setting: (String) -> String?, private val save: (String, String) -> Unit) {
    private var away = true

    @Synchronized fun restarted() { away = true }

    /** [now] in Unix seconds. The first call after a restart moves the timers; later ones only note the time, once a minute.
        Returns the seconds the account was away, or null if it was not. */
    @Synchronized fun seen(now: Long): Long? {
        val last = setting(LAST)?.toLongOrNull()
        if (!away) {
            if (last == null || now - last !in 0 until EVERY) save(LAST, "$now")
            return null
        }
        away = false
        val gone = if (last == null) 0 else (now - last).coerceAtLeast(0) // never seen before: nothing to go by
        if (gone > 0) for (n in 1..Planters.SLOTS) {
            if (setting("PlanterName$n").let { it.isNullOrBlank() || it == "None" }) continue
            setting("PlanterHarvestTime$n")?.toLongOrNull()?.let { save("PlanterHarvestTime$n", "${it + gone}") }
        }
        save("LastClock", "$now")
        save(LAST, "$now")
        return gone
    }

    private companion object {
        const val LAST = "LastInGame"
        const val EVERY = 60L
    }
}
