// The hourly reports kept on the phone: a picture and a few numbers per hour, for the dashboard's "Reports" page.
// Entry points: Reports.save, list, picture. Every phone keeps the reports of its own clones.
// Not under out/, which every start of the daemon empties.
package bss.daemon

import bss.engine.Doing
import bss.engine.Hourly
import bss.engine.Report
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** [folder] belongs to one clone. The files are named after the second they were made, so a restart within the hour replaces nothing. */
class Reports(private val folder: File) {
    @Synchronized fun save(at: Long, report: Report, png: ByteArray) {
        folder.mkdirs()
        // The numbers come last and by renaming: an entry in the list always has its whole picture.
        File(folder, "$at.png").writeBytes(png)
        File(folder, "$at.tmp").run { writeText(numbers(at, report).toString()); check(renameTo(File(folder, "$at.json"))) { "cannot write $path" } }
        folder.listFiles().orEmpty().filter { f -> (f.name.substringBefore('.').toLongOrNull() ?: return@filter false) < at - KEEP_S }.forEach(File::delete)
    }

    /** Oldest first. A file that a power cut damaged is left out. */
    @Synchronized fun list(): JSONArray = JSONArray(folder.listFiles().orEmpty().filter { it.extension == "json" }.sortedBy { it.name }.mapNotNull { runCatching { JSONObject(it.readText()) }.getOrNull() })

    fun picture(at: String): ByteArray {
        require(NAME.matches(at)) { "no such report" }
        return File(folder, "$at.png").also { require(it.exists()) { "this report is not kept any more" } }.readBytes()
    }

    companion object {
        private const val KEEP_S = 7 * 86_400L
        private val NAME = Regex("\\d{1,12}")
        fun of(pkg: String) = Reports(File("/data/local/tmp/bss/reports", pkg))

        /** What the page shows without the picture. Times in seconds; honey is null if it could not be read. */
        fun numbers(at: Long, r: Report): JSONObject = JSONObject().put("at", at).put("start", r.start).put("earned", r.earned ?: JSONObject.NULL)
            .put("text", r.earned?.let(Hourly::short) ?: "").put("total", r.honey?.last()?.let(Hourly::short) ?: "")
            .put("gather", r.time(Doing.GATHER)).put("convert", r.time(Doing.CONVERT)).put("other", r.time(Doing.OTHER))
            .put("disconnects", r.stats.first { it.name == "Disconnects" }.lately)
    }
}
