// Send parsing and the timing rule: extra tap time is taken off the next sleep.
package bss.ahk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SendTest {
    private fun run(src: String, vars: Map<String, Any> = NatroVars.KEYS) = FakeHost().also { Interpreter(it, vars).run(Parser.parse(src)) }
    private fun FakeHost.log() = events.joinToString(" ") { "%.0f%s%s".format(it.ms, if (it.down) "+" else "-", it.key) }

    @Test fun keyNames() {
        val warn = ArrayList<String>()
        assertEquals(listOf(KeyAction("W", true), KeyAction("SPACE", null), KeyAction("SPACE", null), KeyAction("E", false), KeyAction("A", null)),
            parseSend("{sc011 down}{space 2}{e up}a", warn::add))
        assertEquals(emptyList<String>(), warn)
        assertEquals(listOf(KeyAction("A", true)), parseSend("{FwdKey down}{sc01e down}}", warn::add))
        assertEquals(2, warn.size)
        for ((name, code) in NatroVars.KEYS) assertTrue(name, KeyNames.of(code as String) != null)
    }

    @Test fun tapsAreHeldAndDoNotShiftLaterTimes() {
        // From gtf-pinetree: the drop must come 100 + 925 + 4500 ms after E went down, whatever the taps cost.
        val h = run("send \"{e down}\"\nHyperSleep(100)\nsend \"{e up}{\" RightKey \" down}\"\nHyperSleep(925)\nsend \"{space 2}\"\nHyperSleep(4500)\nsend \"{\" RightKey \" up}{space}\"")
        assertEquals("0+E 100-E 100+D 1025+SPACE 1065-SPACE 1105+SPACE 1145-SPACE 5525-D 5525+SPACE 5565-SPACE", h.log())
    }

    @Test fun shortPressesAreStretched() {
        // From wf-pinetree: E is only down for 10 ms there, less than one frame at 30 fps.
        assertEquals("0+E 40-E", run("send(\"{e down}\"), HyperSleep(10), send(\"{e up}\"), HyperSleep(10)").log())
        assertEquals("0+W 14-W", run("nm_Walk(0.1, FwdKey)").log())
    }

    @Test fun cameraIsTurnedBack() {
        val keys = run("nm_CameraRotation(\"Right\", 3)\nnm_CameraRotation(\"Left\", 1)\nnm_CameraRotation(\"Up\", 2)").events.filter { it.down }.map { it.key }
        assertEquals(listOf("PERIOD", "PERIOD", "PERIOD", "COMMA", "PGUP", "PGUP", "COMMA", "COMMA", "PGDN", "PGDN"), keys)
    }
}
