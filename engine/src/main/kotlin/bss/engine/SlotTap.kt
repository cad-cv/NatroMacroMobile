// One tap on a hotbar slot and the look if it did anything, without waiting: for items used while the macro walks on.
// Entry points: SlotTap.tap, answer.
package bss.engine

class SlotTap(private val clock: Clock, private val input: Input) {
    private var slot = 0
    private var at = Long.MIN_VALUE / 2
    private var dark = false
    private var red = false // a red message from before the tap tells nothing
    /** Waiting for the answer to the last tap. */
    var open = false
        private set
    val sinceMs get() = clock.ms() - at

    /** False without a tap while the slot is still dark from the last use. */
    fun tap(f: Frame, slot: Int): Boolean {
        if (Hud.slotUsed(f, slot)) return false
        this.slot = slot
        at = clock.ms(); dark = false; red = Hud.refused(f); open = true
        input.click(Hud.slotX(slot), Hud.SLOT_Y)
        return true
    }

    /** True if the item was used, false if not, null while nobody knows yet. */
    fun answer(f: Frame): Boolean? {
        if (!red && Hud.refused(f)) { open = false; return false } // the slot goes dark for that too
        if (Hud.slotUsed(f, slot)) dark = true
        if (sinceMs < ANSWER_MS) return null
        open = false
        return dark
    }

    private companion object { const val ANSWER_MS = 2000L }
}
