// Shell helpers: launching apps, and reading RAM and temperature. Also the timestamped sent-input log.
package bss.daemon

import java.io.File
import java.util.Locale

fun say(s: String) = println("${java.time.LocalTime.now().withNano(0)} $s")

/** Sleeps to an absolute System.nanoTime(), so errors do not add up. */
fun sleepUntil(t: Long) {
    while (true) {
        val left = t - System.nanoTime()
        if (left <= 0) return
        Thread.sleep(left / 1_000_000, (left % 1_000_000).toInt())
    }
}

/** Every event as it is sent; same clock as the test target's log. */
class SentLog(file: File) : AutoCloseable {
    private val out = file.bufferedWriter()
    @Synchronized fun log(id: Int, what: String) { out.write("${System.nanoTime()} $id $what\n"); out.flush() }
    @Synchronized override fun close() = out.close()
}

object Shell {
    fun run(vararg cmd: String): String {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        p.outputStream.close()
        return p.inputStream.bufferedReader().readText().also { p.waitFor() }
    }

    fun checkPackage(pkg: String) =
        require(Regex("[A-Za-z][\\w]*(\\.[A-Za-z][\\w]*)+").matches(pkg)) { "not a package name: '$pkg'" }

    fun launcherActivity(pkg: String): String =
        run("cmd", "package", "resolve-activity", "--brief", "-c", "android.intent.category.LAUNCHER", pkg)
            .trim().lines().last().trim()
            .also { require(it.startsWith("$pkg/")) { "$pkg is not installed or has no launcher activity" } }

    /** Android tells apps whether there is a keyboard, but works that out only when the display changes; on a busy phone that can
        be before our keyboard is ready. Roblox then ignores every key. Changing the density for a moment makes Android look again.
        Only while the app is stopped: it restarts an app that is running. */
    fun noticeKeyboard(displayId: Int, dpi: Int) {
        run("wm", "density", "${dpi + 1}", "-d", "$displayId")
        run("wm", "density", "$dpi", "-d", "$displayId") // not "reset": that can bring the density of the phone's own screen
    }

    fun launch(component: String, displayId: Int) =
        am("start", "--display", "$displayId", "-n", component)

    /** Always names the package, because every clone claims the same links. The link is never logged. */
    fun openLink(pkg: String, displayId: Int, link: String) =
        am("start", "--display", "$displayId", "-p", pkg, "-a", "android.intent.action.VIEW", "-d", link)

    private fun am(vararg args: String) {
        val out = run("am", *args)
        check("Error" !in out && "Exception" !in out) {
            "am ${args[0]} failed: " + out.lines().firstOrNull { "Error" in it || "Exception" in it }
                ?.replace(Regex("dat=\\S+"), "dat=<hidden>")?.replace(Regex("\\w+://\\S+"), "<link>")
        }
    }

    fun forceStop(pkg: String) { run("am", "force-stop", pkg) }
    fun pid(pkg: String): Int? = run("pidof", pkg).trim().split(' ').first().toIntOrNull()

    /** Display that holds the package's task, or null if it has none. */
    fun taskDisplay(pkg: String): Int? {
        var display: Int? = null
        for (l in run("am", "stack", "list").lines()) {
            Regex("^RootTask .*displayId=(\\d+)").find(l)?.let { display = it.groupValues[1].toInt() }
            if (Regex("taskId=\\d+: ${Regex.escape(pkg)}/").containsMatchIn(l)) return display
        }
        return null
    }
}

object Stats {
    private fun kb(path: String, key: String): Long = runCatching {
        File(path).useLines { ls -> ls.first { it.startsWith("$key:") } }.filter(Char::isDigit).toLong()
    }.getOrDefault(-1)

    private fun mb(kb: Long) = if (kb < 0) -1 else kb / 1024

    /** Memory of one process in MB: resident, and swapped out to zram. */
    fun rssMb(pid: Int) = mb(kb("/proc/$pid/status", "VmRSS"))
    fun swapMb(pid: Int) = mb(kb("/proc/$pid/status", "VmSwap"))
    fun availableMb() = mb(kb("/proc/meminfo", "MemAvailable"))
    fun swapFreeMb() = mb(kb("/proc/meminfo", "SwapFree"))

    /** Hottest sensor per type, e.g. "cpu=61.2 battery=38.0 throttle=0" (throttle: 0 none .. 6 shutdown). */
    fun temperatures(): String {
        val dump = Shell.run("dumpsys", "thermalservice")
        val now = dump.substringAfter("Current temperatures from HAL:", "").substringBefore("Current cooling")
        val names = mapOf(0 to "cpu", 1 to "gpu", 2 to "battery", 3 to "skin")
        val hottest = sortedMapOf<Int, Float>()
        for (m in Regex("mValue=([-\\d.]+), mType=(\\d+)").findAll(now)) {
            val type = m.groupValues[2].toInt()
            val value = m.groupValues[1].toFloatOrNull() ?: continue
            if (type in names) hottest[type] = maxOf(hottest[type] ?: value, value)
        }
        if (2 !in hottest) { // some ROMs only report the battery here
            Regex("temperature: (\\d+)").find(Shell.run("dumpsys", "battery"))
                ?.let { hottest[2] = it.groupValues[1].toInt() / 10f }
        }
        val status = Regex("Thermal Status: (\\d+)").find(dump)?.groupValues?.get(1) ?: "?"
        return hottest.entries.joinToString(" ") { "%s=%.1f".format(Locale.US, names[it.key], it.value) } +
            " throttle=$status"
    }
}
