// Android can restart itself without a reboot of the phone. This process survives that, but every connection it has to Android is dead for good:
// it looked "running" for 20 minutes and could do nothing. Entry points: Android.lost, Android.giveUp, Wanted (which macros should be on).
package bss.daemon

import android.annotation.SuppressLint
import android.os.IBinder
import java.io.File

object Android {
    private val activity by lazy(::service)

    @SuppressLint("PrivateApi") // the same service that starts the clones
    private fun service() = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "activity") as IBinder

    fun remember() { check(activity.pingBinder()) { "Android does not answer" } }

    /** True once the Android that this process was started under is gone. */
    fun lost() = !activity.pingBinder()

    /** Ends at once; the watcher ("up.sh keep") starts a new daemon with the macros of [Wanted] when Android is back. */
    fun giveUp() {
        say("ERROR Android restarted itself; ending, so that the watcher starts the macro program again")
        System.out.flush()
        Runtime.getRuntime().halt(1) // an ordinary end would talk to the Android that is gone
    }
}

/** The numbers of the clones whose macro the user wants on, kept in a file for up.sh. Cleared by "stop". */
class Wanted(private val file: File) {
    private val ids = java.util.TreeSet<Int>()
    @Synchronized fun set(id: Int, on: Boolean) { if (if (on) ids.add(id) else ids.remove(id)) save() }
    @Synchronized fun clear() { ids.clear(); save() }
    private fun save() { runCatching { file.writeText(ids.joinToString(" ")) }.onFailure { say("ERROR could not note which macros are on: $it") } }
}
