// While the leading account makes honey, this one uses a snowflake from the hotbar every few seconds: their buff helps everybody on the server.
// Settings: SnowflakeSlot, SnowflakeSecs. Entry point: Snowflakes.look, called again and again in the field and at the hive.
package bss.engine

class Snowflakes(private val clock: Clock, private val input: Input, private val session: Session) {
    private var tapped = Long.MIN_VALUE / 2
    private var on = false

    fun look(f: Frame) {
        val slot = session.setting("SnowflakeSlot")?.toIntOrNull() ?: return
        val wanted = session.leaderMakesHoney()
        if (wanted != on) { on = wanted; session.status(if (on) "using snowflakes while the leader makes honey" else "no more snowflakes; the leader is done") }
        val every = ((session.setting("SnowflakeSecs")?.toDoubleOrNull() ?: 3.0) * 1000).toLong()
        if (!on || clock.ms() - tapped < every || Hud.slotUsed(f, slot)) return
        tapped = clock.ms()
        input.click(Hud.slotX(slot), Hud.SLOT_Y)
    }
}
