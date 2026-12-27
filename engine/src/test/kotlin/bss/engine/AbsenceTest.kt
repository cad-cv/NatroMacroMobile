// Planters pause and the Wealth Clock starts again when an account leaves the game.
package bss.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AbsenceTest {
    private val saved = HashMap<String, String>()
    private fun absence() = Absence(saved::get) { name, value -> saved[name] = value }

    @Test fun plantersPauseWhileAway() {
        saved += mapOf("LastInGame" to "1000", "PlanterName1" to "PlasticPlanter", "PlanterHarvestTime1" to "5000",
            "PlanterName2" to "None", "PlanterHarvestTime2" to "4000", "PlanterName3" to "CandyPlanter", "PlanterHarvestTime3" to "900", "LastClock" to "500")
        assertEquals(2000L, absence().seen(3000))
        assertEquals("7000", saved["PlanterHarvestTime1"])
        assertEquals("an empty slot", "4000", saved["PlanterHarvestTime2"])
        assertEquals("was ready before leaving, so it still is", "2900", saved["PlanterHarvestTime3"])
        assertEquals("3000", saved["LastClock"])
        assertEquals("only after another hour", null, Jobs.due(3000 + 3600, null) { if (it == "ClockCheck") "1" else saved[it] }?.title)
        assertEquals("Wealth Clock", Jobs.due(3000 + 3601, null) { if (it == "ClockCheck") "1" else saved[it] }?.title)
    }

    @Test fun nothingMovesWhileInTheGame() {
        saved += mapOf("PlanterName1" to "PlasticPlanter", "PlanterHarvestTime1" to "5000")
        val a = absence()
        assertEquals("no earlier time known", 0L, a.seen(1000))
        assertNull(a.seen(1010))
        assertEquals("written once a minute", "1000", saved["LastInGame"])
        assertNull(a.seen(1070))
        assertEquals("1070", saved["LastInGame"])
        assertNull("covered for ten minutes, but the app kept running", a.seen(1670))
        assertEquals("5000", saved["PlanterHarvestTime1"])
        assertEquals("1000", saved["LastClock"])
        a.restarted()
        assertEquals(130L, a.seen(1800))
        assertEquals("5130", saved["PlanterHarvestTime1"])
    }
}
