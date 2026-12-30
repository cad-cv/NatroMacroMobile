// What the dashboard says about a clone: the step, planters, next trips, and which settings a copy takes along.
package bss.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverviewTest {
    private val now = 1_000_000L

    @Test fun steps() {
        for ((status, step) in listOf("traveling to Pine Tree" to 0, "traveling to the Glue Dispenser (attempt 2)" to 0, "gathering in Pine Tree" to 1,
            "the bag is 95% full; going home" to 2, "respawning" to 2, "making honey" to 3, "making honey from the balloon" to 3, "joining the game" to -1, "problem 1: not at the hive" to -1, "" to -1))
            assertEquals(status, step, Overview.step(status))
    }

    @Test fun whenTheBagIsFullEnough() {
        val own = mapOf("FieldName1" to "Rose", "FieldName2" to "Pine Tree", "FieldUntilPack2" to "80")
        assertEquals(80, Overview.leaveAt("gathering in Pine Tree", own::get))
        assertEquals(95, Overview.leaveAt("gathering in Rose", own::get))
        assertEquals(95, Overview.leaveAt("gathering in Sunflower") { null })
        assertNull(Overview.leaveAt("making honey", own::get))
        assertNull("the field was changed meanwhile", Overview.leaveAt("gathering in Clover", own::get))
    }

    @Test fun plantersShowHowFarTheyAre() {
        val nectar = Planters.grow("Rose", "Blue Clay").nectar
        val own = mapOf("PlanterName1" to "Blue Clay", "PlanterField1" to "Rose", "PlanterHarvestTime1" to "${now + 2700}", "PlanterEstPercent1" to "%.1f".format(java.util.Locale.ROOT, NectarPlan.percent(2.0, nectar)),
            "PlanterName2" to "Plastic", "PlanterField2" to "Pine Tree", "PlanterHarvestTime2" to "${now - 60}", "PlanterName3" to "None", "PlanterField3" to "None")
        val (ready, growing) = Overview.planters(now, own::get)
        assertEquals(listOf("Plastic Planter", "Pine Tree", 0L, 100), listOf(ready.planter, ready.field, ready.left, ready.grown))
        assertEquals(listOf("Blue Clay Planter", "Rose", 2700L), listOf(growing.planter, growing.field, growing.left))
        assertEquals(62.0, growing.grown.toDouble(), 1.0) // 75 of 120 minutes
        val timed = own + mapOf("PlanterDuration1" to "7200", "PlanterEstPercent1" to "12.1")
        assertEquals(62, Overview.planters(now, timed::get).last().grown)
        assertEquals(emptyList<Any>(), Overview.planters(now) { null })
        assertEquals("a file with nonsense in it", 0, Overview.planters(now, mapOf("PlanterName1" to "Gold", "PlanterField1" to "Moon")::get).size)
    }

    /** The list must agree with what the macro really does next. */
    @Test fun tripsComeInTheOrderTheyAreMade() {
        val own = mutableMapOf("HoneyDisCheck" to "1", "LastHoneyDis" to "${now - 3000}", "GlueDisCheck" to "1", "LastGlueDis" to "${now - 100}",
            "FieldBooster1" to "Blue", "FieldBooster2" to "Red", "LastBlueBoost" to "${now - 2000}", "LastRedBoost" to "${now - 2600}")
        fun list(at: Long = now) = Jobs.upcoming(at, own::get).map { (job, left) -> job.title to left }
        assertEquals(listOf("Red Field Booster" to 100L, "Honey Dispenser" to 600L, "Blue Field Booster" to 1000L, "Glue Dispenser" to 79_100L), list())
        assertNull(Jobs.due(now + 100, null, own::get))
        assertEquals("Red Field Booster", Jobs.due(now + 101, null, own::get)!!.title)
        own["LastRedBoost"] = "${now + 101}"
        assertEquals("Honey Dispenser", list(now + 101)[0].first)
        assertEquals("long overdue", 0L, list(now + 5000).toMap()["Honey Dispenser"])
        assertTrue(Jobs.upcoming(now) { null }.isEmpty())
    }

    @Test fun aCopyLeavesWhatBelongsToTheAccount() {
        val copy = Options.copy(mapOf("MoveSpeedNum" to "31", "HiveSlot" to "2", "HiveBees" to "40", "ServerLink" to "roblox://x", "PlanterMode" to "2", "FieldName1" to "Rose", "PlanterName1" to "Tacky", "LastGlueDis" to "5")::get)
        assertEquals(mapOf("PlanterMode" to "2", "FieldName1" to "Rose"), copy.filterValues { it != null })
        assertTrue("other values go back to the default", "n1priority" in copy && "FieldPattern1" in copy)
        assertTrue(listOf("MoveSpeedNum", "HiveSlot", "HiveBees", "ServerLink", "PlanterName1", "LastGlueDis", "MoveMethod").none(copy::containsKey))
    }
}
