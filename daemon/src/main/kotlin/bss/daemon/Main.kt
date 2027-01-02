// Entry point for app_process: "start" runs the daemon, anything else is sent to the running daemon.
package bss.daemon

import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Looper
import android.os.Process
import kotlin.system.exitProcess

const val USAGE = """commands:
  start <package1> [<package2>] [--no-walk] [--inject] [--hold-ms 2000] [--stagger 30] [--minutes 0]
        [--width 960] [--height 540] [--dpi 220] [--out /data/local/tmp/bss/out]
        [--web tailscale|<private ip>]   dashboard for a browser; off unless given
  status | walk on|off [id] | release [id] | stop
  tap <id> <key> [ms] | key <id> <key> down|up
  move <id> <x> <y> | click <id> <x> <y> [right] [touch]
  drag <id> <x1> <y1> <x2> <y2> [ms] [touch] | wheel <id> <x> <y> <notches>
  play <id> <Natro pattern or path> | code <id> <AHK code> | macro <id> on|off | respawn <id> | claim <id> | halt <id>
  set <id> [<name> [<value>]] | unset <id> <name> | copy <from id> <to id>   settings
  sync <Field> <seconds>   tad sync: tell every account that this field is boosted
  breeze [on|off | every <seconds> | clones <2,3>]   Cool Breeze: these clones use a snowflake in turn; the answer is its state
  flake <id> ready|use   one turn of that, sent by the timer
  report <id> [send]   the hourly report so far as a picture; send also posts it to Discord
  collect <id> on|off   save pictures of the field while gathering, to teach AI gather
  tokens [<picture.png> [<model folder>]]   try the token model; runs without the daemon
  panel <id> on|off   the screen of the phone this clone runs on; the macro goes on in the dark
  join <id> <link> | restart <id> | shot <id>"""

class Options(args: List<String>) {
    val packages: List<String>
    var walk = true; private set
    var inject = false; private set
    var holdMs = 2000L; private set
    var staggerSec = 30L; private set
    var minutes = 0L; private set // 0 = until stopped
    var width = 960; private set
    var height = 540; private set
    var dpi = 220; private set
    var web = ""; private set
    var out = "/data/local/tmp/bss/out"; private set

    init {
        val names = ArrayList<String>()
        val it = args.iterator()
        fun value(o: String) = if (it.hasNext()) it.next() else throw IllegalArgumentException("$o needs a value")
        fun number(o: String, range: LongRange) = value(o).toLongOrNull()?.takeIf { n -> n in range }
            ?: throw IllegalArgumentException("$o must be a number in $range")
        while (it.hasNext()) when (val a = it.next()) {
            "--no-walk" -> walk = false
            "--inject" -> inject = true
            "--hold-ms" -> holdMs = number(a, 1L..600_000L)
            "--stagger" -> staggerSec = number(a, 0L..600L)
            "--minutes" -> minutes = number(a, 0L..100_000L)
            "--width" -> width = number(a, 100L..4000L).toInt()
            "--height" -> height = number(a, 100L..4000L).toInt()
            "--dpi" -> dpi = number(a, 72L..800L).toInt()
            "--out" -> out = value(a)
            "--web" -> web = value(a).also {
                // Never on all interfaces: whoever reaches this page controls both accounts.
                require(it == "tailscale" || Regex("127\\.0\\.0\\.1|1(0|00)(\\.\\d{1,3}){3}|192\\.168(\\.\\d{1,3}){2}").matches(it)) { "--web needs tailscale or a private address" }
            }
            else -> { require(!a.startsWith("--")) { "unknown option $a" }; names += a }
        }
        require(names.size in 1..2) { "start needs one or two package names" }
        require(names.distinct().size == names.size) { "the two package names must be different" }
        // The folder is wiped at start, so keep it somewhere harmless.
        require(Regex("/data/local/tmp/bss/[\\w-]+").matches(out)) { "--out must be a folder directly in /data/local/tmp/bss" }
        packages = names
    }
}

fun main(args: Array<String>) {
    val code = try {
        if (args.isEmpty()) { println(USAGE); 2 } else if (args[0] == "start") start(args.drop(1)) else if (args[0] == "tokens") tryModel(args.drop(1)) else if (args[0] == "demo-report") demoReport(args.getOrElse(1) { DEMO }, args.getOrNull(2)) else send(args.joinToString(" "))
    } catch (e: IllegalArgumentException) {
        System.err.println("ERR ${e.message}\n$USAGE"); 2
    } catch (e: Throwable) {
        e.printStackTrace(); 1
    }
    System.out.flush()
    exitProcess(code)
}

private fun start(args: List<String>): Int {
    val opts = Options(args)
    opts.packages.forEach(Shell::checkPackage)
    check(Process.myUid() == SHELL_UID) { "run this as uid 2000 (shell), not uid ${Process.myUid()}" }
    @Suppress("DEPRECATION") Looper.prepareMainLooper()
    prepareProcess()
    Daemon(opts).run()
    return 0
}

private fun send(line: String): Int {
    val s = LocalSocket()
    try { s.connect(LocalSocketAddress(SOCKET)) } catch (_: java.io.IOException) {
        System.err.println("ERR the daemon is not running"); return 1
    }
    s.outputStream.write("$line\n".toByteArray())
    s.shutdownOutput()
    val reply = s.inputStream.bufferedReader().readLines()
    reply.forEach(::println)
    return if (reply.lastOrNull() == "OK") 0 else 1
}
