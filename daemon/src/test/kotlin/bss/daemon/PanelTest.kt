// PC tests for the power button while farming, against a phone that behaves like Android 15.
package bss.daemon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelTest {
    private class Phone(vararg clones: Int) : Power {
        val sleeping = sortedSetOf<Int>()
        val all = clones.toSet() + Power.MAIN
        var on = true
        var refuses = false
        var wakes = true
        var tries = 0
        override fun asleep(): Set<Int> = sleeping.toSet()
        override fun wake(displays: Set<Int>) { tries++; if (wakes) { sleeping.clear(); on = true } }
        override fun lit() = on
        override fun panel(on: Boolean): Boolean { if (refuses || this.on == on) return false; this.on = on; return true }
        fun button() { sleeping += Power.MAIN; on = false }
    }

    private val phone = Phone(5, 6)
    private var farming = true
    private var time = 0L
    private var pressedAgain = 0
    private fun panel() = Panel(phone, { farming }, { pressedAgain++ }, { time += it }, { time })
    private fun Panel.looks(n: Int = 4) = repeat(n) { look(); time += Panel.LOOK_MS }

    @Test fun powerButtonTurnsThePanelOffAndOnAgain() {
        val p = panel()
        phone.button(); p.looks()
        assertTrue(p.dark && !phone.on && phone.sleeping.isEmpty())
        assertEquals(1, pressedAgain)
        phone.button(); p.looks()
        assertTrue(!p.dark && phone.on && phone.sleeping.isEmpty())
        assertEquals(2, pressedAgain)
    }

    @Test fun waitsForTheLockBeforeWaking() {
        val p = panel()
        phone.button(); p.look()
        assertTrue(time >= Panel.SETTLE_MS)
    }

    @Test fun staysDarkWhenAndroidLightsThePanel() {
        val p = panel()
        p.set(false)
        phone.on = true; p.looks(1)
        assertFalse(phone.on)
    }

    @Test fun leavesThePowerButtonAloneWithoutAMacro() {
        farming = false
        val p = panel()
        phone.button(); p.looks()
        assertEquals(setOf(Power.MAIN), phone.asleep())
        assertThrows(IllegalStateException::class.java) { p.set(false) }
    }

    @Test fun lightsUpWhenTheMacroOrTheDaemonStops() {
        var p = panel()
        p.set(false); farming = false; p.looks()
        assertTrue(phone.on && !p.dark)
        farming = true; p = panel()
        p.set(false); p.close()
        assertTrue(phone.on)
    }

    @Test fun aSleepingCloneIsWokenButDoesNotChangeThePanel() {
        val p = panel()
        p.set(false); phone.sleeping += 5; phone.wakes = true; p.looks()
        assertTrue(p.dark && !phone.on && phone.sleeping.isEmpty())
    }

    @Test fun aPhoneThatRefusesStaysLit() {
        val p = panel()
        phone.refuses = true
        assertThrows(IllegalStateException::class.java) { p.set(false) }
        assertFalse(p.dark)
        phone.button(); p.looks(10)
        assertTrue(phone.on && !p.dark)
        phone.button(); p.looks(1)
        assertTrue("the next press is answered at once", phone.sleeping.isEmpty())
    }

    @Test fun aPhoneThatDoesNotWakeIsAskedLessOften() {
        val p = panel()
        phone.wakes = false; phone.button()
        p.looks(Panel.TRIES)
        val before = phone.tries
        assertEquals(Panel.TRIES, before)
        p.looks(20) // 5 s
        assertEquals(before, phone.tries)
        time += Panel.BACKOFF_MS; p.looks(1)
        assertEquals(before + 1, phone.tries)
    }

    @Test fun noticesAPanelThatADeadDaemonLeftOff() {
        phone.on = false
        val p = panel()
        assertTrue(p.dark)
        phone.button(); p.looks()
        assertTrue(phone.on && !p.dark)
    }
}
