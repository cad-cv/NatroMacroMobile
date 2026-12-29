// Accounts on other phones, shown and controlled on this phone's dashboard. The other phone runs its own daemon.
// PEERS holds one account per line: "<address>:<port> <that dashboard's key> <its number there>". Entry point: Peers.
// Their keys stay on this phone: the browser only ever has the key of this dashboard.
package bss.daemon

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class Reply(val code: Int, val body: ByteArray, val frame: String?) {
    val text get() = String(body)
}

/** One account on another phone; [id] is its number on this dashboard. */
class Peer(val id: Int, private val address: String, private val key: String, val there: Int) {
    @Volatile private var last: JSONObject? = null
    @Volatile private var seenAt = 0L

    /** Fails with a message for the user, never with an IOException: Web.kt takes that for a browser that went away. */
    fun ask(method: String, path: String, body: String? = null, readMs: Int = 7000): Reply {
        val reply = try { request(method, path, body, readMs) } catch (e: java.io.IOException) {
            error("clone $id does not answer; is its phone on, with Tailscale and the macro running?")
        }
        check(reply.code != 401) { "clone $id's phone refuses the saved key" }
        return reply
    }

    private fun request(method: String, path: String, body: String?, readMs: Int): Reply {
        val c = URL("http://$address$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 2500
        c.readTimeout = readMs
        c.setRequestProperty("X-Token", key)
        if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
        val code = c.responseCode
        val bytes = (if (code < 400) c.inputStream else c.errorStream)?.use { it.readBytes() } ?: ByteArray(0)
        return Reply(code, bytes, c.getHeaderField("X-Frame"))
    }

    fun command(line: String): String = ask("POST", "/cmd", line, 20_000).let { if (it.code < 400) it.text else error("clone $id: ${it.text}") }

    fun refresh() {
        val all = JSONObject(ask("GET", "/status", readMs = 4000).text)
        val list = all.getJSONArray("instances")
        last = (0 until list.length()).map(list::getJSONObject).first { it.getInt("id") == there }.put("system", all.optString("system"))
        seenAt = System.nanoTime()
    }

    /** What it said last, under its number here. After [STALE_NS] without an answer it counts as offline. */
    fun snapshot(): JSONObject {
        val known = last
        val age = System.nanoTime() - seenAt
        val offline = known == null || age > STALE_NS
        val s = JSONObject((known ?: UNSEEN).toString()).put("id", id).put("offline", offline)
        if (offline) s.put("frameAgeMs", if (known == null) 0 else known.optLong("frameAgeMs") + age / 1_000_000)
        return s
    }

    companion object {
        const val STALE_NS = 10_000_000_000L
        private val UNSEEN = JSONObject("""{"package":"","display":-1,"frames":0,"walking":false,"macro":"","macroAgeS":0,"step":-1,"leaveAt":null,"bag":null,
            "nectar":[],"planters":[],"trips":[],"keys":[],"restarts":0,"running":false,"ramMb":-1,"swapMb":-1,"warnings":"","system":""}""")

        /** Reads PEERS; [first] is the number of the first one. A line it cannot use is an error, so a typo does not go unnoticed. */
        fun parse(text: String, first: Int): List<Peer> = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.mapIndexed { i, l ->
            val w = l.split(Regex("\\s+"))
            require(w.size == 3 && Regex("100(\\.\\d{1,3}){3}:\\d+|127\\.0\\.0\\.1:\\d+").matches(w[0]) && (w[2].toIntOrNull() ?: 0) > 0) { "line ${i + 1} of the peers file must be: <Tailscale address>:<port> <key> <number>" }
            Peer(first + i, w[0], w[1], w[2].toInt())
        }
    }
}

/** All of them. Asks for their status in the background, only while somebody looks, so a phone that is off never slows the page down. */
class Peers(val list: List<Peer>) : AutoCloseable {
    @Volatile private var wantedAt = 0L
    @Volatile private var open = true

    init {
        for (p in list) thread(isDaemon = true, name = "peer-${p.id}") {
            while (open) {
                val watched = System.nanoTime() - wantedAt < 6_000_000_000
                if (watched) runCatching { p.refresh() }
                Thread.sleep(if (watched) 1000 else 200)
            }
        }
    }

    /** Tad sync: tells every other phone, again and again until it answers, the boost ends or a newer one comes. */
    fun tell(b: bss.engine.Boost) = list.forEach { p ->
        thread(isDaemon = true, name = "sync-${p.id}") {
            var failed = false
            while (open && Sync.now() === b) {
                val e = runCatching { p.command(Sync.line(b)) }.exceptionOrNull()
                if (e == null) { say("tad sync: clone ${p.id}'s phone knows"); break }
                if (!failed) say("tad sync: ${e.message}; trying again")
                failed = true
                Thread.sleep(5000)
            }
        }
    }

    /** Tad sync: the leader makes honey. Said again every few seconds, so one that gets lost does not matter. */
    fun honey() = list.forEach { p -> thread(isDaemon = true, name = "honey-${p.id}") { runCatching { p.command("honey") } } }

    fun find(id: String?) = list.firstOrNull { it.id == id?.toIntOrNull() }
    fun addTo(status: JSONObject): JSONObject {
        wantedAt = System.nanoTime()
        val all = status.getJSONArray("instances")
        list.forEach { all.put(it.snapshot()) }
        return status
    }

    /** Runs a dashboard command where its clone lives; [here] runs it on this phone. */
    fun command(w: List<String>, here: (List<String>) -> String): String {
        if (w[0] == "copy") return copy(w, here)
        if (w[0] == "release" && w.size == 1) { // "Stop all": this phone first, and a phone that is off must not keep another one running
            here(w)
            val failed = inParallel { it.command("release ${it.there}") }
            check(failed.isEmpty()) { failed.joinToString("; ") }
            return ""
        }
        val at = if (w[0] == "walk") 2 else 1
        val p = find(w.getOrNull(at)) ?: return here(w)
        return p.command(w.toMutableList().also { it[at] = "${p.there}" }.joinToString(" "))
    }

    private fun inParallel(act: (Peer) -> Unit): List<String> {
        val problems = java.util.Collections.synchronizedList(ArrayList<String>())
        list.map { p -> thread(isDaemon = true) { runCatching { act(p) }.onFailure { problems += it.message ?: "$it" } } }.forEach { it.join(TimeUnit.SECONDS.toMillis(25)) }
        return problems
    }

    /** Between two phones the values travel one by one, as if typed in; [here] gives and takes them on this phone. */
    private fun copy(w: List<String>, here: (List<String>) -> String): String {
        val from = find(w.getOrNull(1)); val to = find(w.getOrNull(2))
        if (from == null && to == null) return here(w)
        require(w.size == 3 && w[1] != w[2]) { "copy needs two different instances" }
        fun read(p: Peer?, id: String) = JSONObject(p?.command("choices ${p.there}") ?: here(listOf("choices", id)))
        val values = read(from, w[1])
        return if (to == null) here(listOf("take", w[2], encode(values))) else to.command("take ${to.there} ${encode(values)}")
    }

    override fun close() { open = false }

    companion object {
        const val PATH = "/data/local/tmp/bss/peers"
        val NONE = Peers(emptyList())
        fun load(first: Int): Peers = File(PATH).let { if (it.exists()) Peers(Peer.parse(it.readText(), first)) else NONE }
        /** One word, because a command is split at its spaces. */
        fun encode(o: JSONObject): String = URLEncoder.encode(o.toString(), "UTF-8")
        fun decode(s: String) = JSONObject(java.net.URLDecoder.decode(s, "UTF-8"))
    }
}
