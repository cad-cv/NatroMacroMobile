// PC tests for the settings file: a reboot that wipes it must not lose the settings.
package bss.daemon

import java.io.File
import java.util.Properties
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SavedValuesTest {
    @get:Rule val dir = TemporaryFolder()
    private fun saved(vararg v: Pair<String, String>) = File(dir.root, "config/a.ini").also { f ->
        SavedValues(f).save(Properties().apply { v.forEach { setProperty(it.first, it.second) } })
        SavedValues.settle()
    }

    @Test fun keepsSettings() = assertEquals("Pine Tree", SavedValues(saved("FieldName1" to "Pine Tree")).load().getProperty("FieldName1"))

    @Test fun usesTheBackupIfTheFileIsWiped() {
        val f = saved("ServerLink" to "https://x/?a=b", "TadSync" to "Follow")
        for (broken in listOf("\u0000".repeat(1222), "", "\u0000\u0000\nLastClock=5\n")) {
            f.writeText(broken)
            assertEquals(mapOf<Any, Any>("ServerLink" to "https://x/?a=b", "TadSync" to "Follow"), SavedValues(f).load().toMap())
        }
        f.delete()
        assertEquals("Follow", SavedValues(f).load().getProperty("TadSync"))
    }

    @Test fun startsEmptyWithoutFiles() = assertEquals(0, SavedValues(File(dir.root, "none.ini")).load().size)
}
