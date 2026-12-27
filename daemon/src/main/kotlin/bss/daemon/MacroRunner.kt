// Runs AHK scripts for one instance on its own thread, through its own keyboard, mouse and screen.
package bss.daemon

import android.view.MotionEvent
import bss.ahk.Interpreter
import bss.ahk.NatroVars
import bss.ahk.Parser
import bss.engine.BuffReader
import bss.engine.Buffs
import bss.engine.Clock
import bss.engine.Eyes
import bss.engine.Hud
import bss.engine.Input
import bss.engine.Macro
import bss.engine.ScriptHost
import bss.engine.Session
import bss.engine.Speed
import bss.engine.Travel
import java.io.File
import java.util.Properties
import kotlin.concurrent.thread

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
    private val file = File("/data/local/tmp/bss/config/$pkg.ini")
    private val values = Properties().apply { if (file.exists()) file.reader().use(::load) }
    operator fun get(name: String, default: String): String = values.getProperty(name) ?: default
    fun number(name: String, default: Double) = this[name, ""].toDoubleOrNull() ?: default

    @Synchronized operator fun set(name: String, value: String) {
        require(Regex("\\w+").matches(name)) { "bad setting name" }
        values.setProperty(name, value)
        file.parentFile!!.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writer().use { values.store(it, null) }
        check(tmp.renameTo(file)) { "cannot save the settings" }
    }

    fun command(a: List<String>): String = when (a.size) {
        0 -> values.keys.map { "$it" }.sorted().joinToString("\n") { "$it=${if ("Server" in it) "<hidden>" else values["$it"]}" }
        1 -> if ("Server" in a[0]) "<hidden>" else this[a[0], "(not set)"]
        else -> { this[a[0]] = a.drop(1).joinToString(" "); "" }
    }
}

class PhoneInput(private val i: () -> Instance) : Input, Eyes {
    override fun key(key: String, down: Boolean) = i().keyboard.set(Keys.canonical(key), down)
    override fun click(x: Int, y: Int) = i().mouse.click(x.toFloat(), y.toFloat(), MotionEvent.BUTTON_PRIMARY, 60, true) // touch: a mouse switches Roblox to its other camera mode
    override fun drag(x1: Int, y1: Int, x2: Int, y2: Int, ms: Long) = i().mouse.drag(x1.toFloat(), y1.toFloat(), x2.toFloat(), y2.toFloat(), ms, true)
    override fun wheel(x: Int, y: Int, notches: Int) = i().mouse.wheel(x.toFloat(), y.toFloat(), notches)
    override fun hold(x: Int, y: Int, down: Boolean) = i().mouse.hold(x.toFloat(), y.toFloat(), down)
    override fun releaseAll() { i().mouse.letGo(); i().keyboard.releaseAll() }
    override fun frame() = i().screen.frame()
    override fun ageMs() = i().screen.frameAgeMs
}

class MacroRunner(private val instance: Instance) {
    val settings = Settings(instance.pkg)
    val phone = PhoneInput { instance }
    @Volatile private var thread: Thread? = null
    /** What the macro is doing, for the dashboard; "" when it is off. */
    @Volatile var status = ""
        private set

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
        val session = object : Session {
            override fun setting(name: String) = settings[name, ""].ifEmpty { null }
            override fun save(name: String, value: String) { settings[name] = value }
            override fun script(folder: String, name: String) = NatroFiles.read(name, listOf(folder))
            override fun join() = instance.join(settings["ServerLink", "roblox://placeId=1537690962"])
            override fun status(text: String) { status = text; say("[${instance.id}] macro: $text") }
        }
        thread = thread(name = "macro-${instance.id}", priority = Thread.MAX_PRIORITY) {
            try {
                Macro(SystemClock, phone, phone, session, host { say("[${instance.id}] macro: $it") }, ::variables).run()
            } catch (_: InterruptedException) {
            } catch (e: Throwable) {
                say("[${instance.id}] ERROR macro stopped: $e")
            } finally {
                phone.releaseAll()
                status = ""
                say("[${instance.id}] macro is off")
            }
        }
    }

    /** Keys and taps sent to another screen, such as Roblox's home page, could press anything. */
    private fun needGame() = check(phone.frame()?.let(Hud::visible) == true) { "the game is not on screen" }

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
        host = ScriptHost(SystemClock, phone, phone, Speed(settings.number("MoveSpeedNum", 28.0)), { Travel(SystemClock, phone, phone, log).gotoCannon(host) }, log, ::buffs)
        return host
    }

    /** The walk loop asks every 25 ms; a picture is read at most once. */
    private var seen = -1L
    private var lastBuffs = Buffs()
    private fun buffs(): Buffs {
        val n = instance.screen.frameCount
        if (n != seen) instance.screen.strip(BuffReader.ROWS)?.let {
            seen = n
            val b = BuffReader.read(it)
            if (b != lastBuffs) say("[${instance.id}] haste ${b.haste}${if (b.coconutHaste) " + coconut" else ""}")
            lastBuffs = b
        }
        return lastBuffs
    }

    private fun variables() = NatroVars.path(settings.number("HiveSlot", 6.0).toInt(), settings.number("HiveBees", 50.0).toInt(),
        settings["MoveMethod", "Cannon"], settings.number("KeyDelay", 20.0).toInt()) + mapOf(
        "size" to NatroVars.size(settings["FieldPatternSize1", "M"]), "reps" to settings.number("FieldPatternReps1", 1.0).toLong())
}
