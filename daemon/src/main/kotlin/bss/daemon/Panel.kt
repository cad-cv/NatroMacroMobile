// Farming with the phone's own screen dark. Android has to stay awake, because its sleep stops the games; only the panel is switched off.
// The power button always means sleep: while a macro runs, Android is woken at once and the panel changes from lit to dark or back.
// Entry points: Panel.look (called again and again), Panel.set (the dashboard's button), AndroidPower.
package bss.daemon

import android.os.PowerManager
import android.os.SystemClock
import android.view.Display
import android.view.InputDevice
import android.view.KeyEvent

/** What Panel needs from the phone. */
interface Power {
    /** Displays whose part of Android sleeps. The power button may put only the phone's own one ([MAIN]) to sleep. */
    fun asleep(): Set<Int>
    /** Wakes the phone's own display and [displays]. This also switches the panel on, a moment later. */
    fun wake(displays: Set<Int>)
    /** What the power button does: sleep and lock. */
    fun sleep()
    /** Switches only the panel; fails if the phone cannot do it. Android does not know about it, so nobody can ask whether it is lit. */
    fun panel(on: Boolean)

    companion object { const val MAIN = Display.DEFAULT_DISPLAY }
}

/** [farming]: is any macro or walking test on? Otherwise the power button is left alone. [woken]: called after each wake-up, to press held keys again. */
class Panel(private val phone: Power, private val farming: () -> Boolean, private val woken: () -> Unit, private val key: PowerKey,
            private val pause: (Long) -> Unit = Thread::sleep, private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    /** Should the panel be off? */
    @Volatile var dark = false
        private set
    private var failures = 0
    private var retryAt = 0L
    private var wokenAt = Long.MIN_VALUE / 2
    private var darkenedAt = Long.MIN_VALUE / 2

    /** A daemon that died may have left the panel off. */
    init { if (Power.MAIN !in phone.asleep()) runCatching { phone.panel(true) } }

    /** Switches only the panel: nothing sleeps, and the phone does not lock. */
    @Synchronized fun set(on: Boolean) {
        if (on) return light()
        check(farming()) { "start the macro first; without it the power button does the same" }
        check(Power.MAIN !in phone.asleep()) { "the phone is asleep" }
        runCatching { darken() }.onFailure { error("this phone does not let its screen be switched off: ${it.cause ?: it}") }
        dark = true
        failures = 0
    }

    @Synchronized fun look() {
        val asleep = phone.asleep()
        if (!farming()) { if (dark && Power.MAIN !in asleep) light() else dark = false }
        else if (asleep.isNotEmpty()) { key.forget(); if (now() >= retryAt) wake(asleep) }
        else if (key.lost()) { say("the power button was pressed together with a key of the macro"); phone.sleep() }
        else if (dark && now() - darkenedAt >= if (now() - wokenAt < WAKING_MS) 0 else AGAIN_MS) keepDark()
    }

    private fun wake(asleep: Set<Int>) {
        pause(SETTLE_MS) // Android locks the phone while it falls asleep; waking it too early could leave it open
        val left = phone.asleep()
        val byHand = Power.MAIN in asleep && Power.MAIN !in left // a second press came first: somebody wants to see the screen
        if (left.isNotEmpty()) phone.wake(left)
        for (i in 1..20) { if (phone.asleep().isEmpty()) break; pause(50) }
        val still = phone.asleep()
        if (Power.MAIN in asleep && Power.MAIN !in still) {
            dark = !dark && !byHand
            wokenAt = now()
            say("power button: the screen goes ${if (dark) "dark" else "on"}, the macro goes on")
        }
        if (still.isNotEmpty()) return failed("ERROR cannot wake display ${still.joinToString()}; trying again every ${BACKOFF_MS / 1000} s")
        failures = 0
        key.forget() // a press that woke the phone has done its work
        woken()
        if (dark) repeat(6) { keepDark(); pause(50) } // the panel comes on at some moment now; keep the flash short
    }

    private fun darken() { phone.panel(false); darkenedAt = now() }

    private fun keepDark() {
        val e = runCatching { darken() }.exceptionOrNull()
        if (e == null) { failures = 0; return }
        failed("ERROR this phone does not let its screen be switched off; leaving it on: ${e.cause ?: e}")
        if (failures >= TRIES) light()
    }

    private fun failed(what: String) {
        failures++
        if (failures == TRIES) say(what)
        if (failures >= TRIES) retryAt = now() + BACKOFF_MS
    }

    private fun light() { dark = false; failures = 0; retryAt = 0; runCatching { phone.panel(true) }.onFailure { say("ERROR cannot switch the screen on; press the power button twice: ${it.cause ?: it}") } }

    @Synchronized fun close() { if (dark) light() }

    companion object {
        const val LOOK_MS = 250L
        const val SETTLE_MS = 500L
        const val WAKING_MS = 3000L // how long after a wake-up Android may still switch the panel on
        const val AGAIN_MS = 5000L
        const val TRIES = 5
        const val BACKOFF_MS = 10_000L
    }
}

/** [clones]: the ids of the hidden displays. */
class AndroidPower(private val clones: () -> List<Int>) : Power {
    private val power = FakeContext.getSystemService(PowerManager::class.java)
    // Plain isInteractive() stays true while any display is awake, also a hidden one.
    private val awake = PowerManager::class.java.getMethod("isInteractive", Int::class.java)
    private val goToSleep by lazy { PowerManager::class.java.getMethod("goToSleep", Long::class.java, Int::class.java, Int::class.java) }

    override fun asleep() = (clones() + Power.MAIN).filterNot { awake.invoke(power, it) as Boolean }.toSet()

    override fun wake(displays: Set<Int>) = (displays + Power.MAIN).forEach { display ->
        val at = SystemClock.uptimeMillis()
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP))
            Hidden.inject(KeyEvent(at, at, action, KeyEvent.KEYCODE_WAKEUP, 0, 0, -1, 0, 0, InputDevice.SOURCE_KEYBOARD), display)
    }

    override fun sleep() { goToSleep.invoke(power, SystemClock.uptimeMillis(), 4, 0) } // 4: power button, so that the phone locks at once

    override fun panel(on: Boolean) = Hidden.panels(on)
}
