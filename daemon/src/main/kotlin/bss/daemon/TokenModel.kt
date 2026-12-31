// Looks for tokens on the screens of all clones, for AI gather. One model and one slow-priority thread for the whole phone; the clones take turns.
// Files in /data/local/tmp/bss/model, from scripts/tokens: tokens.tflite, tokens.names (the kinds in the model's order), tokens.view (measured camera views).
// Entry points: TokenModel.eyes (one clone's view of it), TokenModel.installed, tryModel (speed test without the daemon).
package bss.daemon

import android.os.Process
import bss.engine.Frame
import bss.engine.Seen
import bss.engine.Sight
import bss.engine.TokenEyes
import bss.engine.TokenPicture
import bss.engine.View
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

private val MODEL_DIR = File("/data/local/tmp/bss/model")
private const val THREADS = 2

/** The model with its two buffers. Belongs to one thread. */
class Looker(dir: File) : AutoCloseable {
    private val names = File(dir, "tokens.names").readLines().filter { it.isNotBlank() }
    private val run = LiteRt.open(File(dir, "tokens.tflite"), THREADS)
    private val picture = ByteBuffer.allocateDirect(TokenPicture.WIDTH * TokenPicture.HEIGHT * 3 * 4).order(ByteOrder.nativeOrder())

    fun look(f: Frame): List<Seen> {
        TokenPicture.shrink(f, picture.asFloatBuffer())
        val answer = run.apply(picture).asFloatBuffer()
        check(answer.remaining() == TokenPicture.COLS * TokenPicture.LINES * (names.size + 2)) { "tokens.names does not belong to this tokens.tflite" }
        return TokenPicture.find(answer, names)
    }

    override fun close() { (run as AutoCloseable).close() }
}

object TokenModel {
    val installed get() = File(MODEL_DIR, "tokens.tflite").exists() && File(MODEL_DIR, "tokens.names").exists()

    private val all = CopyOnWriteArrayList<Eyes>()
    private var worker: Thread? = null
    @Volatile private var broken = 0L // the time stamp of a model that failed; a new file gets a new chance

    fun eyes(instance: Instance): TokenEyes = Eyes(instance).also { new -> all.removeIf { it.instance === instance }; all += new }

    private class Eyes(val instance: Instance) : TokenEyes {
        @Volatile var wanted = Long.MIN_VALUE / 2
        @Volatile var newest: Sight? = null
        var lookedAt = 0L
        private var viewsOf = -1L
        private var views = emptyMap<Pair<Int, Boolean>, View>()

        override fun sight(): Sight? { wanted = System.nanoTime(); wake(); return newest }
        override fun view(tilt: Int, shiftLock: Boolean): View? {
            val file = File(MODEL_DIR, "tokens.view")
            val stamp = file.lastModified()
            if (stamp != viewsOf) {
                viewsOf = stamp
                views = if (stamp == 0L) emptyMap() else runCatching { View.read(file.readText()) }.getOrElse { say("ERROR tokens.view: ${it.message}"); emptyMap() }
            }
            return views[Pair(tilt, shiftLock)]
        }
        override val collecting get() = instance.collector.on

        /** Only a new picture is worth a look. */
        fun due(now: Long) = now - lookedAt >= PAUSE_NS && instance.screen.frameAgeMs * 1_000_000 < now - lookedAt
    }

    @Synchronized private fun wake() {
        if (worker != null || !installed || broken == File(MODEL_DIR, "tokens.tflite").lastModified()) return
        worker = thread(isDaemon = true, name = "tokens") {
            val stamp = File(MODEL_DIR, "tokens.tflite").lastModified()
            try { work() } catch (e: Throwable) {
                broken = stamp
                say("ERROR token model: $e; AI gather keeps to the plain patterns")
            } finally { synchronized(this) { worker = null } }
        }
    }

    /** Ends when nobody has asked for a while, which also frees its memory. */
    private fun work() {
        Process.setThreadPriority(PRIORITY) // before the model starts its own threads, which take it over
        Looker(MODEL_DIR).use { looker ->
            var looks = 0
            var spent = 0L
            while (true) {
                val now = System.nanoTime()
                val asking = all.filter { now - it.wanted < KEEP_NS }
                if (asking.isEmpty()) break
                val eyes = asking.filter { it.due(now) }.minByOrNull { it.lookedAt }
                if (eyes == null) { Thread.sleep(15); continue }
                eyes.lookedAt = now
                val f = eyes.instance.screen.strip(TokenPicture.ROWS) ?: continue
                eyes.newest = Sight(f.nanos, looker.look(f))
                spent += System.nanoTime() - now
                if (++looks % 500 == 20) {
                    val ms = spent / looks / 1_000_000
                    if (looks == 20) say("token model: $ms ms for each look")
                    check(ms < TOO_SLOW_MS) { "too slow on this phone ($ms ms for each look)" }
                }
            }
        }
    }

    private const val PRIORITY = 9 // from 10 on Android moves a thread to the slow cores
    private const val PAUSE_NS = 200_000_000L // between two looks at one clone
    private const val KEEP_NS = 10_000_000_000L
    private const val TOO_SLOW_MS = 250L // two clones would get pictures that are too old
}

/** "tokens [picture.png] [model folder]": runs the model beside the daemon, without touching it. */
fun tryModel(args: List<String>): Int {
    val dir = args.getOrNull(1)?.let(::File) ?: MODEL_DIR
    val image = args.getOrNull(0)?.let { requireNotNull(android.graphics.BitmapFactory.decodeFile(it)) { "cannot read the picture $it" } }
    require(image == null || image.width == 960 && image.height == 540) { "the picture must be 960 x 540" }
    val px = IntArray(960 * 540) { it * 7919 or (0xFF shl 24) }
    image?.getPixels(px, 0, 960, 0, 0, 960, 540)
    val f = Frame(960, 540, px, 0)
    Process.setThreadPriority(9)
    val began = System.nanoTime()
    Looker(dir).use { looker ->
        val seen = looker.look(f)
        println("ready after ${(System.nanoTime() - began) / 1_000_000} ms")
        val times = List(60) { Thread.sleep(50); val t = System.nanoTime(); looker.look(f); (System.nanoTime() - t) / 1e6 }.sorted()
        println("each look: middle %.0f ms, slowest %.0f ms".format(java.util.Locale.US, times[30], times.last()))
        if (image != null) seen.sortedByDescending { it.score }.forEach { println("%s %.2f at %.0f, %.0f".format(java.util.Locale.US, it.kind, it.score, it.x, it.y)) }
    }
    println("OK")
    return 0
}
