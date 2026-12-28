// Sends embeds and pictures to a Discord webhook (what Natro's Status.ahk and StatMonitor.ahk send), one after the other in the background.
// The link is a password: it must never reach a log, so failures are told by their kind only. Entry points: Discord.message, picture.
package bss.daemon

import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject

class Discord(private val link: () -> String?, private val name: () -> String, private val log: (String) -> Unit) : AutoCloseable {
    private class Post(val embed: JSONObject, val png: ByteArray?)
    private val waiting = LinkedBlockingQueue<Post>(50)
    @Volatile private var open = true
    private val worker = thread(isDaemon = true, name = "discord", priority = Thread.MIN_PRIORITY) {
        var failed = false
        while (open || waiting.isNotEmpty()) {
            val post = waiting.poll(1, TimeUnit.SECONDS) ?: continue
            val problem = runCatching { send(together(post)) }.fold({ null }, ::kind)
            if (problem != null && !failed) log("Discord: $problem")
            failed = problem != null
        }
    }

    fun message(text: String, color: Int) { offer(Post(JSONObject().put("description", text.take(1500)).put("color", color), null)) }
    fun picture(title: String, png: ByteArray) { offer(Post(titled(title), png)) }
    /** Sends right now; fails with a message for the user. */
    fun pictureNow(title: String, png: ByteArray) = if (link() == null) error("no Discord webhook link is set") else try { send(Post(titled(title), png)) } catch (e: Exception) { error("Discord: ${kind(e)}") }

    private fun titled(title: String) = JSONObject().put("title", title).put("color", COLOR).put("image", JSONObject().put("url", "attachment://file.png"))
    private fun offer(p: Post) { if (link() != null && !waiting.offer(p)) log("Discord: too many messages; dropped one") }

    /** Messages that came in the meantime go out in one post, because Discord allows only a few posts per second. */
    private fun together(first: Post): Post {
        if (first.png != null) return first
        val text = StringBuilder(first.embed.getString("description"))
        while (text.length < 1500) { if (waiting.peek()?.png != null) break; text.append("\n").append((waiting.poll() ?: break).embed.getString("description")) }
        return Post(first.embed.put("description", text.toString().take(4000)), null)
    }

    private class Refused(val code: Int) : Exception()
    private fun kind(e: Throwable) = when {
        e is Refused && e.code in listOf(401, 403, 404) -> "the webhook link does not work any more (${e.code})"
        e is Refused -> "refused the message (${e.code})"
        e is java.io.IOException -> "no connection (${e.javaClass.simpleName})"
        else -> "could not send (${e.javaClass.simpleName})"
    }

    private fun send(post: Post) {
        val url = link() ?: error("no webhook link")
        for (attempt in 1..TRIES) {
            val wait = try {
                val (code, after) = request(url, post)
                when { code in 200..299 -> return; code == 429 || code >= 500 -> if (attempt == TRIES) throw Refused(code) else after; else -> throw Refused(code) }
            } catch (e: java.io.IOException) { if (attempt == TRIES) throw e; attempt * 3000L }
            Thread.sleep(wait)
        }
    }

    /** The answer's code, and how long Discord wants us to wait if there were too many. */
    private fun request(url: String, post: Post): Pair<Int, Long> {
        val payload = JSONObject().put("username", name()).put("embeds", JSONArray().put(post.embed)).put("allowed_mentions", JSONObject().put("parse", JSONArray()))
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 15_000; c.readTimeout = 30_000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "BSS-macro")
            val (type, body) = body(payload.toString(), post.png)
            c.setRequestProperty("Content-Type", type)
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
            val code = c.responseCode
            return code to ((c.getHeaderField("Retry-After")?.toDoubleOrNull() ?: 3.0) * 1000).toLong().coerceIn(500, 60_000)
        } finally { c.disconnect() }
    }

    override fun close() { open = false }

    companion object {
        const val COLOR = 14052794 // Natro's
        const val BAD = 15085139
        private const val TRIES = 4

        internal fun body(json: String, png: ByteArray?): Pair<String, ByteArray> {
            if (png == null) return "application/json" to json.toByteArray()
            val edge = "bss" + java.util.UUID.randomUUID().toString().replace("-", "")
            val out = java.io.ByteArrayOutputStream()
            fun text(s: String) = out.write(s.toByteArray())
            text("--$edge\r\nContent-Disposition: form-data; name=\"payload_json\"\r\nContent-Type: application/json\r\n\r\n$json\r\n")
            text("--$edge\r\nContent-Disposition: form-data; name=\"files[0]\"; filename=\"file.png\"\r\nContent-Type: image/png\r\n\r\n")
            out.write(png)
            text("\r\n--$edge--\r\n")
            return "multipart/form-data; boundary=$edge" to out.toByteArray()
        }
    }
}
