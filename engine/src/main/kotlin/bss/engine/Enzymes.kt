// Uses enzymes from the hotbar every few minutes while a boost is on, in the boosted field and at the hive, because they also make honey faster.
// Settings: EnzymesSlot, EnzymesMins; LastEnzymes survives a restart. Entry points: Enzymes.look (while walking the pattern), use (at the hive).
package bss.engine

class Enzymes(private val clock: Clock, private val input: Input, private val session: Session) {
    private var tapped = Long.MIN_VALUE / 2
    private var open = false // waiting for the slot to go dark after the last tap
    private var unseen = 0 // taps in a row that did not show

    private fun slot() = session.setting("EnzymesSlot")?.toIntOrNull()
    private fun due() = slot() != null && TadSync.role(session::setting) != "Off" && session.boost() != null &&
        session.now() - (session.setting("LastEnzymes")?.toLongOrNull() ?: 0) >= (session.setting("EnzymesMins")?.toDoubleOrNull() ?: 10.0) * 60

    /** Called again and again; never waits. True while it needs more looks. [field]: where we are, null at the hive. */
    fun look(f: Frame, field: String?): Boolean {
        val slot = slot() ?: return false
        if (!open) {
            if (!due() || field != null && session.boost()?.field != field || clock.ms() - tapped < AGAIN_MS || Hud.slotUsed(f, slot)) return false
            tapped = clock.ms()
            open = true
            input.click(Hud.slotX(slot), Hud.SLOT_Y)
            return true
        }
        if (Hud.slotUsed(f, slot)) done("used enzymes")
        else if (clock.ms() - tapped > ANSWER_MS) {
            open = false
            // Every tap may have used one, so it does not go on tapping.
            if (++unseen >= TRIES) done("could not see if the enzymes worked") else session.status("the enzymes did not work; trying again")
        }
        return open
    }

    private fun done(text: String) {
        open = false
        unseen = 0
        session.save("LastEnzymes", "${session.now()}")
        session.status(text)
    }

    /** At the hive: the slot is dark for only a second, so this looks more often than the honey needs. */
    fun use(eyes: Eyes) {
        while (eyes.clearFrame(clock)?.takeIf(Hud::visible)?.let { look(it, null) } == true) clock.sleep(150)
    }

    private companion object {
        const val AGAIN_MS = 8000L
        const val ANSWER_MS = 3000L
        const val TRIES = 2
    }
}
