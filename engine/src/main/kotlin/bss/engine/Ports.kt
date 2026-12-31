// What the engine needs from the phone. The daemon implements these; tests use fakes.
package bss.engine

interface Clock {
    fun nanos(): Long
    /** Throws InterruptedException when the macro is stopped. */
    fun sleepUntil(at: Long)
}

interface Input {
    fun key(key: String, down: Boolean)
    fun click(x: Int, y: Int)
    fun drag(x1: Int, y1: Int, x2: Int, y2: Int, ms: Long)
    fun wheel(x: Int, y: Int, notches: Int)
    /** Holds a finger on the screen, which uses the tool. */
    fun hold(x: Int, y: Int, down: Boolean)
    /** Until called with null, W A S D move the game's on-screen stick, which is at [ring]. For a phone in use, where keys can arrive seconds late. */
    fun stick(ring: Ring?) = Unit
    fun releaseAll()
}

/** One picture, 960x540, colors as 0xAARRGGBB. [top] is the first row in [pixels] if only a strip was read. */
class Frame(val width: Int, val height: Int, val pixels: IntArray, val nanos: Long, private val top: Int = 0) {
    operator fun get(x: Int, y: Int) = pixels[(y - top) * width + x]
}

interface Eyes {
    fun frame(): Frame?
    /** Read just the needed rows during fast movement. Coordinates stay in screen space. */
    fun strip(rows: IntRange): Frame? = frame()
    /** How old the newest picture is. A game that stopped drawing cannot be steered. */
    fun ageMs(): Long
    /** How fast the game draws, or null if unknown. It reads the keys once per picture, so at low fps their timing depends on this. */
    fun beat(): Beat? = null
}

/** The newest picture is number [count] and came at [at]; lately one comes every [period] ns. */
class Beat(val count: Long, val at: Long, val period: Long)

/** Waits until the game has drawn two pictures after number [count], so that it has surely seen a key; the first may have been on its way already. */
fun Eyes.waitUntilSeen(clock: Clock, count: Long?, atMostMs: Long = 400) {
    val end = clock.ms() + atMostMs
    while (count != null && (beat() ?: return).count < count + 2 && clock.ms() < end) clock.sleep(4)
}

/** A short key press that the game cannot miss, however slowly it draws. */
fun Input.tap(key: String, eyes: Eyes, clock: Clock, ms: Long = 100) {
    val before = eyes.beat()?.count
    key(key, true)
    try { clock.sleep(ms); eyes.waitUntilSeen(clock, before) } finally { key(key, false) }
}

/** A token on one picture: a name from tokens.txt, how sure the model is (0 to 1), and its middle in screen pixels. */
class Seen(val kind: String, val score: Double, val x: Double, val y: Double)

/** All tokens on the picture that was drawn at [nanos]. */
class Sight(val nanos: Long, val tokens: List<Seen>)

/** The token model. It works on a thread of its own, so none of this waits. */
interface TokenEyes {
    /** The newest look, or null. The model runs while somebody keeps asking. */
    fun sight(): Sight?
    /** How the camera sees the ground with these settings, or null if nobody has measured that. */
    fun view(tilt: Int, shiftLock: Boolean): View?
    /** Pictures are being saved to learn from. They are worth more if we know where each one was taken. */
    val collecting get() = false
}

object NoTokens : TokenEyes {
    override fun sight(): Sight? = null
    override fun view(tilt: Int, shiftLock: Boolean): View? = null
}

fun Clock.sleep(ms: Long) = sleepUntil(nanos() + ms * 1_000_000)
fun Clock.ms() = nanos() / 1_000_000
val Int.r get() = this shr 16 and 255
val Int.g get() = this shr 8 and 255
val Int.b get() = this and 255
