// Where the character stands since the start of a lap, reckoned from the keys: AI gather compares pictures taken at different spots.
// Entry points: Trail.travel (new trip), start (new lap), move and key (from ScriptHost), at (where we were when a picture was taken).
package bss.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A place in studs. [heading] is the camera, in steps of 45 degrees to the right; x and y are right and forward as seen at heading 0. */
class Spot(val nanos: Long, val x: Double, val y: Double, val heading: Int) {
    /** Turns a way seen through the camera into one on the ground, and back. */
    fun toGround(right: Double, forward: Double) = turn(right, forward, heading * PI / 4)
    fun toCamera(dx: Double, dy: Double) = turn(dx, dy, -heading * PI / 4)

    private fun turn(a: Double, b: Double, by: Double) = Pair(a * cos(by) + b * sin(by), b * cos(by) - a * sin(by))
}

/** The macro's thread writes, others may ask [at]. */
class Trail {
    private val spots = ArrayDeque<Spot>()
    private var heading = 0
    /** Steps that a script has tilted (up is positive) and zoomed the camera; the size of things on screen depends on both. */
    var tilt = 0
        private set
    var zoom = 0
        private set
    var shiftLock = false
    /** Places are only comparable within one lap. */
    var laps = 0
        private set
    /** When the camera last moved: older pictures show another view. */
    var cameraAt = 0L
        private set

    val here get() = spots.last()

    /** On the way to a field: from here on every camera move counts, also those of the way itself. */
    @Synchronized fun travel() { heading = 0; tilt = 0; zoom = 0; spots.clear() }

    /** Patterns come back to their start, some by leaning on a wall, so every lap counts from zero again. */
    @Synchronized fun start(nanos: Long) {
        laps++
        spots.clear()
        spots += Spot(nanos, 0.0, 0.0, heading)
    }

    @Synchronized fun move(right: Double, forward: Double, nanos: Long) {
        val (dx, dy) = here.toGround(right, forward)
        spots += Spot(nanos, here.x + dx, here.y + dy, heading)
        while (spots.size > 2 && nanos - spots[1].nanos > KEEP_NS) spots.removeFirst()
    }

    @Synchronized fun key(key: String, nanos: Long) {
        when (key) {
            "PERIOD" -> heading++
            "COMMA" -> heading--
            "PGUP" -> tilt++
            "PGDN" -> tilt--
            "I" -> zoom++
            "O" -> zoom--
            else -> return
        }
        cameraAt = nanos
        if (spots.isNotEmpty()) spots += Spot(nanos, here.x, here.y, heading)
    }

    /** Null for a time before this lap, or longer ago than we remember. */
    @Synchronized fun at(nanos: Long): Spot? {
        val i = spots.indexOfLast { it.nanos <= nanos }
        if (i < 0) return null
        val a = spots[i]
        val b = spots.getOrNull(i + 1) ?: return a
        val part = if (b.nanos == a.nanos) 0.0 else (nanos - a.nanos).toDouble() / (b.nanos - a.nanos)
        return Spot(nanos, a.x + (b.x - a.x) * part, a.y + (b.y - a.y) * part, a.heading)
    }

    private companion object { const val KEEP_NS = 3_000_000_000L }
}
