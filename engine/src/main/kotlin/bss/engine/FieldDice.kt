// Rolls field dice from the hotbar until the field we gather in is boosted, as Natro does (nm_fieldBoostDice), and again when the boost is over.
// A die boosts a random field, so this can take many: DiceLimit is the most in 15 minutes. Settings: DiceSlot, DiceLimit; DiceSince and DiceUsed survive a restart.
// Entry point: FieldDice.look, called again and again while walking the pattern.
package bss.engine

class FieldDice(private val clock: Clock, input: Input, private val session: Session) {
    private val tap = SlotTap(clock, input)
    private var looked = Long.MIN_VALUE / 2
    private var bare = 0 // looks in a row without the field's boost
    private var rolled = 0 // since the last boost
    private var unseen = 0 // rolls in a row that did not show
    private var said = false // that the limit is reached

    private fun number(name: String) = session.setting(name)?.toLongOrNull() ?: 0

    /** A new visit: what was seen in another field does not count. */
    fun arrive() { bare = 0; rolled = 0 }

    fun look(f: Frame, field: String) {
        val slot = session.setting("DiceSlot")?.toIntOrNull() ?: return
        if (tap.open) {
            when (tap.answer(f)) {
                null -> return
                true -> unseen = 0
                false -> if (++unseen >= TRIES) { unseen = 0; session.save("DiceUsed", "$NONE_LEFT"); said = true; session.note("the field dice do not work (none left?); trying again in 15 minutes") }
            }
        }
        if (clock.ms() - looked < LOOK_MS) return
        looked = clock.ms()
        if (BuffReader.covered(f)) return
        if (BuffIcons.boosted(f, field)) {
            if (rolled > 0) session.note("field dice: $field is boosted after $rolled ${if (rolled == 1) "die" else "dice"}")
            bare = 0; rolled = 0
            return
        }
        if (++bare < LOOKS) return
        if (session.now() - number("DiceSince") !in 0 until TadSync.SECONDS) { session.save("DiceSince", "${session.now()}"); session.save("DiceUsed", "0"); said = false }
        val used = number("DiceUsed")
        if (used >= (session.setting("DiceLimit")?.toLongOrNull() ?: LIMIT)) {
            if (!said) { said = true; session.note("field dice: the limit for these 15 minutes is used up; going on later") }
            return
        }
        if (!tap.tap(f, slot)) return
        session.save("DiceUsed", "${used + 1}") // before the answer: a tap may always have used one
        if (rolled++ == 0) session.note("rolling field dice for $field")
        bare = 0
    }

    companion object {
        const val LIMIT = 20L
        private const val NONE_LEFT = 1_000_000L
        private const val LOOK_MS = 1000L
        private const val LOOKS = 3 // one look can miss the icon; also the time the game takes to show it after a roll
        private const val TRIES = 3
    }
}
