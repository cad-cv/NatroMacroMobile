// Skillet leans on two walls: wherever a lap begins near the corner, it must end at the same spot, and stay near the corner.
package bss.engine

import bss.ahk.Interpreter
import bss.ahk.NatroVars
import bss.ahk.Parser
import java.io.File
import kotlin.math.floor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkilletTest {
    private class Laps(val ends: List<Pair<Double, Double>>, val tiles: Set<Pair<Int, Int>>, val seconds: Double) {
        /** Tiles of the field that are at most one tile beside the way. */
        val near = tiles.flatMap { (x, y) -> (-1..1).flatMap { a -> (-1..1).map { b -> x + a to y + b } } }.filter { (x, y) -> x in 0..15 && y in 0..21 }.toSet().size
    }

    /** Four laps in Pine Tree, in tiles from its solid corner: with the camera turned Right 4 that is behind the character and to its right. */
    private fun laps(name: String, x0: Double, y0: Double): Laps {
        val clock = FakeClock()
        val speed = Speed(28.0)
        val game = FakeGame(clock, speed)
        val host = ScriptHost(clock, game, game, speed, {}, {}) { Buffs() }
        game.x = -x0; game.y = y0
        val tiles = HashSet<Pair<Int, Int>>()
        clock.ticks += {
            game.x = game.x.coerceIn(-15.75, 0.0); game.y = game.y.coerceIn(0.0, 22.5)
            tiles += floor(-game.x).toInt() to floor(game.y).toInt()
        }
        val code = Parser.parse(File(System.getProperty("natro"), "patterns/$name.ahk").readText())
        val begin = clock.now
        val ends = List(4) { Interpreter(host, NatroVars.path(3, 50, "cannon") + NatroVars.pattern(1.0, 1)).run(code); -game.x to game.y }
        return Laps(ends, tiles, (clock.now - begin) / 4e9)
    }

    @Test fun findsItsPlaceAgainAtTheWalls() {
        val spot = laps("Skillet", 2.36, 3.375) // Upper Left, distance 7
        for ((x, y) in listOf(2.36 to 3.375, 1.0 to 5.0, 4.5 to 2.0)) for ((n, end) in laps("Skillet", x, y).ends.withIndex()) {
            assertEquals("from $x,$y lap $n", spot.ends[0].first, end.first, 0.5)
            assertEquals("from $x,$y lap $n", spot.ends[0].second, end.second, 0.5)
        }
        assertTrue("near the corner", spot.tiles.all { (x, y) -> x <= 10 && y <= 10 })
        for ((name, x, y) in listOf(Triple("Skillet", 2.36, 3.375), Triple("Kettle", 2.36, 3.375), Triple("Bowl", 4.0, 4.0))) laps(name, x, y).let { println("%s: %d of 352 tiles within reach, a lap %.0f s".format(name, it.near, it.seconds)) }
    }
}
