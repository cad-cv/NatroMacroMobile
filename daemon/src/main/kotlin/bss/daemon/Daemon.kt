// The running session: starts both instances, serves commands on a local socket,
// and every 10 s saves PNGs and logs fps, RAM and temperature.
package bss.daemon

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.os.PowerManager
import android.view.MotionEvent
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

const val SOCKET = "bssd"

class Daemon(private val opts: Options) {
    private val dir = File(opts.out).apply { deleteRecursively(); mkdirs() }
    private val shots = File(dir, "shots").apply { mkdirs() }
    private val stats = File(dir, "stats.log").bufferedWriter()
    private val sent = SentLog(File(dir, "sent.log"))
    private val instances = ArrayList<Instance>()
    private val stop = CountDownLatch(1)
    private var web: WebServer? = null
    val breeze by lazy { Breeze { instances } } // once all instances are there
    private val wanted = Wanted(File(dir.parentFile, "on"))
    private val panel by lazy { Panel(AndroidPower { instances.map { it.screen.displayId } }, { instances.any { it.walking || it.macro.status != "" } }, { instances.forEach { it.keyboard.pressAgain() } }, powerKey) }
    private val powerKey = PowerKey { from, to -> instances.any { it.keyboard.pressedBetween(from, to) } }
    /** Is the phone's own screen dark although Android is awake? */
    val dark get() = runCatching { panel.dark }.getOrDefault(false) // the dashboard must work on a phone where this does not
    @Volatile var system = "" // last RAM and temperature line, for the dashboard
        private set

    fun all(): List<Instance> = instances
    fun instance(id: String?) = id?.toIntOrNull()?.let { instances.getOrNull(it - 1) } ?: error("no instance '$id'")

    @Suppress("DEPRECATION") // a screen lock is the only one that keeps the display on
    private val wakeLock = (FakeContext.getSystemService(PowerManager::class.java))
        .newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK, "bss:phase0")

    fun run() {
        val server = LocalServerSocket(SOCKET) // fails if a daemon is already running
        try {
            Android.remember()
            wakeLock.acquire()
            opts.packages.forEachIndexed { i, pkg -> instances += Instance(i + 1, pkg, opts, sent) }
            bss.engine.Options.tokenModel = TokenModel.installed
            instances.forEach { say("[${it.id}] ${it.pkg} display=${it.screen.displayId} input=${if (opts.inject) "inject" else "uhid"}") }
            thread(isDaemon = true, name = "server") { while (true) serveAsync(server.accept()) }
            watchPanel()
            breeze
            startWeb()
            launchAll()
            if (stop.count > 0) monitor()
        } finally {
            say("stopping")
            if (instances.size == opts.packages.size) runCatching { breeze.close() }
            web?.close()
            runCatching { panel.close() }.onFailure { say("ERROR the phone's screen may still be off: $it") }
            instances.map { thread { runCatching { it.close() }.onFailure { e -> say("ERROR while closing: $e") } } }.forEach { it.join() }
            if (wakeLock.isHeld) wakeLock.release()
            server.close()
            sent.close()
            stats.close()
            say("stopped")
        }
    }

    private fun watchPanel() = thread(isDaemon = true, name = "panel") {
        var said = ""
        runCatching { powerKey.listen() }.onFailure { say("ERROR cannot hear the power button; a press right before a key of the macro gets lost: $it") }
        while (!stop.await(Panel.LOOK_MS, TimeUnit.MILLISECONDS))
            runCatching { panel.look() }.onFailure { if ("$it" != said) { said = "$it"; say("ERROR while watching the power button: ${it.cause ?: it}") } }
    }

    /** The games matter more than the dashboard, so a failure here is only reported. */
    private fun startWeb() {
        if (opts.web.isEmpty()) return
        try {
            web = WebServer(this) { if (opts.web == "tailscale") tailscaleAddress() else java.net.InetAddress.getByName(opts.web) }
        } catch (e: Exception) {
            say("ERROR dashboard not started: ${e.message}")
        }
    }

    private fun launchAll() {
        instances.forEachIndexed { i, inst ->
            if (i > 0 && stop.await(opts.staggerSec, TimeUnit.SECONDS)) return
            inst.launch()
            say("[${inst.id}] launched")
        }
        if (opts.walk) { stop.await(2, TimeUnit.SECONDS); walk(true) }
        say("ready")
    }

    private fun monitor() {
        val end = if (opts.minutes > 0) System.nanoTime() + opts.minutes * 60_000_000_000 else Long.MAX_VALUE
        thread(isDaemon = true, name = "watchdog") {
            while (!stop.await(1, TimeUnit.SECONDS)) {
                if (Android.lost()) Android.giveUp()
                instances.forEach { i -> runCatching { i.reviveIfDead() }.onFailure { say("[${i.id}] ERROR restart failed: ${it.message}") } }
            }
        }
        while (!stop.await(PERIOD_SEC, TimeUnit.SECONDS)) {
            runCatching { tick() }.onFailure { say("ERROR while logging: $it") }
            if (System.nanoTime() > end) { say("time limit reached"); return }
        }
    }

    private fun tick() {
        bss.engine.Options.tokenModel = TokenModel.installed // it can arrive while we run
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("HHmmss"))
        for (i in instances) if (i.shot(shots, stamp) == null) say("[${i.id}] WARN no frame to save yet")
        for (i in instances) i.notePresence()
        for (l in report()) { say(l); stats.write("$stamp $l\n") }
        stats.flush()
    }

    private fun report(): List<String> {
        system = "ramFreeMb=${Stats.availableMb()} swapFreeMb=${Stats.swapFreeMb()} ${Stats.temperatures()}"
        return instances.map { it.report() } + "[sys] $system"
    }

    /** Both walkers get the same start time, so the instances move simultaneously. */
    private fun walk(on: Boolean, which: List<Instance> = instances) {
        val start = System.nanoTime() + 100_000_000
        which.forEach { if (on) it.startWalk(WALK[it.id - 1], opts.holdMs, start) else it.stopWalk() }
    }

    private fun serveAsync(s: LocalSocket) = thread(isDaemon = true) {
        s.use {
            if (s.peerCredentials.uid !in setOf(0, SHELL_UID)) return@thread // other apps must not send input
            val out = s.outputStream.bufferedWriter()
            runCatching {
                s.inputStream.bufferedReader().forEachLine { line ->
                    val reply = runCatching { command(line.trim().split(Regex("\\s+"))) }
                        .fold({ (it + "\nOK").trim() }, { "ERR ${it.message ?: it}" })
                    out.write(reply + "\n"); out.flush()
                }
            }
        }
    }

    fun command(a: List<String>): String {
        fun arg(i: Int, what: String) = a.getOrNull(i) ?: error("missing $what; $USAGE")
        fun inst() = instance(arg(1, "instance number"))
        fun num(i: Int, what: String) = arg(i, what).toFloatOrNull() ?: error("$what must be a number")
        fun ms(i: Int, default: Long) = a.getOrNull(i)?.toLongOrNull()?.coerceIn(0, 60_000) ?: default
        val touch = a.last() == "touch"
        when (a[0]) {
            "status" -> return report().joinToString("\n")
            "stop" -> { wanted.clear(); stop.countDown() }
            "walk" -> walk(when (arg(1, "on|off")) { "on" -> true; "off" -> false; else -> error("walk on|off [id]") },
                if (a.size > 2) listOf(instance(a[2])) else instances)
            "key" -> {
                val down = when (arg(3, "down|up")) { "down" -> true; "up" -> false; else -> error("key <id> <key> down|up") }
                inst().keyboard.set(Keys.canonical(arg(2, "key")), down)
            }
            "tap" -> inst().tap(Keys.canonical(arg(2, "key")), ms(3, 40))
            "release" -> (if (a.size > 1) listOf(inst()) else instances).let { l -> walk(false, l); l.forEach { wanted.set(it.id, false); it.macro.halt(); it.keyboard.releaseAll() } }
            "move" -> inst().mouse.move(num(2, "x"), num(3, "y"))
            "click" -> inst().mouse.click(num(2, "x"), num(3, "y"),
                if ("right" in a) MotionEvent.BUTTON_SECONDARY else MotionEvent.BUTTON_PRIMARY, 40, touch)
            "drag" -> inst().mouse.drag(num(2, "x1"), num(3, "y1"), num(4, "x2"), num(5, "y2"), ms(6, 500), touch)
            "wheel" -> inst().mouse.wheel(num(2, "x"), num(3, "y"), num(4, "notches").toInt().coerceIn(-50, 50))
            "code" -> return inst().macro.runNow("code", a.drop(2).joinToString(" ").replace("\\n", "\n"))
            "play" -> return inst().macro.runNow(arg(2, "pattern or path name"), NatroFiles.read(a[2]))
            "set" -> return inst().macro.settings.command(a.drop(2))
            "copy" -> {
                val (from, to) = inst() to instance(arg(2, "instance number"))
                require(from !== to) { "copy needs two different instances" }
                to.macro.settings.copyFrom(from.macro.settings)
            }
            "choices" -> return inst().macro.settings.choices().toString()
            "take" -> inst().macro.settings.take(Peers.decode(arg(2, "choices")))
            "sync" -> Sync.command(arg(1, "field"), arg(2, "seconds left").toLongOrNull() ?: error("seconds left must be a number"))
            "honey" -> Sync.honey(ours = false)
            "breeze" -> return breeze.command(a.drop(1))
            "flake" -> return inst().macro.flake(arg(2, "ready|use"))
            "unset" -> inst().macro.settings.choose(arg(2, "setting"), "")
            "strips" -> return inst().macro.saveStrips(java.io.File(shots.parentFile, "strips-${a[1]}.raw"))
            "respawn" -> return inst().macro.respawn()
            "claim" -> return inst().macro.claim()
            "macro" -> when (arg(2, "on|off")) { "on" -> { wanted.set(inst().id, true); inst().macro.start() }; "off" -> { wanted.set(inst().id, false); inst().macro.halt() }; else -> error("macro <id> on|off") }
            "panel" -> { inst(); panel.set(when (arg(2, "on|off")) { "on" -> true; "off" -> false; else -> error("panel <id> on|off") }) }
            "halt" -> { wanted.set(inst().id, false); inst().macro.halt() }
            "report" -> return (inst().macro.reporter ?: error("the macro of clone ${a[1]} is off; the report needs it"))
                .now(java.io.File(shots.parentFile, "report-${a[1]}.png"), send = a.getOrNull(2) == "send")
            "join" -> inst().join(arg(2, "link"))
            "collect" -> return when (arg(2, "on|off")) { "on" -> inst().collector.start(); "off" -> inst().collector.stop(); else -> error("collect <id> on|off") }
            "restart" -> inst().launch()
            "shot" -> return (inst().shot(shots, "manual-${System.currentTimeMillis()}") ?: error("no frame yet")).path
            else -> error("unknown command '${a[0]}'; $USAGE")
        }
        return ""
    }

    companion object {
        private const val PERIOD_SEC = 10L
        private val WALK = listOf(listOf("W", "S"), listOf("A", "D"))
    }
}
