// Cool Breeze for the daemon: the one timer (CoolBreeze.kt) on its own thread, its saved settings, and the way to accounts on this and other phones.
// Entry points: Breeze.command ("breeze ..."), json (for /status).
package bss.daemon

import bss.engine.CoolBreeze
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.concurrent.thread

class Breeze(private val instances: () -> List<Instance>) : AutoCloseable {
    /** Set by the dashboard's server, which knows the other phones. */
    @Volatile var peers = Peers.NONE
    private val saved = SavedValues(File("/data/local/tmp/bss/config/cool-breeze.ini"))
    private val values = saved.load()
    private val timer = CoolBreeze(SystemClock, values::getProperty, { name, value -> values.setProperty(name, value); saved.save(values) },
        { instances().map { it.id } + peers.list.map { it.id } }, { id -> send(id, "ready").ifEmpty { null } }, { id -> send(id, "use") }, { say("cool breeze: $it") })
    private val thread = thread(isDaemon = true, name = "breeze") { try { timer.run() } catch (_: InterruptedException) { } catch (e: Throwable) { say("ERROR cool breeze stopped: $e") } }

    private fun send(id: Int, what: String): String {
        val p = peers.find("$id") ?: return (instances().firstOrNull { it.id == id } ?: error("there is no clone $id")).macro.flake(what)
        return p.ask("POST", "/cmd", "flake ${p.there} $what", if (what == "use") 6000 else 2000).let { if (it.code < 400) it.text.trim() else error(it.text) }
    }

    /** "on", "off", "every <seconds>", "clones <2,3>" or nothing; answers with the state. */
    fun command(a: List<String>): String {
        when (a.getOrNull(0)) {
            null -> Unit
            "on" -> timer.switch(true)
            "off" -> timer.switch(false)
            "every" -> timer.interval(a.getOrElse(1) { "" })
            "clones" -> timer.choose(a.getOrElse(1) { "" })
            else -> error("breeze on|off | breeze every <seconds> | breeze clones <2,3>")
        }
        return json().toString()
    }

    fun json(): JSONObject = timer.state().let { s ->
        JSONObject().put("on", s.on).put("every", s.every).put("clones", JSONArray(s.clones)).put("next", s.next ?: JSONObject.NULL).put("leftMs", s.leftMs).put("stopped", s.stopped)
            .put("troubles", JSONArray(s.troubles.map { (id, why) -> JSONObject().put("id", id).put("why", why) }))
    }

    override fun close() { thread.interrupt(); thread.join(3000) }
}
