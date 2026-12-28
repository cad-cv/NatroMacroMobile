// A settings file that survives a sudden reboot: the newest version, plus a backup that is forced onto the storage.
// Without that a reboot can leave the file full of zero bytes. Entry points: SavedValues.load, save.
package bss.daemon

import java.io.File
import java.io.FileOutputStream
import java.util.Properties
import java.util.concurrent.Executors

class SavedValues(private val file: File) {
    private val backup = File(file.path + ".bak")

    fun load(): Properties = read(file) ?: read(backup)?.also { say("WARN ${file.name} is damaged or missing; using its backup") } ?: Properties()

    /** The caller may be walking, and forcing data onto the storage can take a while, so the backup is written on its own thread. */
    fun save(values: Properties) {
        file.parentFile!!.mkdirs()
        val copy = Properties().apply { putAll(values) }
        write(file, copy, false)
        writer.execute { runCatching { write(backup, copy, true) }.onFailure { say("WARN no backup of ${file.name}: $it") } }
    }

    private fun write(to: File, values: Properties, force: Boolean) {
        val tmp = File(to.path + ".tmp")
        FileOutputStream(tmp).use { out ->
            values.store(out.writer().buffered(), null)
            if (force) out.fd.sync()
        }
        check(tmp.renameTo(to)) { "cannot save the settings" }
    }

    /** Null if there is nothing usable in it. */
    private fun read(f: File): Properties? {
        val text = if (f.exists()) f.readText() else return null
        if (text.isBlank() || '\u0000' in text) return null
        return Properties().apply { load(text.reader()) }
    }

    companion object {
        private val writer = Executors.newSingleThreadExecutor { Thread(it, "settings-backup").apply { isDaemon = true } }
        /** Waits until the backups asked for so far are written; for tests. */
        fun settle() { writer.submit {}.get() }
    }
}
