// Fake game: draws a frame counter and logs every input event it receives.
// Log: <external files>/events.log, one event per line, first column is CLOCK_MONOTONIC ns
// (the same clock the daemon writes to sent.log, so latency can be computed directly).
package bss.testtarget

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import java.io.File
import java.io.FileWriter
import java.util.concurrent.Executors

class SplashActivity : Activity() {
    override fun onResume() {
        super.onResume()
        window.decorView.postDelayed({
            startActivity(Intent(this, TargetActivity::class.java))
            finish()
        }, 300)
    }
}

class TargetActivity : Activity() {
    private lateinit var log: FileWriter
    private val writer = Executors.newSingleThreadExecutor()
    private lateinit var view: TargetView
    private val held = sortedSetOf<String>()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        log = FileWriter(File(getExternalFilesDir(null), "events.log"), true)
        view = TargetView()
        setContentView(view)
        line("START pid=${android.os.Process.myPid()} disp=${display.displayId}")
        onIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        onIntent(intent)
    }

    private fun onIntent(i: Intent) {
        i.data?.let { line("LINK $it disp=${display.displayId}") }
        if (i.data?.host == "portrait") requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

    override fun onPause() { super.onPause(); line("STATE pause") }
    override fun onResume() { super.onResume(); line("STATE resume") }
    override fun onStop() { super.onStop(); line("STATE stop") }

    /** Takes the time now but writes later, so slow storage never delays the next event. */
    private fun line(s: String) {
        val text = "${System.nanoTime()} $s\n"
        writer.execute { log.write(text); log.flush() }
    }

    override fun onWindowFocusChanged(focus: Boolean) = line("FOCUS ${if (focus) 1 else 0} disp=${display.displayId}")

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val key = KeyEvent.keyCodeToString(e.keyCode).removePrefix("KEYCODE_")
        val down = e.action == KeyEvent.ACTION_DOWN
        if (down) held += key else held -= key
        view.keys = held.joinToString(" ")
        line("KEY $key ${if (down) "down" else "up"} repeat=${e.repeatCount} et=${e.eventTime} canceled=${if (e.isCanceled) 1 else 0} " +
            "dev=${e.device?.name?.replace(' ', '_')} src=${e.source.toString(16)} disp=${display.displayId}")
        return true
    }

    override fun dispatchTouchEvent(e: MotionEvent) = motion(e)
    override fun dispatchGenericMotionEvent(e: MotionEvent) = motion(e)

    private fun motion(e: MotionEvent): Boolean {
        view.px = e.x; view.py = e.y
        val src = if (e.isFromSource(InputDevice.SOURCE_MOUSE)) "mouse" else "touch"
        line("MOTION ${MotionEvent.actionToString(e.action)} $src x=${e.x} y=${e.y} buttons=${e.buttonState} " +
            "ab=${e.actionButton} v=${e.getAxisValue(MotionEvent.AXIS_VSCROLL)} hist=${e.historySize} disp=${display.displayId}")
        return true
    }

    /** Renders on its own thread, like a game engine, so drawing never delays input on the UI thread. */
    private inner class TargetView : SurfaceView(this@TargetActivity), SurfaceHolder.Callback {
        @Volatile var px = -100f
        @Volatile var py = -100f
        @Volatile var keys = ""
        @Volatile private var drawing = false
        private var renderer: Thread? = null
        private var frame = 0L
        private val paint = Paint().apply { color = Color.WHITE; textSize = 48f; isAntiAlias = true }

        init { holder.addCallback(this) }

        override fun surfaceCreated(h: SurfaceHolder) {
            drawing = true
            renderer = Thread({
                while (drawing) {
                    val c = h.lockHardwareCanvas() ?: break
                    try { render(c) } finally { h.unlockCanvasAndPost(c) }
                }
            }, "render").apply { start() }
        }

        override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) = Unit

        override fun surfaceDestroyed(h: SurfaceHolder) {
            drawing = false
            renderer?.join()
        }

        private fun render(c: Canvas) {
            frame++
            c.drawColor(BuildConfig.COLOR)
            c.drawText(BuildConfig.APPLICATION_ID, 40f, 100f, paint)
            c.drawText("frame $frame  display ${display.displayId}", 40f, 170f, paint)
            c.drawText("keys $keys", 40f, 240f, paint)
            c.drawCircle(px, py, 14f, paint)
        }
    }
}
