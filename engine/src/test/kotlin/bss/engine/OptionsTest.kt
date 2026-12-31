// The settings list: every default is allowed, bad values are refused, and the pattern list matches Natro's folder.
package bss.engine

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OptionsTest {
    @Test fun everyDefaultOfEveryFieldIsAllowed() {
        for (field in Field.all.keys) for (o in Options.all { if (it.startsWith("FieldName")) field else null })
            if (o.works && !o.secret) assertEquals("$field ${o.name}", o.default, o.check(o.default))
    }

    @Test fun patternsMatchNatro() =
        assertEquals(File(System.getProperty("natro"), "patterns").list()!!.map { it.removeSuffix(".ahk") }.sorted(), Options.PATTERNS.sorted())

    @Test fun refusesBadValues() {
        fun find(n: String) = Options.find(n) { null }
        assertEquals("Pine Tree", find("FieldName1").check("pine tree"))
        assertEquals("28.5", find("MoveSpeedNum").check("28.5"))
        for ((name, value) in listOf("FieldName1" to "None", "FieldName1" to "Moon", "MoveSpeedNum" to "NaN", "MoveSpeedNum" to "500", "FieldUntilMins1" to "0",
            "FieldUntilMins1" to "1.5", "FieldUntilPack1" to "7", "MoveMethod" to "Walk", "FieldPattern1" to "../x"))
            assertThrows("$name=$value", IllegalArgumentException::class.java) { find(name).check(value) }
        assertThrows(IllegalArgumentException::class.java) { find("Nope") }
    }

    @Test fun links() {
        val o = Options.find("ServerLink") { null }
        for (ok in listOf("roblox://placeId=1537690962&linkCode=1", "https://www.roblox.com/share?code=ab12&type=Server", "https://www.roblox.com/games/1537690962/Bee?privateServerLinkCode=1")) o.check(ok)
        for (bad in listOf("", "http://www.roblox.com/x", "https://roblox.com.evil.example/x", "https://evil.example/roblox.com/", "roblox://a b", "-n x/y"))
            assertFalse(bad, runCatching { o.check(bad) }.isSuccess)
        assertTrue("an error must not repeat the link", "secretcode" !in runCatching { o.check("http://secretcode") }.exceptionOrNull()!!.message!!)
    }

    @Test fun aNewFieldForgetsTheOldFieldsValues() {
        assertTrue("FieldUntilMins2" in Options.reset("FieldName2") && Options.reset("HiveSlot").isEmpty())
        assertEquals("None", Options.find("FieldName3") { null }.default)
        assertTrue(Options.find("HoneyDisCheck") { null }.default == "0" && Options.find("FieldBooster1") { null }.default == "None")
        assertTrue(Options.all { null }.none { it.name == "FieldPattern3" })
    }

    @Test fun nectarPresetsBringTheirOwnValues() {
        fun all(vararg own: Pair<String, String>) = Options.all((mapOf("PlanterMode" to "2") + own)::get).associateBy { it.name }
        val blue = all(); val red = all("nPreset" to "Red")
        assertEquals("Comforting" to "Invigorating", blue["n1priority"]!!.default to red["n1priority"]!!.default)
        assertEquals("1" to "0", blue["PineappleFieldCheck"]!!.default to blue["PumpkinFieldCheck"]!!.default)
        assertEquals("1", red["PumpkinFieldCheck"]!!.default)
        assertTrue(Options.reset("nPreset").all(blue::containsKey) && Options.reset("nPreset").size == 27)
        assertTrue(blue.values.filter { it.works && !it.secret }.all { it.default == it.check(it.default) } && blue.keys.none { it.startsWith("MSlot") })
        assertEquals(3, blue["PlanterMode"]!!.shown.size)
    }

    @Test fun planterSlotsShowOnlyWhenTheyAreUsed() {
        assertTrue(Options.all { null }.none { it.name.startsWith("MSlot") })
        val own = mapOf("PlanterMode" to "1", "MSlot2MaxCycle" to "3")
        val shown = Options.all(own::get).filter { it.name.startsWith("MSlot") }
        assertEquals(listOf(4, 10, 4), (1..3).map { n -> shown.count { it.name.startsWith("MSlot$n") } })
        for (o in shown) assertEquals(o.name, o.default, o.check(o.default))
    }

    @Test fun aiGatherNeedsAModelAndThenListsEveryToken() {
        fun names(vararg own: Pair<String, String>) = Options.all(own.toMap()::get).map { it.name }
        try {
            assertThrows(IllegalArgumentException::class.java) { Options.find("AIGather") { null }.check("1") }
            assertTrue("a phone without a model leaves it out of a copy", "AIGather" !in Options.copy { if (it == "AIGather") "1" else null })
            Options.tokenModel = true
            assertEquals("1", Options.find("AIGather") { null }.check("1"))
            assertTrue(names().none { it.startsWith("TokenPriority") } && names("AIGather" to "1").containsAll(TokenKind.all.values.map { it.key }))
            for (o in Options.all { if (it == "AIGather") "1" else null }) if (o.works && !o.secret) assertEquals(o.name, o.default, o.check(o.default))
            assertEquals("Low", Options.copy(mapOf("AIGather" to "1", "TokenPriorityHaste" to "Low")::get)["TokenPriorityHaste"])
        } finally { Options.tokenModel = false }
    }
}
