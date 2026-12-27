// Language rules the Natro files rely on, plus clear errors for everything else.
package bss.ahk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageTest {
    /** Runs a script that reports values through Walk(value). */
    private fun values(src: String, vars: Map<String, Any> = NatroVars.path(3, 50, "Cannon")): List<Double> =
        FakeHost().also { Interpreter(it, vars).run(Parser.parse(src)) }.steps.map { it.tiles }

    @Test fun maths() {
        assertEquals(listOf(7.0, 9.0, 2.5, 2.0, 512.0, 6.0, 1.0), values("Walk(1+2*3), Walk((1+2)*3)\nWalk 5/2\nWalk 5//2\nwalk(2**3**2)\nWALK(10 - 2 -2)\nWalk(-2**2+5)"))
        assertEquals(listOf(4.0, 1.0, 3.0, 2.0, 4.0), values("Walk(Sqrt(16))\nWalk(Mod(7,3))\nWalk(Max(1,3,2))\nWalk(Min(4,2))\nWalk(Round(3.5))"))
    }

    @Test fun comparisonAndText() {
        assertEquals(listOf(1.0), values("if (MoveMethod = \"cannon\")\n  Walk(1)\nelse\n  Walk(2)"))
        assertEquals(listOf(2.0), values("if (MoveMethod == \"cannon\")\n  Walk(1)\nelse if(HiveBees>=25)\n  Walk(2)\nelse Walk 3"))
        assertEquals(listOf(12.0), values("a := 1\nb := \"2\"\nWalk(a b)"))
        assertEquals(listOf(8.0), values("x := true && !false ? 8 : 9 ; comment\nWalk(x)"))
        assertEquals(listOf(1.0), values("If ((HiveBees < 25) || (MoveMethod = \"cannon\")) {\n Walk(1)\n}else{\n Walk(2)\n}"))
    }

    @Test fun loopsAndSwitch() {
        assertEquals(listOf(1.0, 2.0, 2.0, 3.0, 9.0), values("loop 2 {\n o := A_Index\n loop 2\n  Walk(o + A_Index - 1)\n}\nWalk 9"))
        assertEquals(listOf(1.0, 3.0), values("loop 9 {\n if (A_Index = 2)\n  continue\n if (A_Index > 3)\n  break\n Walk(A_Index)\n}"))
        val s = "switch HiveSlot\n{\ncase 1, 2:\nWalk(1)\n\ncase 3:\nWalk(3)\nWalk(4)\ndefault:\nWalk(5)\n}"
        assertEquals(listOf(3.0, 4.0), values(s))
        assertEquals(listOf(5.0), values(s, NatroVars.path(6, 50, "walk")))
        assertEquals(listOf(5.0, 4.0, 3.0), values("i := 5\nwhile (i > 2)\n Walk(i--)"))
    }

    @Test fun functions() {
        assertEquals(listOf(1.0, 2.0, 5.0), values("F([1, FwdKey], [2, FwdKey, LeftKey])\nF(m*) {\n for p in m\n  nm_Walk(p*)\n Walk(G(2))\n}\nG(x, y := 3) => x + y"))
        assertEquals(listOf(1.0, 7.0), values("x := 1\nF()\nWalk(x)\nWalk(H())\nF() {\n x := 5\n}\nH() {\n return 7\n Walk(99)\n}"))
        val host = FakeHost()
        Interpreter(host, NatroVars.KEYS).run(Parser.parse("DllCall(\"GetSystemTimeAsFileTime\", \"int64p\", &a:=0)\nSleep 250\nDllCall(\"GetSystemTimeAsFileTime\", \"int64p\", &b:=0)\nWalk((b-a)//10000)\nSleep -1"))
        assertEquals(250.0, host.steps.single().tiles, 0.0)
    }

    @Test fun errorsNameTheLine() {
        fun fails(src: String, line: Int, text: String) {
            val e = assertThrows(src, AhkError::class.java) { values(src) }
            assertEquals(src, line, e.line)
            assertTrue("$src -> ${e.message}", text in e.message!!)
        }
        fails("Walk(1)\nWalk(nope)", 2, "'nope' has no value")
        fails("\n\nMsgBox \"hi\"", 3, "'msgbox' is not supported")
        fails("if (1) {\nWalk(1)", 1, "never closed")
        fails("Walk(1)\n}", 2, "no matching")
        fails("Walk(\"a\" * 2)", 1, "expected a number")
        fails("send \"{w down}", 1, "closing quote")
        fails("DllCall(\"Sleep\", \"int\", 5)", 1, "not supported")
        fails("loop {\n x := 1\n}", 2, "in circles")
        fails("F(n) => F(n)\nF(1)", 1, "calls itself")
        fails("Walk(1/0)", 1, "division by zero")
        fails("Walk 1 2\nx.y := 3", 2, "not")
    }

    @Test fun keysAreReleasedAfterAnError() {
        val host = FakeHost()
        assertThrows(AhkError::class.java) { Interpreter(host, NatroVars.KEYS).run(Parser.parse("send \"{w down}{e down}\"\nBoom()")) }
        assertTrue(host.held.isEmpty())
        assertEquals(4, host.events.size)
    }
}
