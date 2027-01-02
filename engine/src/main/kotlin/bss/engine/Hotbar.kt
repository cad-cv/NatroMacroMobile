// Uses items from the hotbar again and again: every slot has its own minutes until the next use, and where it may be used.
// Settings: HotbarWhile2-7 (Natro's names), HotbarMins2-7; LastHotkey2-7 survive a restart. Entry points: Hotbar.look (while walking the pattern), use (at the hive).
package bss.engine

class Hotbar(private val clock: Clock, input: Input, private val session: Session) {
    private val tap = SlotTap(clock, input)
    private var slot = 0
    private var unseen = 0 // taps in a row that did not show

    private fun due(field: Boolean): Int? = SLOTS.firstOrNull { n ->
        val on = session.setting("HotbarWhile$n")
        (on == "Always" || on == if (field) "Gathering" else "At Hive") && OTHERS.none { session.setting(it) == "$n" } &&
            session.now() - (session.setting("LastHotkey$n")?.toLongOrNull() ?: 0) >= (session.setting("HotbarMins$n")?.toDoubleOrNull() ?: MINUTES) * 60
    }

    /** Called again and again; never waits. True while it needs more looks. */
    fun look(f: Frame, field: Boolean): Boolean {
        if (!tap.open) {
            if (tap.sinceMs < if (unseen > 0) AGAIN_MS else 0) return false
            slot = due(field) ?: return false
            return tap.tap(f, slot)
        }
        when (tap.answer(f)) {
            null -> return true
            true -> done("used hotbar slot $slot")
            // Every tap may have used one, so it does not go on tapping.
            false -> if (++unseen >= TRIES) done("hotbar slot $slot did not react; trying again when it is due next") else session.note("hotbar slot $slot did not react; trying again")
        }
        return false
    }

    private fun done(text: String) {
        unseen = 0
        session.save("LastHotkey$slot", "${session.now()}")
        session.note(text)
    }

    /** At the hive: the slot is dark for only a second, so this looks more often than the honey needs. */
    fun use(eyes: Eyes) {
        while (eyes.clearFrame(clock)?.takeIf(Hud::visible)?.let { look(it, false) } == true) clock.sleep(150)
    }

    companion object {
        val SLOTS = 2..7
        const val MINUTES = 15.0
        /** A slot that one of these uses is theirs. */
        val OTHERS = listOf("DiceSlot", "GlitterSlot", "EnzymesSlot", "SnowflakeSlot", "CoolBreezeSlot")
        private const val AGAIN_MS = 8000L
        private const val TRIES = 2
    }
}
