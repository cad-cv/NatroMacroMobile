// The ring of the game's on-screen walking stick. Roblox has a small and a big one, in different places, and may switch from one join to the next.
// Main entry point: Ring.find.
package bss.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class Ring(val x: Int, val y: Int, val radius: Int) {
    private fun on(f: Frame) = (radius - 2..radius + 2).any { r ->
        (0 until POINTS).count { i ->
            val a = 2 * PI * i / POINTS
            val p = f[x + (r * cos(a)).roundToInt(), y + (r * sin(a)).roundToInt()]
            val grey = (p.r + p.g + p.b) / 3
            grey in 135..185 && maxOf(p.r, p.g, p.b) - minOf(p.r, p.g, p.b) <= 14
        } >= POINTS * 0.75 // 0.97 or more on pictures with a stick, 0.40 at most on 493 without
    }

    companion object {
        private const val POINTS = 72
        val SMALL = Ring(82, 464, 46)
        val BIG = Ring(165, 333, 78) // seen since 2026-12-30
        fun find(f: Frame): Ring? = listOf(BIG, SMALL).firstOrNull { it.on(f) }
    }
}
