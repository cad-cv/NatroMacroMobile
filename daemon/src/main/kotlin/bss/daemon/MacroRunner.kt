// Runs AHK scripts for one instance on its own thread, through its own keyboard, mouse and screen.
package bss.daemon

import android.view.MotionEvent
import bss.ahk.Interpreter
import bss.ahk.NatroVars
import bss.ahk.Parser
import bss.engine.Ring
import bss.engine.Boost
import bss.engine.BreezeTap
import bss.engine.BuffReader
import bss.engine.BuffTracker
import bss.engine.Buffs
import bss.engine.Clock
import bss.engine.Eyes
import bss.engine.Frame
import bss.engine.Hud
import bss.engine.Input
import bss.engine.Macro
import bss.engine.Options
import bss.engine.ScriptHost
import bss.engine.Session
import bss.engine.Speed
import bss.engine.Travel
import java.io.File
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject

object SystemClock : Clock {
    override fun nanos() = System.nanoTime()
    override fun sleepUntil(at: Long) = bss.daemon.sleepUntil(at)
}

/** Natro's own files, packed into the APK unmodified. */
object NatroFiles {
    fun read(name: String, dirs: List<String> = listOf("patterns", "paths")): String {
        require(Regex("[\\w-]+").matches(name)) { "'$name' is not a pattern or path name" }
        for (dir in dirs) javaClass.getResourceAsStream("/natro/$dir/$name.ahk")?.let { return it.readBytes().decodeToString() }
        error("Natro has no pattern or path '$name'")
    }
}

/** Settings of one instance under Natro's own names, kept across restarts. */
class Settings(pkg: String) {
    private val saved = SavedValues(File("/data/local/tmp/bss/config/$pkg.ini"))
    private val values = saved.load()
    operator fun get(name: String, default: String): String = values.getProperty(name) ?: default
    fun number(name: String, default: Double) = this[name, ""].toDoubleOrNull() ?: default

    @Synchronized operator fun set(name: String, value: String) = change { values.setProperty(name, value) }

    /** Checks and saves what the user typed; an empty value goes back to the default. */
    @Synchronized fun choose(name: String, value: String) {
        val option = Options.find(name, ::own)
        val checked = if (value.isEmpty()) null else option.check(value)
        if (checked != null && checked == own(option.name)) return
        change {
            Options.reset(option.name).forEach(values::remove)
            if (checked == null) values.remove(option.name) else values.setProperty(option.name, checked)
        }
    }

    fun own(name: String): String? = values.getProperty(name)

    /** Takes over the choices of another clone, but not what belongs to the account; see Options.copy. */
    @Synchronized fun copyFrom(other: Settings) = change {
        Options.copy(other::own).forEach { (name, value) -> if (value == null) values.remove(name) else values.setProperty(name, value) }
    }

    /** The same for a clone on another phone, see Peers: what copyFrom would take, and taking it. */
    fun choices() = JSONObject(Options.copy(::own).filterValues { it != null })
    @Synchronized fun take(from: JSONObject) {
        val given = { name: String -> from.optString(name).ifEmpty { null } }
        val checked = Options.copy(given).mapValues { (name, value) -> value?.let { Options.find(name, given).check(it) } }
        change { checked.forEach { (name, value) -> if (value == null) values.remove(name) else values.setProperty(name, value) } }
    }

    private fun change(edit: () -> Unit) {
        edit()
        saved.save(values)
    }

    /** For the dashboard. Secret values never leave the phone; "saved" only says that there is one. */
    fun json(): JSONObject {
        val options = Options.all(::own).map { o ->
            JSONObject().put("name", o.name).put("label", o.label).put("group", o.group).put("works", o.works).put("secret", o.secret)
                .put("choices", JSONArray(o.choices)).put("shown", JSONArray(o.shown)).put("min", o.min).put("max", o.max).put("saved", own(o.name) != null)
                .put("default", o.default).put("value", if (o.secret) "" else own(o.name) ?: o.default)
        }
        return JSONObject().put("options", JSONArray(options)).put("later", JSONArray(Options.LATER))
    }

    fun command(a: List<String>): String = when (a.size) {
        0 -> values.keys.map { "$it" }.sorted().joinToString("\n") { "$it=${if (Options.secret(it)) "<hidden>" else values["$it"]}" }
        1 -> if (Options.secret(a[0])) "<hidden>" else this[a[0], "(not set)"]
        else -> { choose(a[0], a.drop(1).joinToString(" ")); "" }
    }
}

class PhoneInput(private val i: () -> Instance) : Input, Eyes {
    override fun key(key: String, down: Boolean) = Keys.canonical(key).let { if (i().stick.on && it in Stick.KEYS) i().stick.set(it, down) else i().keyboard.set(it, down) }
    override fun stick(ring: Ring?) = i().stick.use(ring)
    override fun click(x: Int, y: Int) = i().mouse.click(x.toFloat(), y.toFloat(), MotionEvent.BUTTON_PRIMARY, 60, true) // touch: a mouse switches Roblox to its other camera mode
    override fun drag(x1: Int, y1: Int, x2: Int, y2: Int, ms: Long) = i().mouse.drag(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat(), ms, true)
    override fun wheel(x: Int, y: Int, notches: Int) = i().mouse.wheel(x.toFloat(), y.toFloat(), notches)
    override fun hold(x: Int, y: Int, down: Boolean) = if (down) i().touch.down(Touch.TOOL, x.toFloat(), y.toFloat()) else i().touch.up(Touch.TOOL)
    override fun releaseAll() { i().stick.use(null); i().touch.letGo(); i().keyboard.releaseAll() }
    override fun frame() = i().screen.frame()
    override fun strip(rows: IntRange) = i().screen.strip(rows)
    override fun ageMs() = i().screen.frameAgeMs
    override fun beat() = i().screen.beat
}

private const val FLAKE_NS = 130_000_000_000L // two accounts at the longest interval
private const val PUBLIC = "roblox://placeId=1537690962"

class MacroRunner(private val instance: Instance) {
    val settings = Settings(instance.pkg)
    val phone = PhoneInput { instance }
    @Volatile private var thread: Thread? = null
    /** What the macro is doing, for the dashboard; "" when it is off. */
    @Volatile var status = ""
        private set(value) { if (value != field) statusAt = System.nanoTime(); field = value }
    @Volatile private var statusAt = System.nanoTime()
    @Volatile private var onSince = 0L
    /** Where the character stands in the field, for the pictures of the collector. */
    @Volatile var trail: bss.engine.Trail? = null
        private set
    /** Collects the hourly report while the macro is on. */
    @Volatile var reporter: Reporter? = null
        private set
    /** Seconds since the macro was switched on, or null while it is off. Rejoining the game does not start it again. */
    val uptimeS get() = onSince.takeIf { it > 0 }?.let { (android.os.SystemClock.elapsedRealtime() - it) / 1000 }
    val statusAgeS get() = (System.nanoTime() - statusAt) / 1_000_000_000

    private val tap = BreezeTap(SystemClock, phone, phone, settings::own)
    @Volatile private var flakeAt = System.nanoTime() - FLAKE_NS

    /** A turn of the Cool Breeze timer, beside whatever the macro does: "ready" answers "" or why not, "use" see [BreezeTap.use]. */
    fun flake(what: String): String {
        if (status == "") return "its macro is off"
        if (what == "ready") return tap.trouble() ?: "".also { flakeAt = System.nanoTime() }
        require(what == "use") { "flake <id> ready|use" }
        return tap.use()
    }

    /** Runs a script and waits for it. Every key is released at the end, whatever happens. */
    fun runNow(name: String, source: String): String {
        val script = Parser.parse(source)
        return runNow(name) { host -> Interpreter(host, variables()).run(script) }
    }

    fun respawn() = runNow("respawn") { needGame(); travel(it).respawn() }
    fun claim() = runNow("claim") { host ->
        needGame()
        val slot = travel(host).claimHive(host, settings.number("HiveSlot", 6.0).toInt())
        settings["HiveSlot"] = "$slot"
        say("[${instance.id}] at hive $slot")
    }

    /** Starts the whole loop in the background; it runs until [halt]. */
    fun start() = synchronized(this) {
        check(thread?.isAlive != true) { "instance ${instance.id} is busy; use: halt ${instance.id}" }
        instance.stopWalk()
        val report = Reporter(instance)
        reporter = report
        val session = object : Session {
            override fun setting(name: String) = settings[name, ""].ifEmpty { null }
            override fun save(name: String, value: String) { settings[name] = value }
            override fun script(folder: String, name: String) = NatroFiles.read(name, listOf(folder))
            override fun now() = System.currentTimeMillis() / 1000
            override fun join(public: Boolean) = PUBLIC.let { instance.join(if (public) it else settings["ServerLink", it]) }
            override fun boost() = Sync.now()
            override fun boosted(boost: Boost) { Sync.set(boost) }
            override fun makingHoney() = Sync.honey(ours = true)
            override fun leaderMakesHoney() = Sync.leaderMakesHoney() && System.nanoTime() - flakeAt > FLAKE_NS // Cool Breeze already spends its snowflakes
            override fun note(text: String) { say("[${instance.id}] macro: $text"); report.message(text) }
            override fun status(text: String) { status = text; say("[${instance.id}] macro: $text"); report.status(text) }
        }
        onSince = android.os.SystemClock.elapsedRealtime()
        status = "starting" // until the macro has something to say
        thread = thread(name = "macro-${instance.id}", priority = Thread.MAX_PRIORITY) {
            try {
                val host = host { say("[${instance.id}] macro: $it") }
                trail = host.trail
                Macro(SystemClock, phone, phone, session, host, TokenModel.eyes(instance)) { host.speed = speed(); variables() }.run() // so a changed speed counts from the next script
            } catch (_: InterruptedException) {
            } catch (e: Throwable) {
                say("[${instance.id}] ERROR macro stopped: $e")
                report.status("problem: the macro stopped (${e.javaClass.simpleName})")
            } finally {
                report.close()
                trail = null
                phone.releaseAll()
                status = ""
                onSince = 0
                say("[${instance.id}] macro is off")
            }
        }
    }

    /** Keys and taps sent to another screen, such as Roblox's home page, could press anything. */
    private fun needGame() = check(phone.ageMs() <= 500 && phone.strip(Hud.BAR_ROWS)?.let(Hud::visible) == true) { "the game is not on screen" }

    private fun travel(host: ScriptHost) = Travel(SystemClock, phone, phone) { host.warn(it) }

    private fun runNow(name: String, work: (ScriptHost) -> Unit): String {
        val warnings = ArrayList<String>()
        var error: Throwable? = null
        val started = System.nanoTime()
        val t = synchronized(this) {
            check(thread?.isAlive != true) { "instance ${instance.id} is busy; use: halt ${instance.id}" }
            instance.stopWalk()
            thread(name = "macro-${instance.id}", priority = Thread.MAX_PRIORITY) {
                try {
                    work(host { warnings += it })
                } catch (e: Throwable) { error = e } finally { phone.releaseAll() }
            }.also { thread = it }
        }
        t.join()
        error?.let { throw IllegalStateException(if (it is InterruptedException) "$name was stopped" else "$name: ${it.message ?: it}") }
        return (warnings + "$name took ${(System.nanoTime() - started) / 1_000_000} ms").joinToString("\n")
    }

    fun halt() { synchronized(this) { thread }?.takeIf { it != Thread.currentThread() }?.run { interrupt(); join(3000) } }

    private fun host(log: (String) -> Unit): ScriptHost {
        lateinit var host: ScriptHost
        host = ScriptHost(SystemClock, phone, phone, speed(), { Travel(SystemClock, phone, phone, log).gotoCannon(host) }, log, BuffTracker.HOLD_MS, ::buffs)
        return host
    }

    /** The walk loop asks every 25 ms; a picture is read at most once. */
    private var seen = -1L
    private var last = Buffs()
    private val tracker = BuffTracker(SystemClock)
    private val strips = ArrayDeque<Frame>()

    /** For debugging: the buff rows at the last changes of the reading, as 32-bit pixels one after the other. */
    fun saveStrips(file: File): String = synchronized(strips) {
        file.outputStream().use { out -> strips.forEach { s ->
            out.write(java.nio.ByteBuffer.allocate(s.pixels.size * 4).apply { asIntBuffer().put(s.pixels) }.array()) } }
        "${file.path} ${strips.size}"
    }
    private fun buffs(): Buffs {
        val n = instance.screen.frameCount
        if (n != seen) instance.screen.strip(BuffReader.ROWS)?.let {
            seen = n
            last = tracker.read(it).also { b -> if (b != last) synchronized(strips) { strips.addLast(it); if (strips.size > 40) strips.removeFirst() } }
        }
        if (tracker.see(last)) say("[${instance.id}] haste ${last.haste}${if (last.coconutHaste) " + coconut" else ""}")
        return tracker.current
    }

    private fun speed() = Speed(settings.number("MoveSpeedNum", 28.0))

    private fun variables() = NatroVars.path(settings.number("HiveSlot", 6.0).toInt(), settings.number("HiveBees", 50.0).toInt(),
        settings["MoveMethod", "Cannon"], settings.number("KeyDelay", 20.0).toInt()) + mapOf(
        "size" to NatroVars.size(settings["FieldPatternSize1", "M"]), "reps" to settings.number("FieldPatternReps1", 1.0).toLong())
}
