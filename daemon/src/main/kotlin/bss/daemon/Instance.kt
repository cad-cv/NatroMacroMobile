// One clone: its display, keyboard, mouse and walk loop. Instances share nothing but the log.
package bss.daemon

import bss.engine.Absence
import java.io.File

/** Values that are slow to fetch, refreshed every 10 s by report(). */
class Health(val pid: Int?, val ramMb: Long, val swapMb: Long, val warnings: String)

class Instance(val id: Int, val pkg: String, opts: Options, sent: SentLog) : AutoCloseable {
    private val component = Shell.launcherActivity(pkg)
    private val dpi = opts.dpi
    val screen = Screen(id, opts.width, opts.height, opts.dpi)
    val keyboard: Keyboard = try {
        if (opts.inject) InjectKeyboard(sent, id, screen.displayId)
        else UhidKeyboard(sent, id, screen.displayId, screen.uniqueId)
    } catch (e: Exception) {
        screen.close()
        throw e
    }
    val touch = Touch(sent, id, screen.displayId)
    val stick = Stick(touch)
    val mouse = Mouse(sent, id, screen.displayId, touch)
    val macro = MacroRunner(this)
    val gauges = Gauges(screen)
    val collector = Collector(this)
    private val absence = Absence(macro.settings::own) { name, value -> macro.settings[name] = value }
    @Volatile private var walker: Thread? = null
    val walking get() = walker?.isAlive == true
    @Volatile var health: Health? = null
        private set
    @Volatile var restarts = 0
        private set
    @Volatile private var launched = false
    @Volatile private var launchedAt = 0L
    private val launching = Any()
    private var reportedFrames = 0L
    private var reportedAt = System.nanoTime()

    /** Stops a running copy first: an existing task could otherwise stay on the phone's own screen. */
    fun launch() = coldStart { Shell.launch(component, screen.displayId) }

    /** Restarts the clone straight into the link: Roblox ignores links while it shows its home screen. */
    fun join(link: String) = coldStart { Shell.openLink(pkg, screen.displayId, link) }

    private fun coldStart(open: () -> Unit) = synchronized(launching) {
        Shell.forceStop(pkg)
        Shell.noticeKeyboard(screen.displayId, dpi)
        launchedAt = System.nanoTime()
        gauges.forget()
        absence.restarted()
        open()
        launched = true
    }

    /** Called every 10 seconds. The first seconds after a start may still show the old picture. */
    fun notePresence() {
        if (System.nanoTime() - launchedAt < 8_000_000_000 || !gauges.inGame()) return
        absence.seen(System.currentTimeMillis() / 1000)?.let { say("[$id] in the game again; was away for ${it / 60} minutes, planter times moved by that") }
    }

    @Synchronized fun startWalk(keys: List<String>, holdMs: Long, startNs: Long) {
        stopWalk()
        walker = Thread({
            var t = startNs
            try {
                while (true) for (k in keys) {
                    sleepUntil(t)
                    keyboard.set(k, true)
                    t += holdMs * 1_000_000
                    sleepUntil(t)
                    keyboard.set(k, false)
                    t += GAP_MS * 1_000_000
                }
            } catch (_: InterruptedException) {
            } catch (e: Exception) {
                say("[$id] ERROR walk stopped: $e")
            } finally {
                keys.forEach { keyboard.set(it, false) }
            }
        }, "walk-$id").apply { priority = Thread.MAX_PRIORITY; start() }
    }

    @Synchronized fun stopWalk() {
        walker?.run { interrupt(); join() }
        walker = null
    }

    fun tap(key: String, ms: Long) {
        keyboard.set(key, true)
        try { Thread.sleep(ms) } finally { keyboard.set(key, false) }
    }

    /** Relaunches a clone whose process is gone. Returns true if it had died. */
    fun reviveIfDead(): Boolean = synchronized(launching) {
        // A start needs a moment before its process exists; restarting then would lose a join link.
        if (!launched || System.nanoTime() - launchedAt < 5_000_000_000 || Shell.pid(pkg) != null) return false
        restarts++
        say("[$id] ERROR $pkg died; restarting it (restart $restarts)")
        keyboard.releaseAll()
        launch()
        return true
    }

    /** One log line; fps is the average since the previous call. */
    @Synchronized fun report(): String {
        val now = System.nanoTime()
        val frames = screen.frameCount
        val fps = (frames - reportedFrames) * 1e9 / (now - reportedAt)
        reportedFrames = frames
        reportedAt = now
        val pid = Shell.pid(pkg)
        val on = Shell.taskDisplay(pkg)
        val warn = buildString {
            if (pid != null && on != screen.displayId) append(" WARN:app-is-on-display-$on")
            if (screen.rotation != 0) append(" WARN:rotated-so-clicks-will-miss")
            if (screen.frameAgeMs > 3000) append(" WARN:frozen")
        }
        val h = Health(pid, pid?.let(Stats::rssMb) ?: -1, pid?.let(Stats::swapMb) ?: -1, warn.trim())
        health = h
        return "[$id] fps=%.1f frameAgeMs=%d ramMb=%d swapMb=%d pid=%s display=%d rot=%d restarts=%d keys=%s%s".format(
            java.util.Locale.US, fps, screen.frameAgeMs, h.ramMb, h.swapMb,
            pid ?: "-", screen.displayId, screen.rotation, restarts, keyboard.heldKeys().joinToString("+").ifEmpty { "-" }, warn)
    }

    fun shot(dir: File, name: String): File? =
        File(dir, "$id-$name.png").takeIf { screen.savePng(it) }

    /** Keys go up first, while the app can still see it. */
    override fun close() {
        launched = false
        runCatching { collector.close() }
        runCatching { macro.halt() }
        runCatching { stopWalk() }
        runCatching { keyboard.releaseAll() }
        Thread.sleep(100)
        Shell.forceStop(pkg)
        keyboard.close()
        screen.close()
    }

    private companion object { const val GAP_MS = 50L } // over one frame at 30 fps
}
