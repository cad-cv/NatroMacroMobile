// Saves pictures of the field while the macro gathers, to teach the token model. Command: collect <id> on|off. Off after a restart of the daemon.
// They show names and chat of other players: they stay in /data/local/tmp/bss/tokens until "scripts/bss.sh pictures" copies them.
package bss.daemon

import android.graphics.Bitmap
import bss.engine.Hud
import bss.engine.Overview
import bss.engine.Tokens
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.concurrent.thread
import kotlin.random.Random

class Collector(private val instance: Instance) : AutoCloseable {
    private var worker: Thread? = null
    @Volatile var on = false
        private set

    @Synchronized fun start(): String {
        val there = count()
        check(there < MOST) { "there are $there pictures of clone ${instance.id} already; fetch and delete them first" }
        if (!on) {
            on = true
            worker = thread(isDaemon = true, name = "collect-${instance.id}", priority = Thread.MIN_PRIORITY) {
                try { work() } catch (_: InterruptedException) {} catch (e: Exception) { say("[${instance.id}] ERROR collecting pictures: $e") } finally { on = false }
            }
        }
        return "collecting while clone ${instance.id} gathers, up to $MOST pictures; $there there now"
    }

    @Synchronized fun stop(): String {
        on = false
        worker?.run { interrupt(); join(2000) }
        worker = null
        return "${count()} pictures of clone ${instance.id} in $DIR"
    }

    override fun close() { stop() }

    private fun count() = DIR.list()?.count { it.startsWith("${instance.id}-") && it.endsWith(".jpg") } ?: 0

    /** Two pictures shortly after each other show the same tokens from two places, which measures the camera; then a pause, for variety. */
    private fun work() {
        DIR.mkdirs()
        var session = ""
        var number = 0
        var left = MOST - count()
        while (on && left > 0) {
            val status = instance.macro.status
            if (Overview.step(status) != 1) { session = ""; Thread.sleep(500); continue }
            if (session == "") {
                session = "${instance.id}-${LocalDateTime.now().format(STAMP)}-${status.substringAfter(" in ").filter(Char::isLetter)}"
                number = 0
            }
            for (i in 0..1) { // an even number and the next one belong together
                if (save("$session-%04d.jpg".format(java.util.Locale.ROOT, number + i))) left--
                Thread.sleep(700)
            }
            number += 2
            Thread.sleep(4000 + Random.nextLong(4000))
        }
        say("[${instance.id}] collected ${count()} pictures")
    }

    private fun save(name: String): Boolean {
        if (instance.screen.frameAgeMs > 500) return false
        val f = instance.screen.frame()?.takeIf(Hud::visible) ?: return false
        val tmp = File(DIR, "$name.tmp")
        tmp.outputStream().use { Bitmap.createBitmap(f.pixels, f.width, f.height, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 95, it) }
        check(tmp.renameTo(File(DIR, name))) { "could not save $name" }
        instance.macro.trail?.let { t -> t.at(f.nanos - Tokens.LAG_NS)?.let { s ->
            File(DIR, "spots.csv").appendText("%s,%.2f,%.2f,%d,%d,%d,%d,%d\n".format(java.util.Locale.ROOT, name, s.x, s.y, s.heading, t.tilt, t.zoom, if (t.shiftLock) 1 else 0, t.laps))
        } }
        return true
    }

    private companion object {
        val DIR = File("/data/local/tmp/bss/tokens")
        val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
        const val MOST = 600 // about 150 MB
    }
}
