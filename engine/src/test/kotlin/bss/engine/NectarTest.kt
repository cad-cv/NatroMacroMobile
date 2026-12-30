// Automatic planters: nectar levels on real pictures, Natro's rules against values worked out by hand, and days in the fake game.
package bss.engine

import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NectarTest {
    private fun picture(name: String): Frame {
        val part = ImageIO.read(javaClass.getResource("/planters/$name.png"))
        val px = IntArray(960 * 540)
        for (y in 0 until part.height) for (x in 0 until part.width) px[(y + 76) * 960 + x] = part.getRGB(x, y)
        return Frame(960, 540, px, 0)
    }

    @Test fun readsTheLevels() {
        fun rows(name: String) = Nectar.read(picture(name)).mapValues { Math.round(it.value * 0.27).toInt() }
        fun full(name: String) = rows(name).let { listOf(it["Comforting"], it["Motivating"], it["Refreshing"]) }
        assertEquals("the moon and the skull touch the edges", listOf(27, 19, 3), full("nectar-full1"))
        assertEquals("a purple scene behind the empty part", listOf(27, 20, 0), full("nectar-full2"))
        assertEquals("nearly full", listOf(25, 16), full("nectar-full3").take(2))
        assertEquals(mapOf("Comforting" to 5, "Motivating" to 3, "Satisfying" to 0, "Refreshing" to 3, "Invigorating" to 0), rows("nectar-1"))
        assertEquals(mapOf("Comforting" to 0, "Motivating" to 2, "Satisfying" to 3, "Refreshing" to 2, "Invigorating" to 0), rows("nectar-2"))
        assertEquals("darker session", mapOf("Comforting" to 5, "Motivating" to 2, "Satisfying" to 0, "Refreshing" to 2, "Invigorating" to 0), rows("nectar-day1"))
        assertEquals("an empty comforting icon before the sky", mapOf("Comforting" to 0, "Motivating" to 1, "Satisfying" to 2, "Refreshing" to 2, "Invigorating" to 0), rows("nectar-day2"))
        assertEquals("the mark on the pink icon covers both sides for 13 rows", mapOf("Comforting" to 18, "Motivating" to 18, "Satisfying" to 25, "Refreshing" to 12, "Invigorating" to 0), rows("nectar-pink1"))
        assertEquals(mapOf("Comforting" to 17, "Motivating" to 19, "Satisfying" to 20, "Refreshing" to 0, "Invigorating" to 0), rows("nectar-pink2"))
        assertTrue(Nectar.read(picture("list-dim")).values.all { it == 0.0 })
    }

    private val blue = Nectar.PRESETS.getValue("Blue")
    private val names = Field.all.keys.filter { it.replace(" ", "") in blue.fields }.toSet()
    private val owned = setOf("Plastic", "Candy", "Blue Clay", "Red Clay", "Tacky")
    private val plan = NectarPlan(blue.order, owned, names, 3)
    private fun levels(com: Int, mot: Int, sat: Int, ref: Int, inv: Int) =
        mapOf("Comforting" to com + 0.0, "Motivating" to mot + 0.0, "Satisfying" to sat + 0.0, "Refreshing" to ref + 0.0, "Invigorating" to inv + 0.0)

    @Test fun plansAcrossFreeSlotsInPriorityOrder() {
        val low = levels(0, 0, 0, 0, 0)
        val tasks = plan.schedule(low, emptyList(), { null }, 7200, mutableMapOf())
        assertEquals(3, tasks.size)
        assertEquals(3, tasks.map { it.field }.distinct().size)
        assertEquals(3, tasks.map { it.planter }.distinct().size)
        assertEquals(listOf("Comforting", "Comforting", "Motivating"), tasks.map { Nectar.of(it.field) })
        assertTrue(tasks.all { it.planter in owned && it.field in names && it.seconds == 7200L })
        val growing = tasks.map { Growing(it.planter, it.field, it.percent, 7200) }
        assertTrue(plan.schedule(low, growing, { null }, 7200, mutableMapOf()).isEmpty())
        assertTrue(NectarPlan(blue.order, emptySet(), names, 3).schedule(low, emptyList(), { null }, 7200, mutableMapOf()).isEmpty())
        assertTrue(NectarPlan(blue.order, owned, emptySet(), 3).schedule(low, emptyList(), { null }, 7200, mutableMapOf()).isEmpty())
    }

    @Test fun pendingHarvestDecaysAndSynchronizesFixedIntervals() {
        val pending = Growing("Plastic", "Dandelion", 12.0, 3600)
        val one = NectarPlan(blue.order, owned, names, 2)
        fun next(level: Int) = one.schedule(levels(level, 0, 0, 0, 0), listOf(pending), { null }, 7200, mutableMapOf()).single()
        assertEquals("Pine Tree", next(60).field)
        assertEquals("Motivating", Nectar.of(next(65).field))
        assertEquals(3600L, next(65).seconds)
        assertTrue(next(60).planter != "Plastic")
    }

    @Test fun skippedNectarsAndFieldRotationBreakTies() {
        val one = NectarPlan(blue.order, setOf("Plastic"), names, 1)
        val high = levels(100, 100, 100, 100, 100)
        val task = one.schedule(high, emptyList(), { "Spider" }, 7200, mutableMapOf("Motivating" to 5)).single()
        assertEquals("Rose", task.field)
    }

    @Test fun growthSpeedAndAutomaticCycles() {
        assertEquals(12.1, Planters.grow("Pine Tree", "Blue Clay").yieldPercent(7200), 0.001)
        val one = NectarPlan(listOf("Comforting" to 70), setOf("Hydroponic"), setOf("Pine Tree"), 1)
        fun duration(level: Int, interval: Long?) = one.schedule(levels(level, 0, 0, 0, 0), emptyList(), { null }, interval, mutableMapOf()).single().seconds
        assertEquals(21600L, duration(100, 0))
        assertEquals(5400L, duration(70, 0))
        assertEquals(30456L, duration(70, null))
    }

    private val game = FakeBeeSwarm(FakeClock(20_000_000)).apply {
        settings += mapOf("PlanterMode" to "2", "FieldUntilMins1" to "10")
        garden.own("Plastic Planter", "Candy Planter", "Red Clay Planter", "Blue Clay Planter", "Tacky Planter")
        garden.nectar += levels(18, 11, 0, 11, 0)
    }
    private val told get() = game.statuses.filter { "lanter" in it || "nectar" in it || "problem" in it }.joinToString("\n")

    @Test fun fillsTheNectarsByItself() {
        game.settings["HarvestFullGrown"] = "1"
        val seen = HashSet<String>()
        game.play(30 * 60) { seen += game.garden.growing.keys }
        val planters = game.garden.items.filter { "Planter" in it } + game.garden.growing.values.map { it.planter }
        println("$told\n${game.garden.nectar}")
        assertEquals(told, listOf("Blue Clay Planter", "Candy Planter", "Plastic Planter", "Red Clay Planter", "Tacky Planter"), planters.sorted())
        assertEquals(told, listOf(0, 1), listOf(game.garden.early, game.joins))
        assertTrue("${game.garden.harvests}", game.garden.harvests.size >= 12)
        assertTrue("$seen", seen.all { f -> blue.fields.any { it.lowercase() == f } })
        assertTrue("the first choice for Spider is a planter we do not own\n$told", "the Pesticide Planter is missing in the inventory" in game.statuses)
        assertTrue("${game.garden.nectar}", game.garden.nectar["Comforting"]!! > 25 && game.garden.nectar["Motivating"]!! > 25)
        assertTrue("${game.honey}", game.honey >= 60)
    }

    @Test fun harvestsEveryTwoHoursLikeNatro() {
        game.play(9 * 60)
        println(told)
        assertTrue("${game.garden.harvests}", game.garden.harvests.size in 9..12 && game.joins == 1)
    }

    @Test fun highNectarDoesNotForceAnImmediateHarvest() {
        game.settings += mapOf("AutomaticHarvestInterval" to "1", "PlanterName1" to "Tacky", "PlanterField1" to "Pine Tree", "PlanterHarvestTime1" to "${game.now() + 99_999}", "PlanterHarvestFull1" to "Full")
        game.garden.items.remove("Tacky Planter")
        game.garden.growing["pinetree"] = FakeGarden.Growing("Tacky Planter", game.now() - 9999, game.now() + 9999)
        game.garden.nectar["Comforting"] = 100.0
        game.play(5)
        assertTrue(told, "Tacky Planter in pinetree" !in game.garden.harvests && "pinetree" in game.garden.growing)
    }

    @Test fun leavesAFieldWithSomeoneElsesPlanter() {
        game.garden.growing["dandelion"] = FakeGarden.Growing("Paper Planter", 0, Long.MAX_VALUE)
        game.settings["LastComfortingField"] = "Pine Tree"
        game.play(12)
        assertTrue(told, "there is already a planter in Dandelion" in game.statuses && "pinetree" in game.garden.growing)
    }

    /** From manual to automatic: what stands in the ground is kept and harvested when it is due. */
    @Test fun takesOverPlantersFromTheManualMode() {
        game.garden.items.remove("Candy Planter")
        val due = game.now() + 1800
        game.garden.growing["strawberry"] = FakeGarden.Growing("Candy Planter", game.now() - 9000, due)
        game.settings += mapOf("PlanterName2" to "Candy", "PlanterField2" to "Strawberry", "PlanterHarvestTime2" to "$due", "PlanterHarvestFull2" to "Full")
        game.play(60) { if (game.now() < due) assertTrue(game.garden.harvests.isEmpty()) }
        assertEquals(told, 1, game.garden.harvests.count { it == "Candy Planter in strawberry" })
        assertEquals(told, 3, game.garden.harvests.size)
        assertEquals(told, 2, game.garden.early)
        assertEquals(told, 3, game.garden.growing.size)
    }
}
