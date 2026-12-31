// Every Natro file must parse and run unmodified (PLAN.md section 4). Also draws each pattern as an SVG in build/svg.
package bss.ahk

import java.io.File
import java.util.Locale
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NatroFilesTest {
    private val natro = File(System.getProperty("natro"))
    private fun files(dir: String) = File(natro, dir).listFiles { f -> f.extension == "ahk" }!!.sortedBy { it.name }
    private fun run(f: File, vars: Map<String, Any>) = FakeHost().let { h -> h to Interpreter(h, vars).run(Parser.parse(f.readText())) }

    @Test fun allFilesParse() {
        val all = files("patterns") + files("paths")
        assertEquals(126, all.size) // Natro's, Kettle, KettleMid, Skillet, two of ActualPineSkirt, nine patterns and six paths of DullySetupv2, and his two for Pine Tree, and a newer wf-pinetree
        all.forEach { f -> try { Parser.parse(f.readText()) } catch (e: AhkError) { throw AssertionError("${f.name}: ${e.message}", e) } }
    }

    @Test fun everyPathRunsWithEverySetting() {
        val typos = HashSet<String>()
        val forgotten = HashSet<String>()
        for (f in files("paths")) for (how in listOf("walk", "cannon")) for (slot in 1..6) for (bees in listOf(10, 24, 25, 50)) {
            val (h, r) = try { run(f, NatroVars.path(slot, bees, how)) } catch (e: Exception) { throw AssertionError("${f.name} $how slot $slot bees $bees: ${e.message}", e) }
            assertTrue("${f.name}: keys left down", h.held.isEmpty())
            assertTrue("${f.name} $how: took ${h.ms} ms", h.ms in 500.0..180_000.0)
            h.warnings.forEach { typos += "${f.name} $it" }
            if (r.stillHeld.isNotEmpty()) forgotten += "${f.name} ${r.stillHeld}"
        }
        assertEquals(setOf("gtc-blueberrydis.ahk line 33: 'FwdKey' is not a key"), typos)
        println("paths that end with a key still held: $forgotten")
    }

    @Test fun everyPatternRuns() {
        for (f in files("patterns")) for (size in listOf("XS", "S", "M", "L", "XL")) for (reps in listOf(1, 3, 9)) for (corner in listOf(false, true)) {
            val (h, r) = run(f, NatroVars.pattern(NatroVars.size(size), reps, corner))
            assertTrue(f.name, h.held.isEmpty())
            assertEquals("${f.name} leaves keys down", emptySet<String>(), r.stillHeld)
            assertEquals(f.name, if (f.name == "CornerXSnake.ahk") 1 else 0, h.warnings.size)
        }
    }

    @Test fun exactWalkingTimes() {
        fun ms(name: String) = run(File(natro, "patterns/$name.ahk"), NatroVars.pattern(1.0, 1)).first
        assertEquals(3428.6, ms("Squares").walkedMs, 0.1)
        assertEquals(6857.1, ms("Snake").walkedMs, 0.1)
        assertEquals(10000.0, ms("Stationary").ms, 0.0)
    }

    @Test fun invertingMirrorsThePath() {
        val f = File(natro, "patterns/Snake.ahk")
        val a = points(run(f, NatroVars.pattern(1.0, 2)).first)
        val b = points(run(f, NatroVars.pattern(1.0, 2, invertFB = true, invertLR = true)).first)
        a.zip(b).forEach { (p, q) -> assertEquals(0.0, hypot(p.first + q.first, p.second + q.second), 1e-9) }
    }

    @Test fun drawPatterns() {
        val dir = File(System.getProperty("svg")).apply { mkdirs() }
        for (f in files("patterns")) {
            val p = points(run(f, NatroVars.pattern(1.0, 3)).first)
            val x0 = p.minOf { it.first } - 2; val y0 = p.minOf { it.second } - 2
            val w = p.maxOf { it.first } + 2 - x0; val h = p.maxOf { it.second } + 2 - y0
            File(dir, f.nameWithoutExtension + ".svg").writeText(
                "<svg xmlns='http://www.w3.org/2000/svg' viewBox='$x0 $y0 $w $h' width='300'><rect x='$x0' y='$y0' width='$w' height='$h' fill='#fff'/>" +
                    "<polyline fill='none' stroke='#b8860b' stroke-width='.25' points='${p.joinToString(" ") { "%.2f,%.2f".format(Locale.US, it.first, it.second) }}'/>" +
                    "<circle r='.6' fill='green'/><circle r='.6' fill='red' cx='${p.last().first}' cy='${p.last().second}'/></svg>")
        }
    }

    /** Where the character goes, in tiles; forward is up. */
    private fun points(h: FakeHost): List<Pair<Double, Double>> {
        var x = 0.0; var y = 0.0
        return listOf(0.0 to 0.0) + h.steps.map { s ->
            var dx = 0.0; var dy = 0.0
            if ("W" in s.keys) dy -= 1; if ("S" in s.keys) dy += 1; if ("A" in s.keys) dx -= 1; if ("D" in s.keys) dx += 1
            val len = hypot(dx, dy)
            if (len > 0) { x += dx / len * s.tiles; y += dy / len * s.tiles }
            x to y
        }
    }
}
