// Mouse (or touch) for one display: click, drag, wheel. Positions are absolute display pixels.
// The event order for a mouse button follows scrcpy: DOWN, BUTTON_PRESS, ..., BUTTON_RELEASE, UP.
package bss.daemon

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.MotionEvent.PointerCoords
import android.view.MotionEvent.PointerProperties

class Mouse(private val sent: SentLog, private val id: Int, private val displayId: Int) {
    private var downTime = 0L

    @Synchronized fun move(x: Float, y: Float) = send(MotionEvent.ACTION_HOVER_MOVE, x, y, 0)

    @Synchronized fun click(x: Float, y: Float, button: Int, holdMs: Long, touch: Boolean) {
        press(x, y, button, touch)
        try { Thread.sleep(holdMs) } finally { release(x, y, button, touch) }
    }

    private var heldAt: Pair<Float, Float>? = null

    /** Holds a finger down until told otherwise, the way Natro holds the mouse button to use the tool. */
    @Synchronized fun hold(x: Float, y: Float, down: Boolean) {
        if (down == (heldAt != null)) return
        heldAt = if (down) x to y else null
        if (down) press(x, y, 0, true) else release(x, y, 0, true)
    }

    @Synchronized fun letGo() { heldAt?.let { hold(it.first, it.second, false) } }

    @Synchronized fun drag(x1: Float, y1: Float, x2: Float, y2: Float, ms: Long, touch: Boolean) {
        val button = MotionEvent.BUTTON_PRIMARY
        press(x1, y1, button, touch)
        var x = x1
        var y = y1
        try {
            val start = System.nanoTime()
            val steps = (ms / STEP_MS).coerceAtLeast(1)
            for (i in 1..steps) {
                sleepUntil(start + ms * 1_000_000 * i / steps)
                x = x1 + (x2 - x1) * i / steps
                y = y1 + (y2 - y1) * i / steps
                send(MotionEvent.ACTION_MOVE, x, y, button, touch = touch)
            }
        } finally {
            release(x, y, button, touch)
        }
    }

    /** notches > 0 scrolls up / zooms in, one event per notch like a real wheel. */
    @Synchronized fun wheel(x: Float, y: Float, notches: Int) {
        move(x, y)
        repeat(kotlin.math.abs(notches)) {
            send(MotionEvent.ACTION_SCROLL, x, y, 0, scroll = if (notches > 0) 1f else -1f)
            Thread.sleep(NOTCH_MS)
        }
    }

    private fun press(x: Float, y: Float, button: Int, touch: Boolean) {
        if (!touch) { move(x, y); Thread.sleep(HOVER_MS) }
        downTime = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, x, y, button, touch = touch)
        if (!touch) send(MotionEvent.ACTION_BUTTON_PRESS, x, y, button, actionButton = button)
    }

    private fun release(x: Float, y: Float, button: Int, touch: Boolean) {
        if (!touch) send(MotionEvent.ACTION_BUTTON_RELEASE, x, y, 0, actionButton = button)
        send(MotionEvent.ACTION_UP, x, y, 0, touch = touch)
    }

    private fun send(
        action: Int, x: Float, y: Float, buttons: Int,
        actionButton: Int = 0, scroll: Float = 0f, touch: Boolean = false,
    ) {
        val now = SystemClock.uptimeMillis()
        val pressed = action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE || buttons != 0
        val props = PointerProperties().apply {
            id = 0
            toolType = if (touch) MotionEvent.TOOL_TYPE_FINGER else MotionEvent.TOOL_TYPE_MOUSE
        }
        val coords = PointerCoords().apply {
            this.x = x; this.y = y; size = 1f
            pressure = if (pressed) 1f else 0f
            setAxisValue(MotionEvent.AXIS_VSCROLL, scroll)
        }
        val source = if (touch) InputDevice.SOURCE_TOUCHSCREEN else InputDevice.SOURCE_MOUSE
        val since = if (action == MotionEvent.ACTION_HOVER_MOVE || action == MotionEvent.ACTION_SCROLL) now else downTime
        val e = MotionEvent.obtain(since, now, action, 1, arrayOf(props), arrayOf(coords), 0,
            if (touch) 0 else buttons, 1f, 1f, 0, 0, source, 0)
        sent.log(id, "MOTION ${MotionEvent.actionToString(action)} x=$x y=$y")
        try {
            check(Hidden.inject(e, displayId, actionButton)) { "mouse injection was refused" }
        } finally {
            e.recycle()
        }
    }

    private companion object {
        const val STEP_MS = 16L
        const val NOTCH_MS = 40L
        const val HOVER_MS = 150L // Roblox clicks where the pointer was a frame ago
    }
}
