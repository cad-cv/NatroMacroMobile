// AI gather: leaves the pattern for a moment to pick up a token that the model has found, and goes back to the same spot.
// Settings: AIGather, AIGatherDistance, TokenPriority<Name>. Entry points: TokenKind.all, View, Tokens.start, lap and aside.
package bss.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

/** A kind of token, from tokens.txt. */
class TokenKind(val name: String, val title: String, val group: String, val priority: String) {
    val key get() = "TokenPriority$name"

    companion object {
        /** How much of the allowed distance a token of this priority is worth. */
        val PRIORITIES = linkedMapOf("Ignore" to 0.0, "Low" to 0.4, "Normal" to 0.7, "High" to 1.0)
        val all: Map<String, TokenKind> = TokenKind::class.java.getResourceAsStream("/tokens.txt")!!.reader().readLines()
            .filterNot { it.startsWith("#") || it.isBlank() }.map { it.split("|") }.associate { (name, title, group, priority) -> name to TokenKind(name, title, group, priority) }
    }
}

/**
 * Where a point of the screen lies on the ground, measured in studs from the character. The camera looks down by [pitch] degrees at a point
 * [focus] studs above the middle of a token, from [distance] studs away; [side] studs to the right of the character (shift lock).
 */
class View(pitch: Double, private val distance: Double, private val focus: Double, private val side: Double = 0.0) {
    private val down = sin(pitch * PI / 180)
    private val along = cos(pitch * PI / 180)
    private val height = distance * down + focus

    /** Right and forward, or null at the horizon and above. */
    fun ground(x: Double, y: Double): Pair<Double, Double>? {
        val up = (MIDDLE_Y - y) / LENS
        val fall = down - along * up
        if (fall < 0.05) return null
        val t = height / fall
        return Pair(t * (x - MIDDLE_X) / LENS + side, t * (along + down * up) - distance * along)
    }

    /** The other way round; null behind the camera. */
    fun screen(right: Double, forward: Double): Pair<Double, Double>? {
        val ahead = forward + distance * along
        val depth = ahead * along + height * down
        if (depth < 1) return null
        return Pair(MIDDLE_X + LENS * (right - side) / depth, MIDDLE_Y - LENS * (ahead * down - height * along) / depth)
    }

    companion object {
        private const val MIDDLE_X = 480.0
        private const val MIDDLE_Y = 270.0
        private val LENS = MIDDLE_Y / tan(35 * PI / 180) // Roblox shows 70 degrees from top to bottom

        /** The measured views, from scripts/tokens/measure.py. A line each: tilt, shift lock (0 or 1), pitch, distance, focus, side. */
        fun read(text: String): Map<Pair<Int, Boolean>, View> = text.lines().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.associate { line ->
            val n = line.split(Regex("\\s+")).map { requireNotNull(it.toDoubleOrNull()) { "not a number in the view '$line'" } }
            require(n.size == 6 && n[2] in 1.0..89.0 && n[3] > 0) { "the view '$line' needs tilt, shift lock, pitch, distance, focus, side" }
            Pair(n[0].toInt(), n[1] == 1.0) to View(n[2], n[3], n[4], n[5])
        }
    }
}

class Tokens(private val clock: Clock, private val eyes: TokenEyes, private val session: Session, private val trail: Trail) {
    /** A token on the ground, in the coordinates of the trail; [looks] pictures in a row have shown it. */
    private class Track(val kind: String, val x: Double, val y: Double, val score: Double, val looks: Int)
    private class Tried(val x: Double, val y: Double, val until: Long)

    private var limit = 0.0 // studs
    private var tracks = emptyList<Track>()
    private val tried = ArrayList<Tried>()
    private var last = 0L // the picture in [tracks]
    private var from = 0L // when this field began
    private var seen = false // the model has answered in this field
    private var said = "" // the last complaint, so that each comes once
    private var target: Track? = null // of the last step aside, until a picture shows if it is gone
    private var left = 0L // when we left the pattern
    private var backAt = 0L
    private var restUntil = 0L
    // The part of the field that the pattern covers.
    private var west = 0.0
    private var east = 0.0
    private var south = 0.0
    private var north = 0.0
    var steps = 0
        private set
    var found = 0
        private set

    /** In a new field; false if AI gather is off or cannot work. Without [anchored] nothing undoes small errors of the way back, so it stays closer. */
    fun start(anchored: Boolean, byTouch: Boolean): Boolean {
        steps = 0; found = 0
        if (session.setting("AIGather") != "1") return false
        if (byTouch) { no("AI gather needs the keyboard; no steps aside while walking by touch"); return false }
        val tiles = session.setting("AIGatherDistance")?.toDoubleOrNull() ?: DISTANCE
        limit = 4 * if (anchored) tiles else minOf(tiles, LOOSE)
        from = clock.nanos()
        seen = false
        west = 0.0; east = 0.0; south = 0.0; north = 0.0
        restUntil = 0
        lap()
        return true
    }

    /** The trail starts again at 0. */
    fun lap() {
        trail.start(clock.nanos())
        tracks = emptyList()
        tried.clear()
        target = null
        left = 0
    }

    /** Where to go now, or null to stay on the pattern. */
    fun aside(leg: Leg): Aside? {
        val now = clock.nanos()
        val here = trail.here
        west = minOf(west, here.x); east = maxOf(east, here.x); south = minOf(south, here.y); north = maxOf(north, here.y)
        if (left > 0) { // just back
            backAt = now
            restUntil = now + maxOf(REST_NS, (now - left) * REST)
            left = 0
        }
        val view = (if (trail.zoom == 0) eyes.view(trail.tilt, trail.shiftLock) else null)
            ?: return no("AI gather is not measured for this camera view; no steps aside while the pattern uses it")
        val sight = eyes.sight()
        if (sight == null || now - sight.nanos > STALE_NS) {
            tracks = emptyList()
            return if (!seen && now - from > PATIENCE_NS) no("AI gather sees nothing: the token model does not answer") else null
        }
        seen = true
        if (sight.nanos != last) { last = sight.nanos; take(sight, view, here.heading) }
        if (now < restUntil) return null
        tried.removeAll { it.until < now }
        val best = tracks.mapNotNull { t -> worth(t, leg, here)?.let { t to it } }.minWithOrNull(compareBy({ -share(it.first.kind) }, { it.second.length / it.first.score })) ?: return null
        target = best.first
        left = now
        steps++
        return best.second
    }

    private fun no(why: String): Aside? {
        if (said != why) session.note(why)
        said = why
        return null
    }

    private fun share(kind: String) = TokenKind.all[kind]?.let { k -> TokenKind.PRIORITIES[session.setting(k.key) ?: k.priority] } ?: 0.0

    /** The step to this token, or null if it is not worth one. */
    private fun worth(t: Track, leg: Leg, here: Spot): Aside? {
        if (t.looks < 2) return null
        val (right, forward) = here.toCamera(t.x - here.x, t.y - here.y)
        val step = Aside(right, forward)
        val distance = hypot(right, forward)
        if (distance <= TOUCH || step.length > minOf(limit * share(t.kind), leg.reach)) return null
        if (tried.any { hypot(it.x - t.x, it.y - t.y) < SAME }) return null
        // The pattern is about to walk over it anyway.
        val ahead = right * leg.right + forward * leg.forward
        if (ahead in 0.0..leg.left && hypot(right - ahead * leg.right, forward - ahead * leg.forward) <= TOUCH) return null
        // Tokens lie where the bees gather. Far from the pattern it is a mistake of the model, or we have drifted; a pattern that stands still has no such limit.
        val margin = if (maxOf(east - west, north - south) < STILL) limit else MARGIN
        if (t.x !in west - margin..east + margin || t.y !in south - margin..north + margin) return null
        return step
    }

    /** Puts a new picture on the ground. It shows where we stood a moment ago. */
    private fun take(sight: Sight, view: View, heading: Int) {
        val at = trail.at(sight.nanos - LAG_NS)
        if (at == null || trail.cameraAt > sight.nanos - LAG_NS || at.heading != heading) { tracks = emptyList(); return }
        val before = tracks
        tracks = sight.tokens.filter { it.score >= SURE && it.kind in TokenKind.all }.mapNotNull { s ->
            if (covered(s.x, s.y)) return@mapNotNull null
            val (right, forward) = view.ground(s.x, s.y) ?: return@mapNotNull null
            val (dx, dy) = at.toGround(right, forward)
            val known = before.filter { it.kind == s.kind && hypot(it.x - at.x - dx, it.y - at.y - dy) < SAME }.maxByOrNull { it.looks }
            Track(s.kind, at.x + dx, at.y + dy, s.score, (known?.looks ?: 0) + 1)
        }
        check(sight, view, at)
    }

    /** After a step aside: is the token gone? One that stays is out of reach, or not a token at all. */
    private fun check(sight: Sight, view: View, at: Spot) {
        val t = target ?: return
        if (sight.nanos - LAG_NS < backAt) return
        target = null
        val (right, forward) = at.toCamera(t.x - at.x, t.y - at.y)
        val (x, y) = view.screen(right, forward) ?: return
        if (x !in 0.0..959.0 || y !in 0.0..539.0 || covered(x, y)) return
        if (tracks.any { it.kind == t.kind && hypot(it.x - t.x, it.y - t.y) < SAME }) tried += Tried(t.x, t.y, clock.nanos() + TRIED_NS) else found++
    }

    /** The game's own icons at the top and in the hotbar look like tokens. */
    private fun covered(x: Double, y: Double) = y < TOP || y > Hud.SLOT_Y - 30 && x in Hud.slotX(1) - 40.0..Hud.slotX(7) + 40.0

    companion object {
        const val DISTANCE = 5.0 // tiles
        const val LOOSE = 4.0 // tiles, the most without drift compensation
        private const val TOUCH = 3.0 // studs; closer than this we pick it up
        private const val SAME = 4.0 // studs between two looks at one token
        private const val MARGIN = 8.0 // studs outside of what the pattern covers
        private const val STILL = 4.0
        private const val SURE = 0.5
        private const val TOP = 112.0
        const val LAG_NS = 60_000_000L // from a key to the picture that shows it
        private const val STALE_NS = 600_000_000L
        private const val PATIENCE_NS = 30_000_000_000L
        private const val TRIED_NS = 20_000_000_000L
        private const val REST_NS = 1_000_000_000L // on the pattern after each step aside,
        private const val REST = 2L // and at least twice as long as it took
    }
}
