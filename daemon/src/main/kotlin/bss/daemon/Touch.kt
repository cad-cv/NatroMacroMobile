// Fingers on one display, several at a time, and the game's on-screen stick as a replacement for W A S D.
// Main entry points: Touch.down/move/up, Stick.set. Touches do not wait for animations on the phone's own screen, keys do (docs/GOTCHAS.md).
package bss.daemon

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.MotionEvent.PointerCoords
import android.view.MotionEvent.PointerProperties
import bss.engine.Ring

class Touch(private val sent: SentLog, private val id: Int, private val displayId: Int) {
    private val fingers = LinkedHashMap<Int, Pair<Float, Float>>()
    private var downTime = 0L

    @Synchronized fun down(finger: Int, x: Float, y: Float) {
        if (finger in fingers) return
        fingers[finger] = x to y
        if (fingers.size == 1) downTime = SystemClock.uptimeMillis()
        try { send(finger, MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN) } catch (e: Exception) { fingers.remove(finger); throw e }
    }

    @Synchronized fun move(finger: Int, x: Float, y: Float) {
        if (finger !in fingers) return
        fingers[finger] = x to y
        send(finger, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_MOVE)
    }

    @Synchronized fun up(finger: Int) {
        if (finger !in fingers) return
        try { send(finger, MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP) } finally { fingers.remove(finger) }
    }

    @Synchronized fun letGo() = fingers.keys.toList().asReversed().forEach(::up)

    /** [alone] is the action if this is the only finger, [more] if there are others. */
    private fun send(finger: Int, alone: Int, more: Int) {
        val index = fingers.keys.indexOf(finger)
        val action = if (fingers.size == 1) alone else if (more == MotionEvent.ACTION_MOVE) more else more or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        val props = fingers.keys.map { PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }.toTypedArray()
        val coords = fingers.values.map { (px, py) -> PointerCoords().apply { x = px; y = py; size = 1f; pressure = if (action == MotionEvent.ACTION_UP) 0f else 1f } }.toTypedArray()
        val e = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, fingers.size, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        val (x, y) = fingers.getValue(finger)
        sent.log(id, "MOTION ${MotionEvent.actionToString(action)} x=$x y=$y")
        try { check(Hidden.inject(e, displayId, 0)) { "touch injection was refused" } } finally { e.recycle() }
    }

    companion object { const val TAP = 0; const val TOOL = 1; const val STICK = 2 }
}

/** Walks with the on-screen stick. It only shows while the last input was a touch, so nothing may be typed meanwhile. */
class Stick(private val touch: Touch) {
    private val held = linkedSetOf<String>()
    private var ring: Ring? = null
    val on @Synchronized get() = ring != null

    /** Puts a finger on the stick at [ring], or takes it away (null). */
    @Synchronized fun use(ring: Ring?) {
        if (ring == this.ring) return
        if (this.ring != null) touch.up(Touch.STICK)
        this.ring = ring
        held.clear()
        if (ring != null) touch.down(Touch.STICK, ring.x.toFloat(), ring.y.toFloat())
    }

    @Synchronized fun set(key: String, down: Boolean) {
        if (!(if (down) held.add(key) else held.remove(key))) return
        move()
    }

    @Synchronized fun letGo() { if (held.isNotEmpty()) { held.clear(); move() } }

    private fun move() {
        val r = ring ?: return
        val (dx, dy) = offset(held, r.radius * PAST)
        touch.move(Touch.STICK, r.x + dx, r.y + dy)
    }

    companion object {
        private const val PAST = 1.5f // past the edge of the ring, so it is full speed
        val KEYS = setOf("W", "A", "S", "D")

        fun offset(keys: Set<String>, full: Float): Pair<Float, Float> {
            fun axis(plus: String, minus: String) = (if (plus in keys) 1 else 0) - (if (minus in keys) 1 else 0)
            val x = axis("D", "A"); val y = axis("S", "W")
            val reach = if (x != 0 && y != 0) full * 0.70710678f else full
            return x * reach to y * reach
        }
    }
}
