// Farming with the phone's own screen dark. Android has to stay awake, because its sleep stops the games; only the panel is switched off.
// The power button always means sleep: while a macro runs, Android is woken at once and the panel changes from lit to dark or back.
// Entry points: Panel.look (called again and again), Panel.set (the dashboard's button), AndroidPower.
package bss.daemon

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.PowerManager
import android.os.SystemClock
import android.view.Display
import android.view.InputDevice
import android.view.KeyEvent

/** What Panel needs from the phone. */
interface Power {
    /** Displays whose part of Android sleeps. The power button may put only the phone's own one ([MAIN]) to sleep. */
    fun asleep(): Set<Int>
    /** Wakes the phone's own display and [displays]. */
    fun wake(displays: Set<Int>)
    /** Does the panel show anything? It can be off while Android is awake. */
    fun lit(): Boolean
    /** False if Android refused, or if there was nothing to change. */
    fun panel(on: Boolean): Boolean

    companion object { const val MAIN = Display.DEFAULT_DISPLAY }
}

/** [farming]: is any macro or walking test on? Otherwise the power button is left alone. [woken]: called after each wake-up, to press held keys again. */
class Panel(private val phone: Power, private val farming: () -> Boolean, private val woken: () -> Unit,
            private val pause: (Long) -> Unit = Thread::sleep, private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    /** Should the panel be off? A daemon that died may have left it off. */
    @Volatile var dark = Power.MAIN !in phone.asleep() && !phone.lit()
        private set
    private var failures = 0
    private var retryAt = 0L

    /** Switches only the panel: nothing sleeps, and the phone does not lock. */
    @Synchronized fun set(on: Boolean) {
        if (on) return light()
        check(farming()) { "start the macro first; without it the power button does the same" }
        check(Power.MAIN !in phone.asleep()) { "the phone is asleep" }
        check(!phone.lit() || phone.panel(false)) { "this phone does not let its screen be switched off" }
        dark = true
        failures = 0
    }

    @Synchronized fun look() {
        val asleep = phone.asleep()
        if (!farming()) { if (dark && Power.MAIN !in asleep) light() else dark = false }
        else if (asleep.isNotEmpty()) { if (now() >= retryAt) wake(asleep) }
        else if (dark && phone.lit()) darken() // just woken, or Android changed the brightness, which switches the panel on again
        else failures = 0
    }

    private fun wake(asleep: Set<Int>) {
        pause(SETTLE_MS) // Android locks the phone while it falls asleep; waking it too early could leave it open
        phone.wake(asleep)
        for (i in 1..20) { if (phone.asleep().isEmpty()) break; pause(50) }
        val still = phone.asleep()
        if (Power.MAIN in asleep && Power.MAIN !in still) {
            dark = !dark
            say("power button: the screen goes ${if (dark) "dark" else "on"}, the macro goes on")
        }
        if (still.isNotEmpty()) return failed("ERROR cannot wake display ${still.joinToString()}; trying again every ${BACKOFF_MS / 1000} s")
        failures = 0
        woken()
    }

    private fun darken() {
        if (phone.panel(false)) { failures = 0; return }
        failed("ERROR this phone does not let its screen be switched off; leaving it on")
        if (failures >= TRIES) light()
    }

    private fun failed(what: String) {
        failures++
        if (failures == TRIES) say(what)
        if (failures >= TRIES) retryAt = now() + BACKOFF_MS
    }

    /** Never throws away the wish to see something: the panel is asked for even if it seems to be on. */
    private fun light() { dark = false; failures = 0; retryAt = 0; phone.panel(true) }

    @Synchronized fun close() { if (dark) light() }

    companion object {
        const val LOOK_MS = 250L
        const val SETTLE_MS = 500L
        const val TRIES = 5
        const val BACKOFF_MS = 10_000L
    }
}

/** [clones]: the ids of the hidden displays. */
class AndroidPower(private val clones: () -> List<Int>) : Power {
    private val power = FakeContext.getSystemService(PowerManager::class.java)
    private val screens = FakeContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    // Plain isInteractive() stays true while any display is awake, also a hidden one.
    private val awake = PowerManager::class.java.getMethod("isInteractive", Int::class.java)

    override fun asleep() = (clones() + Power.MAIN).filterNot { awake.invoke(power, it) as Boolean }.toSet()

    override fun wake(displays: Set<Int>) = (displays + Power.MAIN).forEach { display ->
        val at = SystemClock.uptimeMillis()
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP))
            Hidden.inject(KeyEvent(at, at, action, KeyEvent.KEYCODE_WAKEUP, 0, 0, -1, 0, 0, InputDevice.SOURCE_KEYBOARD), display)
    }

    override fun lit() = screens.getDisplay(Power.MAIN).state != Display.STATE_OFF

    override fun panel(on: Boolean) = Hidden.displayPower(Power.MAIN, on)
}
