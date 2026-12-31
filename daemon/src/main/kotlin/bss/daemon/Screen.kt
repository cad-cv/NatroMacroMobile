// One off-screen display rendering into an ImageReader: frame counting and PNG snapshots.
package bss.daemon

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.HardwareBuffer
import android.hardware.display.DisplayManager
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import java.nio.ByteBuffer
import java.nio.ByteOrder
import bss.engine.Beat
import bss.engine.Frame
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicLong

class Screen(id: Int, private val width: Int, private val height: Int, dpi: Int) : AutoCloseable {
    private val thread = HandlerThread("capture-$id").apply { start() }
    private val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3,
        HardwareBuffer.USAGE_CPU_READ_OFTEN or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
    private val lock = Any()
    private var latest: Image? = null // kept open so a snapshot works even when the app stops drawing
    private val frames = AtomicLong()
    @Volatile private var lastFrameNs = System.nanoTime()
    private var period = 33_000_000L // between pictures, on average
    @Volatile var beat: Beat? = null
        private set

    private val display = run {
        reader.setOnImageAvailableListener({ r ->
            synchronized(lock) {
                val next = r.acquireLatestImage() ?: return@synchronized
                latest?.close()
                latest = next
                val now = System.nanoTime()
                val gap = now - lastFrameNs
                // A freeze says nothing about the usual pace.
                if (gap < 300_000_000) period += (gap - period) / 8
                lastFrameNs = now
                beat = Beat(frames.incrementAndGet(), now, period)
            }
        }, Handler(thread.looper))
        Hidden.createDisplay("bss-$id", width, height, dpi, reader.surface, FLAGS)
    }

    val displayId = display.display.displayId
    val uniqueId = Hidden.uniqueId(display.display)
    val rotation get() = display.display.rotation
    val frameCount get() = frames.get()
    val frameAgeMs get() = (System.nanoTime() - lastFrameNs) / 1_000_000

    /** Only some rows of the latest picture; cheap enough to read many times a second. */
    fun strip(rows: IntRange): Frame? = synchronized(lock) {
        val plane = (latest ?: return null).planes[0]
        Frame(width, height, readRows(plane.buffer, plane.rowStride, width, rows), lastFrameNs, rows.first)
    }

    /** A copy of the latest picture for the vision code, or null if nothing was drawn yet. */
    fun frame(): Frame? {
        val (image, at) = synchronized(lock) { bitmap()?.let { it to lastFrameNs } } ?: return null
        val px = IntArray(width * height)
        image.getPixels(px, 0, width, 0, 0, width, height)
        return Frame(width, height, px, at)
    }

    /** The latest frame as a JPEG no wider than maxWidth, or null if nothing was drawn yet. */
    fun jpeg(maxWidth: Int, quality: Int = 65): ByteArray? {
        val full = bitmap() ?: return null
        val image = if (maxWidth >= width) full else Bitmap.createScaledBitmap(full, maxWidth, height * maxWidth / width, true)
        return ByteArrayOutputStream().also { image.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
    }

    /** Saves the latest frame; its pixels match mouse coordinates. False if nothing was drawn yet. */
    fun savePng(file: File): Boolean {
        val image = bitmap() ?: return false
        val tmp = File(file.path + ".tmp")
        tmp.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return tmp.renameTo(file)
    }

    private fun bitmap(): Bitmap? {
        val padded = synchronized(lock) {
            val plane = (latest ?: return null).planes[0]
            val stride = plane.rowStride / plane.pixelStride
            Bitmap.createBitmap(stride, height, Bitmap.Config.ARGB_8888)
                .apply { copyPixelsFromBuffer(plane.buffer.rewind()) }
        }
        return Bitmap.createBitmap(padded, 0, 0, width, height)
    }

    override fun close() {
        display.release()
        thread.quitSafely()
        thread.join(1000)
        synchronized(lock) { latest?.close(); latest = null }
        reader.close()
    }

    private companion object {
        // The set scrcpy uses on Android 14+, plus STEAL_TOP_FOCUS_DISABLED. The names are hidden in the SDK.
        const val FLAGS = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or
            DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION or
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or
            (1 shl 6) or // SUPPORTS_TOUCH
            (1 shl 7) or // ROTATES_WITH_CONTENT
            (1 shl 8) or // DESTROY_CONTENT_ON_REMOVAL: the game must not jump to the phone screen on exit
            (1 shl 10) or // TRUSTED
            (1 shl 11) or // OWN_DISPLAY_GROUP
            (1 shl 12) or // ALWAYS_UNLOCKED
            (1 shl 13) or // TOUCH_FEEDBACK_DISABLED
            (1 shl 14) or // OWN_FOCUS: each display keeps its own focused window
            (1 shl 15) or // DEVICE_DISPLAY_GROUP
            // Without this, every key makes the two displays fight over which one is "top", and the system
            // waits for animations (up to 5 s) before delivering it. It also makes the display ignore apps'
            // rotation requests, so it stays landscape. See docs/GOTCHAS.md.
            (1 shl 16) // STEAL_TOP_FOCUS_DISABLED
    }
}

/** Rows of an RGBA picture as 0xAARRGGBB. Ignores the buffer's position, which bitmap copies leave at the end. */
internal fun readRows(buffer: ByteBuffer, rowStride: Int, width: Int, rows: IntRange): IntArray {
    val ints = (buffer.duplicate().clear() as ByteBuffer).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
    val px = IntArray(width * rows.count())
    for ((i, y) in rows.withIndex()) {
        ints.position(y * (rowStride / 4))
        ints.get(px, i * width, width)
    }
    for (i in px.indices) px[i] = px[i].let { (it and 0xFF00FF00.toInt()) or (it and 0xFF shl 16) or (it shr 16 and 0xFF) }
    return px
}
