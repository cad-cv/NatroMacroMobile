// Listens to the phone's real power button. Android waits 300 ms for a double press, and any other key meanwhile makes it forget the press,
// also a key of the macro on its hidden display. PowerKey.lost finds those presses, so that Panel can do what Android did not.
package bss.daemon

import java.io.DataInputStream
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

/** [macroPressed]: did the macro press a key between these two times (System.nanoTime)? */
class PowerKey(private val now: () -> Long = System::nanoTime, private val macroPressed: (Long, Long) -> Boolean) {
    private var downAt = 0L
    private var upAt = 0L
    private var plain = false // a short press and nothing else, so not the assistant, a screenshot or a double press

    fun listen() = devices(Shell.run("getevent", "-lp")).also { check(it.isNotEmpty()) { "no power button found" } }.forEach { path ->
        thread(isDaemon = true, name = "power-key") {
            runCatching { DataInputStream(FileInputStream(path)).use { input ->
                val event = ByteArray(24) // struct input_event on 64 bits: time (16), type, code, value
                while (true) {
                    input.readFully(event)
                    val b = ByteBuffer.wrap(event).order(ByteOrder.nativeOrder())
                    if (b.getShort(16).toInt() == 1) key(b.getShort(18).toInt(), b.getInt(20) != 0)
                }
            } }.onFailure { say("ERROR no longer hears the power button: $it") }
        }
    }

    @Synchronized fun key(code: Int, down: Boolean) {
        val t = now()
        if (code != POWER) { plain = false; return }
        if (down) {
            if (downAt > upAt) return // the kernel repeats held keys
            plain = t - upAt > DOUBLE_NS || upAt == 0L
            downAt = t
        } else {
            upAt = t
            if (upAt - downAt > SHORT_NS) plain = false
        }
    }

    /** True once for each press that Android forgot because of the macro. */
    @Synchronized fun lost(): Boolean {
        if (!plain || upAt < downAt || now() - upAt < DOUBLE_NS + 100_000_000) return false
        plain = false
        return macroPressed(downAt, upAt + DOUBLE_NS)
    }

    /** Android did go to sleep. */
    @Synchronized fun forget() { plain = false }

    companion object {
        const val POWER = 116
        const val DOUBLE_NS = 300_000_000L
        const val SHORT_NS = 450_000_000L

        /** Paths of the real buttons in the output of "getevent -lp"; touch screens and made-up devices also claim to have a power key. */
        fun devices(list: String) = list.split(Regex("(?m)^(?=add device)")).filter { "KEY_POWER" in it && "BTN_TOUCH" !in it && "uinput" !in it }
            .mapNotNull { Regex("^add device \\d+: (/dev/input/event\\d+)").find(it)?.groupValues?.get(1) }
    }
}
