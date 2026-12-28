// Starts the daemon on this phone or on another one over adb. Entry points: Starter.here, Starter.there, Starter.pair, workerAddress.
package bss.viewer

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import io.github.muntashirakon.adb.AdbPairingRequiredException
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit

class Problem(message: String) : Exception(message)

class Starter(private val context: Context, private val say: (String) -> Unit) {
    /** This phone, through its own wireless debugging. [mode] is for up.sh: "" switches all macros on, "check" only repairs. */
    fun here(mode: String = "") {
        var fresh = wirelessOn()
        var end = System.nanoTime() + (if (fresh) 40 else 3) * 1_000_000_000L
        var refused = false
        while (true) {
            for (port in Ports.open()) {
                try {
                    Adb(context).use { adb ->
                        adb.setTimeout(6, TimeUnit.SECONDS)
                        if (adb.connect(Ports.HOME, port)) { keepRight(adb); up(adb, mode); return KeepAlive.on(context) }
                    }
                } catch (_: AdbPairingRequiredException) { refused = true
                } catch (p: Problem) { throw p
                } catch (_: Exception) { } // some other app's port
            }
            if (refused) break
            if (System.nanoTime() > end) {
                if (fresh || !mayWrite()) break
                // "On", but no port: after Android restarted it can hang. Off and on again helps.
                Settings.Global.putInt(context.contentResolver, WIRELESS, 0)
                Thread.sleep(2000)
                fresh = wirelessOn()
                end = System.nanoTime() + 40_000_000_000L
            }
            Thread.sleep(1500)
        }
        throw Problem(if (refused) "this phone does not know the app yet; tap Pair" else "wireless debugging is off, or this phone was never paired; tap Pair")
    }

    /** A phone that keeps adb open on a fixed port, like the rooted worker phone. The first time it asks on its own screen. */
    fun there(host: String, port: Int = 5555) {
        if (!Ports.answers(host, port, 5000)) throw Problem("no answer from $host; is it on, with Tailscale connected?")
        say("connecting; if that phone asks, tap \"Always allow\" there")
        Adb(context).use { adb ->
            adb.setTimeout(45, TimeUnit.SECONDS)
            val ok = try { adb.connect(host, port) } catch (e: Exception) { throw Problem("that phone did not let the app in: ${e.message ?: e.javaClass.simpleName}") }
            if (!ok) throw Problem("that phone did not let the app in; tap \"Always allow\" on its screen")
            up(adb)
        }
    }

    private fun up(adb: Adb, mode: String = "") {
        var last = ""
        adb.run("sh /data/local/tmp/bss/up.sh $mode 2>&1") { last = it; say(it) }
        if (!last.startsWith("OK")) throw Problem(if (last.startsWith("ERROR")) last.removePrefix("ERROR ") else "it stopped without saying why")
    }

    private fun mayWrite() = context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** So that the app can switch wireless debugging on by itself after the next reboot. Some phones refuse; then the user does it. */
    private fun keepRight(adb: Adb) {
        val me = context.packageName
        if (!mayWrite()) runCatching { adb.run("pm grant $me ${Manifest.permission.WRITE_SECURE_SETTINGS} 2>&1") {} }
        // So that Android lets the app look after the macro (KeepAlive). 10008 is Xiaomi's "Autostart"; other phones do not know it.
        if (!context.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(me))
            runCatching { adb.run("dumpsys deviceidle whitelist +$me; appops set $me 10008 allow 2>&1") {} }
    }

    /** True if it had to be switched on. Android then asks once per Wi-Fi network, and shows no port until that is answered. */
    private fun wirelessOn(): Boolean {
        if (Settings.Global.getInt(context.contentResolver, WIRELESS, 0) == 1 || !mayWrite()) return false
        say("switching wireless debugging on; if Android asks, tick \"Always allow on this network\" and tap Allow")
        Settings.Global.putInt(context.contentResolver, WIRELESS, 1)
        return true
    }

    /** The pairing box opens a port of its own, so only ports that were not there [before] are tried. */
    fun pair(code: String, before: Set<Int>) {
        val ports = Ports.open().filter { it !in before }
        for (port in ports) {
            val done = runCatching { Adb(context).use { it.pair(Ports.HOME, port, code) } }.getOrDefault(false)
            if (done) return
        }
        throw Problem(if (ports.isEmpty()) "the pairing box is not open" else "that code did not work; open a new pairing box")
    }

    companion object {
        private const val WIRELESS = "adb_wifi_enabled"

        /** The phone the dashboard runs on, unless that is this one. */
        fun workerAddress(link: String?, own: Set<String> = ownAddresses()): String? =
            link?.let(DashboardLink::parse)?.removePrefix("http://")?.substringBefore(':')?.takeIf { it !in own && !it.startsWith("127.") }

        /** Cheap sign of a healthy daemon on this phone: a stuck one ends itself, and its dashboard with it. */
        fun dashboardHere() = ownAddresses().filter { it.startsWith("100.") }.any { Ports.answers(it, 8720, 1500) }

        private fun ownAddresses() = runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence().flatMap { it.inetAddresses.asSequence() }.mapNotNull { it.hostAddress }.toSet()
        }.getOrDefault(emptySet())
    }
}
