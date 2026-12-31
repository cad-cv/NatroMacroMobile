// KettleMid leans on no wall: it must stay in the open part of Pine Tree by itself, and with drift compensation also when the character slips.
package bss.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KettleMidTest {
    private class Lap(val x: ClosedFloatingPointRange<Double>, val y: ClosedFloatingPointRange<Double>, val endX: Double, val endY: Double)

    /** Every lap of one visit in tiles from the middle of the field, right and away from the hives. [slip]: this much of every step is added to the left and away from the hives, as on the phone. */
    private fun laps(slip: Double, drift: String): List<Lap> {
        val clock = FakeClock(5_000_000)
        val g = FakeBeeSwarm(clock)
        g.settings += mapOf("FieldName1" to "Pine Tree", "FieldPattern1" to "KettleMid", "FieldPatternShift1" to "1", "FieldDriftCheck1" to drift, "FieldSprinklerLoc1" to "Lower Right",
            "FieldSprinklerDist1" to "2", "FieldRotateDirection1" to "Right", "FieldRotateTimes1" to "4", "FieldUntilMins1" to "5", "FieldUntilPack1" to "100", "MoveSpeedNum" to "28")
        val speed = 28.0 / 4 // tiles a second
        val out = ArrayList<Lap>()
        var x = 0.0; var y = 0.0; var camera = 0; var held = emptySet<String>(); var last = clock.now
        var there = false; var lap = false; var visits = 0
        val xs = ArrayList<Double>(); val ys = ArrayList<Double>()
        clock.ticks += {
            if (there) g.bag = 0.1 + 0.01 * (clock.now / 60_000_000_000 % 2) // stay for the whole five minutes
            val a = camera * PI / 4
            val right = (if ("D" in held) 1.0 else 0.0) - if ("A" in held) 1.0 else 0.0
            val ahead = (if ("W" in held) 1.0 else 0.0) - if ("S" in held) 1.0 else 0.0
            val tiles = (clock.now - last) / 1e9 * speed
            val n = hypot(right, ahead)
            if (n > 0) {
                x = (x + tiles * ((right * cos(a) + ahead * sin(a)) / n - slip)).coerceAtLeast(-WIDE)
                y = (y + tiles * ((ahead * cos(a) - right * sin(a)) / n + slip)).coerceAtMost(LONG)
            }
            last = clock.now
            val now = g.held.toSet()
            if ("PERIOD" in now && "PERIOD" !in held) camera++
            if ("COMMA" in now && "COMMA" !in held) camera--
            if (g.statuses.lastOrNull() != "gathering in Pine Tree") there = false
            else if ("PGUP" in now && !lap) { // the pattern begins by tilting the camera up and ends by tilting it down
                if (!there) { there = true; visits++; x = WIDE / 5; y = -LONG / 5 }
                lap = true; xs.clear(); ys.clear()
            }
            if (lap) { xs += x; ys += y }
            if (lap && "PGDN" in now) { lap = false; if (visits == 1) out += Lap(xs.min()..xs.max(), ys.min()..ys.max(), x, y) }
            held = now
        }
        g.play(12)
        return out
    }

    @Test fun aLapEndsWhereItBegan() {
        val laps = laps(0.0, "0").dropLast(1) // the visit ends in the last one
        assertTrue("${laps.size} laps", laps.size > 3)
        for ((a, b) in laps.zipWithNext()) { assertEquals(a.endX, b.endX, 0.3); assertEquals(a.endY, b.endY, 0.3) }
        // compensation comes after two or three laps
        for (l in laps.take(3)) assertTrue("away from the trees", l.x.start > -WIDE + 4 && l.y.endInclusive < LONG - 8)
    }

    @Test fun driftCompensationKeepsItOffTheTrees() {
        val without = laps(0.005, "0")
        val with = laps(0.005, "1")
        fun clear(l: Lap) = l.x.start > -WIDE + 1 && l.y.endInclusive < LONG - 1
        assertTrue("the slip is too small to prove anything", !without.all(::clear))
        assertTrue(with.size > 3 && with.all(::clear))
    }

    private companion object { const val WIDE = 7.875; const val LONG = 11.25 } // half of the field (fields.txt)
}
