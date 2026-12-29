// Extends the boost of the leading account's field: with a minute left it uses a glitter from the hotbar, which starts the 15 minutes again.
// Once per boost: a glitter cools down for 15 minutes. Setting: GlitterSlot. Entry points: Glitter.due, look (while walking the pattern), use (just arrived), restart (new boost).
package bss.engine

class Glitter(private val clock: Clock, private val input: Input, private val eyes: Eyes, private val session: Session) {
    private var used = false // for this boost
    private var tapped = Long.MIN_VALUE / 2
    private var left = LEFT // seconds of the boost at which the glitter is due
    private var open = false // waiting for the game's answer to the last tap

    fun restart() { used = false; open = false }

    /** The boost that needs a glitter now, or null. */
    fun due(): Boost? = if (ready()) session.boost()?.takeIf { it.until - session.now() in 1..left } else null

    /** A boost this short is still worth the way to the field if a glitter can extend it. */
    fun worth(b: Boost) = b.until - session.now() >= if (ready()) WAY else TadSync.WORTH

    private fun slot() = session.setting("GlitterSlot")?.toIntOrNull()
    private fun ready() = TadSync.role(session::setting) == "Lead" && slot() != null && !used

    /** Called again and again in the field; never waits, so the pattern goes on. */
    fun look(f: Frame, field: String) {
        val slot = slot() ?: return
        if (!open) {
            if (due()?.field != field || clock.ms() - tapped < AGAIN_MS || Hud.slotUsed(f, slot)) return
            tapped = clock.ms()
            open = true
            input.click(Hud.slotX(slot), Hud.SLOT_Y)
            return
        }
        val waited = clock.ms() - tapped
        // The slot also goes dark for a second if the game refuses. After that it only stays dark while the item cools down.
        if (Messages.boosted(f) == field || waited in COOLING_MS..ANSWER_MS && Hud.slotUsed(f, slot)) {
            open = false
            used = true
            session.status("used a glitter in $field; 15 more minutes")
            session.boosted(Boost(field, session.now() - waited / 1000 + TadSync.SECONDS))
        } else if (waited > ANSWER_MS) {
            open = false
            session.status("the glitter did not work; trying again")
        }
    }

    /** Right after arriving, before anything else. */
    fun use(field: String) {
        while (due()?.field == field) { eyes.clearFrame(clock)?.takeIf(Hud::visible)?.let { look(it, field) }; clock.sleep(150) }
    }

    /** Going home soon: a glitter that comes due at the hive would call us away from a full bag, so it is used now. */
    fun leaving(field: String) {
        left = HOME
        try { use(field) } finally { left = LEFT }
    }

    companion object {
        private const val HOME = 180L // the way home, a full bag and the way back
        const val LEFT = 60L
        private const val WAY = 15L
        private const val AGAIN_MS = 8000L
        private const val COOLING_MS = 2500L
        private const val ANSWER_MS = 4000L
    }
}
