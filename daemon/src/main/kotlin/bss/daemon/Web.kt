// The dashboard's HTTP server: a page, live JPEG frames, status JSON, and commands.
// Entry point: WebServer(daemon, address); the port itself is in Port.kt. It must only ever listen on a private address, see tailscaleAddress().
// Every request except the page and its files (FILES) needs the X-Token header; the page gets the token from the URL's #fragment.
package bss.daemon

import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import kotlin.concurrent.thread

const val WEB_PORT = 8720

/** This phone's Tailscale address. Mobile carriers use the same 100.64/10 range, so the VPN interface name must match too. */
fun tailscaleAddress(): InetAddress = NetworkInterface.getNetworkInterfaces().asSequence()
    .filter { it.name.startsWith("tun") || it.name.startsWith("tailscale") }
    .flatMap { it.inetAddresses.asSequence() }
    .firstOrNull { it is Inet4Address && isTailscale(it.address) }
    ?: error("Tailscale is not connected on this phone")

fun isTailscale(ip: ByteArray) = ip[0] == 100.toByte() && (ip[1].toInt() and 0xC0) == 64

class Request(val method: String, val path: String, val query: Map<String, String>, val token: String, val body: String)

/** Reads one HTTP request, or null at a clean end of the connection. Limits keep a bad client from using up memory. */
fun readRequest(input: InputStream): Request? {
    fun line(): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) return if (sb.isEmpty()) null else error("connection cut off")
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            check(sb.length < 4096) { "line too long" }
            sb.append(c.toChar())
        }
    }
    val start = (line() ?: return null).split(' ')
    check(start.size == 3) { "bad request line" }
    val headers = HashMap<String, String>()
    while (true) {
        val l = line() ?: error("connection cut off")
        if (l.isEmpty()) break
        check(headers.size < 60) { "too many headers" }
        headers[l.substringBefore(':').lowercase()] = l.substringAfter(':').trim()
    }
    val length = headers["content-length"]?.let { it.toIntOrNull() ?: error("bad length") } ?: 0
    check(length in 0..16_384) { "body too large" }
    val body = ByteArray(length)
    var n = 0
    while (n < length) n += input.read(body, n, length - n).also { check(it > 0) { "connection cut off" } }
    val query = start[1].substringAfter('?', "").split('&').filter { '=' in it }
        .associate { it.substringBefore('=') to it.substringAfter('=') }
    return Request(start[0], start[1].substringBefore('?'), query, headers["x-token"].orEmpty(), String(body))
}

class WebFile(val type: String, val resource: String)

/** The page itself. It holds nothing secret, so it needs no key. */
val FILES = mapOf("/" to WebFile("text/html; charset=utf-8", "/web/index.html"), "/style.css" to WebFile("text/css; charset=utf-8", "/web/style.css"),
    "/rubik.woff2" to WebFile("font/woff2", "/rubik/rubik.woff2")) +
    listOf("app.js", "overview.js", "settings.js", "reports.js", "control.js").associate { "/$it" to WebFile("text/javascript; charset=utf-8", "/web/$it") }

class WebServer(private val daemon: Daemon, address: () -> InetAddress) : AutoCloseable {
    private val token = loadToken()
    private val files = FILES.mapValues { (_, f) -> f.type to checkNotNull(javaClass.getResourceAsStream(f.resource)) { "${f.resource} is missing" }.readBytes() }
    private val port = Port(WEB_PORT, address)
    private val slots = Semaphore(MAX_CONNECTIONS)
    private val peers = runCatching { Peers.load(daemon.all().size + 1) }.getOrElse { say("ERROR accounts on other phones not shown: ${it.message}"); Peers.NONE }
    private val leases = ConcurrentHashMap<Pair<Int, String>, Long>()

    init {
        Sync.tell = peers::tell
        Sync.tellHoney = peers::honey
        daemon.breeze.peers = peers
        thread(isDaemon = true, name = "web") {
            while (!port.isClosed) port.accept()?.let { runCatching { accept(it) } }
        }
        thread(isDaemon = true, name = "web-port") { port.watch(5000, ::say) }
        thread(isDaemon = true, name = "web-leases") {
            while (!port.isClosed) { Thread.sleep(50); expireLeases() }
        }
    }

    private fun accept(s: Socket) {
        if (!slots.tryAcquire()) return s.close()
        thread(isDaemon = true, name = "web-client") {
            try {
                s.use {
                    s.soTimeout = 30_000
                    s.tcpNoDelay = true
                    val input = BufferedInputStream(s.getInputStream())
                    while (true) answer(readRequest(input) ?: break, s)
                }
            } catch (_: Exception) { // the browser went away
            } finally {
                slots.release()
            }
        }
    }

    private fun answer(r: Request, s: Socket) {
        fun send(code: Int, type: String, body: ByteArray, extra: String = "") {
            val head = "HTTP/1.1 $code ${if (code < 400) "OK" else "Error"}\r\nContent-Type: $type\r\n" +
                "Content-Length: ${body.size}\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\n" +
                "X-Frame-Options: DENY\r\nReferrer-Policy: no-referrer\r\n$extra\r\n"
            s.getOutputStream().run { write(head.toByteArray() + body); flush() }
        }
        fun text(code: Int, t: String) = send(code, "text/plain; charset=utf-8", t.toByteArray())

        if (r.method == "GET") files[r.path]?.let { (type, bytes) -> return send(200, type, bytes) }
        if (!MessageDigest.isEqual(r.token.toByteArray(), token.toByteArray())) return text(401, "wrong or missing key")
        try {
            when (r.method + r.path) {
                "GET/status" -> send(200, "application/json", peers.addTo(daemon.snapshot()).toString().toByteArray())
                "GET/settings" -> peers.find(r.query["id"])?.let { p -> p.ask("GET", "/settings?id=${p.there}").let { send(it.code, "application/json", it.body) } } ?: send(200, "application/json", daemon.instance(r.query["id"]).macro.settings.json().toString().toByteArray())
                "GET/frame" -> peers.find(r.query["id"])?.let { p ->
                    val f = p.ask("GET", "/frame?id=${p.there}&w=${r.query["w"]?.toIntOrNull() ?: 480}&q=${quality(r)}&after=${r.query["after"]?.toLongOrNull() ?: -1}")
                    send(f.code, "image/jpeg", f.body, f.frame?.let { "X-Frame: $it\r\n" } ?: "")
                } ?: run {
                    val screen = daemon.instance(r.query["id"]).screen
                    val after = r.query["after"]?.toLongOrNull() ?: -1
                    val end = System.nanoTime() + 5_000_000_000
                    while (screen.frameCount <= after && System.nanoTime() < end) Thread.sleep(10)
                    val seq = screen.frameCount
                    val jpeg = if (seq <= after) null else screen.jpeg(r.query["w"]?.toIntOrNull()?.coerceIn(160, 1920) ?: 480, quality(r))
                    if (jpeg == null) send(204, "image/jpeg", ByteArray(0)) else send(200, "image/jpeg", jpeg, "X-Frame: $seq\r\n")
                }
                // The hourly reports: a list of numbers, and the picture of one ("now": the hour so far).
                "GET/reports" -> peers.find(r.query["id"])?.let { p -> p.ask("GET", "/reports?id=${p.there}").let { send(it.code, "application/json", it.body) } } ?: daemon.instance(r.query["id"]).let {
                    send(200, "application/json", org.json.JSONObject().put("on", it.macro.status != "").put("since", it.macro.reporter?.since ?: 0).put("list", Reports.of(it.pkg).list()).toString().toByteArray())
                }
                "GET/report" -> {
                    val at = r.query["at"].orEmpty()
                    require(at == "now" || at.all(Char::isDigit)) { "no such report" }
                    peers.find(r.query["id"])?.let { p -> p.ask("GET", "/report?id=${p.there}&at=$at", readMs = 20_000).let { send(it.code, if (it.code < 400) "image/png" else "text/plain; charset=utf-8", it.body) } } ?: daemon.instance(r.query["id"]).let {
                        send(200, "image/png", if (at == "now") (it.macro.reporter?.takeIf { _ -> it.macro.status != "" } ?: error("its macro is off")).soFar() else Reports.of(it.pkg).picture(at))
                    }
                }
                "POST/cmd" -> {
                    val words = r.body.trim().split(Regex("\\s+"))
                    require(words[0] in ALLOWED) { "'${words[0]}' is not available from the dashboard" }
                    require(words[0] != "key" || words.last() == "up") { "use hold: it lets go by itself if the connection drops" }
                    if (words[0] in LOGGED) say("dashboard: ${words.take(2).joinToString(" ")}${if (words[0] == "macro" || words[0] == "panel") " ${words.last()}" else ""}") // never the join link
                    text(200, peers.command(words) { if (it[0] == "hold") hold(it) else daemon.command(it) })
                }
                else -> text(404, "not found")
            }
        } catch (e: java.io.IOException) {
            throw e
        } catch (e: Exception) {
            text(400, e.message ?: "$e")
        }
    }

    private fun quality(r: Request) = r.query["q"]?.toIntOrNull()?.coerceIn(30, 85) ?: 65

    /** "hold <id> <key>" keeps a key down only while the browser keeps repeating it, so a lost connection lets go. */
    private fun hold(w: List<String>): String {
        val id = daemon.instance(w.getOrNull(1)).id
        val key = Keys.canonical(w.getOrNull(2) ?: error("missing key"))
        synchronized(leases) {
            leases[id to key] = System.nanoTime() + LEASE_NS
            daemon.instance("$id").keyboard.set(key, true)
        }
        return ""
    }

    private fun expireLeases() = synchronized(leases) {
        val now = System.nanoTime()
        leases.filterValues { it < now }.keys.forEach { (id, key) ->
            leases.remove(id to key)
            runCatching { daemon.instance("$id").keyboard.set(key, false) }
        }
    }

    override fun close() { Sync.tell = {}; Sync.tellHoney = {}; daemon.breeze.peers = Peers.NONE; peers.close(); port.close() }

    internal companion object {
        const val MAX_CONNECTIONS = 24
        const val LEASE_NS = 1_000_000_000L
        internal val ALLOWED = setOf("walk", "tap", "key", "hold", "click", "drag", "wheel", "release", "restart", "join", "macro", "set", "unset", "copy", "choices", "take", "sync", "honey", "breeze", "flake", "report", "panel")

        /** Commands that explain later why a clone stopped or left the game. */
        val LOGGED = setOf("macro", "walk", "release", "restart", "join", "copy", "panel", "breeze")

        /** Kept across restarts, so a bookmark keeps working. Delete the file to get a new key. */
        fun loadToken(): String {
            val f = File("/data/local/tmp/bss/web.key")
            if (f.exists()) f.readText().trim().let { if (it.length >= 32) return it }
            val t = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
            f.delete(); f.createNewFile()
            f.setReadable(false, false); f.setReadable(true, true); f.setWritable(false, false); f.setWritable(true, true)
            f.writeText(t)
            return t
        }
    }
}
