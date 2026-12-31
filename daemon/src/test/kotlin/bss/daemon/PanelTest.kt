// PC tests for the power button while farming, against a phone that behaves like the X7 (Android 15).
package bss.daemon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelTest {
    private var time = 0L // ms
    private var farming = true
    private var pressedAgain = 0
    private var macroKeyAt = -1L

    private inner class Phone(vararg clones: Int) : Power {
        val sleeping = sortedSetOf<Int>()
        val all = clones.toSet() + Power.MAIN
        var on = true
        var refuses = false
        var wakes = true
        var tries = 0
        private var lightsUpAt = Long.MAX_VALUE
        var pressedAt = Long.MAX_VALUE // a second press: Android itself wakes up
        fun tick() {
            if (time >= pressedAt) { pressedAt = Long.MAX_VALUE; sleeping.clear(); on = true }
            if (time >= lightsUpAt) { on = true; lightsUpAt = Long.MAX_VALUE } }
        override fun asleep(): Set<Int> = sleeping.toSet()
        override fun wake(displays: Set<Int>) { tries++; if (wakes) { sleeping.clear(); lightsUpAt = time + 60 } }
        override fun sleep() { sleeping += Power.MAIN; on = false }
        override fun panel(on: Boolean) { check(!refuses) { "refused" }; this.on = on }
    }

    private val phone = Phone(5, 6)
    private val key = PowerKey({ time * 1_000_000 }) { from, to -> macroKeyAt * 1_000_000 in from..to }
    private fun pass(ms: Long) { time += ms; phone.tick() }
    private fun panel() = Panel(phone, { farming }, { pressedAgain++ }, key, ::pass) { time }
    private fun Panel.looks(n: Int = 4) = repeat(n) { look(); pass(Panel.LOOK_MS) }
    private fun press(ms: Long = 80) { key.key(PowerKey.POWER, true); pass(ms); key.key(PowerKey.POWER, false) }

    @Test fun powerButtonTurnsThePanelOffAndOnAgain() {
        val p = panel()
        phone.sleep(); p.looks()
        assertTrue(p.dark && !phone.on && phone.sleeping.isEmpty())
        assertEquals(1, pressedAgain)
        phone.sleep(); p.looks()
        assertTrue(!p.dark && phone.on && phone.sleeping.isEmpty())
        assertEquals(2, pressedAgain)
    }

    @Test fun aQuickSecondPressAlwaysShowsTheScreen() {
        val p = panel()
        phone.sleep(); phone.pressedAt = time + 300; p.looks()
        assertTrue("lit, off, on", !p.dark && phone.on)
        phone.sleep(); p.looks()
        assertTrue(p.dark && !phone.on)
        phone.sleep(); phone.pressedAt = time + 300; p.looks()
        assertTrue("dark, pressed twice out of impatience", !p.dark && phone.on)
    }

    @Test fun waitsForTheLockBeforeWaking() {
        val p = panel()
        phone.sleep(); p.look()
        assertTrue(time >= Panel.SETTLE_MS)
    }

    @Test fun leavesThePowerButtonAloneWithoutAMacro() {
        farming = false
        val p = panel()
        phone.sleep(); p.looks()
        assertEquals(setOf(Power.MAIN), phone.asleep())
        assertThrows(IllegalStateException::class.java) { p.set(false) }
    }

    @Test fun lightsUpWhenTheMacroOrTheDaemonStops() {
        var p = panel()
        p.set(false); assertFalse(phone.on)
        farming = false; p.looks()
        assertTrue(phone.on && !p.dark)
        farming = true; p = panel()
        p.set(false); p.close()
        assertTrue(phone.on)
    }

    @Test fun aSleepingCloneIsWokenButDoesNotChangeThePanel() {
        val p = panel()
        p.set(false); phone.sleeping += 5; p.looks()
        assertTrue(p.dark && !phone.on && phone.sleeping.isEmpty())
    }

    @Test fun aPhoneThatRefusesStaysLit() {
        val p = panel()
        phone.refuses = true
        assertThrows(IllegalStateException::class.java) { p.set(false) }
        assertFalse(p.dark)
        phone.sleep(); p.looks(10)
        assertTrue(phone.on && !p.dark)
        phone.sleep(); p.looks(1)
        assertTrue("the next press is answered at once", phone.sleeping.isEmpty())
    }

    @Test fun aPhoneThatDoesNotWakeIsAskedLessOften() {
        val p = panel()
        phone.wakes = false; phone.sleep()
        p.looks(Panel.TRIES)
        assertEquals(Panel.TRIES, phone.tries)
        p.looks(20) // 5 s
        assertEquals(Panel.TRIES, phone.tries)
        pass(Panel.BACKOFF_MS); p.looks(1)
        assertEquals(Panel.TRIES + 1, phone.tries)
    }

    @Test fun lightsAPanelThatADeadDaemonLeftOff() {
        phone.on = false
        panel()
        assertTrue(phone.on)
    }

    @Test fun aPressThatAndroidForgotStillCounts() {
        val p = panel()
        pass(1000); press(); macroKeyAt = time + 220; p.looks(8)
        assertTrue(p.dark && !phone.on)
        assertEquals(1, pressedAgain)
    }

    @Test fun otherPressesAreLeftToAndroid() {
        val p = panel()
        fun nothing(what: String) { p.looks(8); assertTrue(what, !p.dark && phone.on && pressedAgain == 0) }
        pass(1000); press(); nothing("no key of the macro: Android has it")
        press(); macroKeyAt = time + 350; nothing("key too late to matter")
        press(900); macroKeyAt = time + 100; nothing("long press")
        key.key(PowerKey.POWER, true); key.key(114, true); pass(80); key.key(PowerKey.POWER, false); macroKeyAt = time + 100; nothing("screenshot")
        press(); pass(100); press(); macroKeyAt = time + 100; nothing("double press")
    }

    @Test fun aPressThatWorkedIsNotDoneTwice() {
        val p = panel()
        pass(1000); press(); macroKeyAt = time - 10; phone.sleep(); p.looks(12)
        assertTrue(p.dark && pressedAgain == 1)
    }

    @Test fun findsTheRealPowerButton() {
        val x7 = """
            |add device 1: /dev/input/event0
            |  name:     "mtk-pmic-keys"
            |    KEY (0001): KEY_VOLUMEDOWN        KEY_VOLUMEUP          KEY_POWER
            |add device 2: /dev/input/event1
            |  name:     "uinput-xiaomi"
            |    KEY (0001): KEY_POWER             KEY_MENU
            |add device 4: /dev/input/event3
            |  name:     "goodix_ts"
            |    KEY (0001): KEY_POWER             BTN_TOUCH""".trimMargin()
        assertEquals(listOf("/dev/input/event0"), PowerKey.devices(x7))
    }
}
