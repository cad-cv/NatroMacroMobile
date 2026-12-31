// Planters: item names, boxes and messages against real pictures of the phone, and whole days of planting in the fake game.
package bss.engine

import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlantersTest {
    private fun picture(name: String, x0: Int, y0: Int): Frame {
        val part = ImageIO.read(javaClass.getResource("/planters/$name.png"))
        val px = IntArray(960 * 540)
        for (y in 0 until part.height) for (x in 0 until part.width) px[(y + y0) * 960 + x + x0] = part.getRGB(x, y)
        return Frame(960, 540, px, 0)
    }

    @Test fun findsTheNamesInTheList() {
        for ((name, expected) in listOf("list-bright" to listOf(181, 258, 412), "list-dim" to listOf(203, 280, 434), "list-planters" to listOf(236, 313, 390)))
            assertEquals(name, expected, Titles.read(picture(name, 0, 165)).map { it.y })
        fun planters(name: String) = Titles.read(picture(name, 0, 165)).map { Titles.match(it, Planters.TITLES) }
        assertEquals(listOf(null, null, "Plastic Planter"), planters("list-dim"))
        assertEquals(listOf("Candy Planter", "Red Clay Planter", "Blue Clay Planter"), planters("list-planters"))
    }

    /** All 58 names seen so far: a planter is read as itself, everything else as no planter. */
    @Test fun readsEveryItemName() {
        val names = javaClass.getResource("/planters/titles.txt")!!.readText().trim().lines()
        val all = ImageIO.read(javaClass.getResource("/planters/titles.png")).raster
        for ((i, name) in names.withIndex()) {
            val title = Title(0, Array(24) { y -> DoubleArray(178) { x -> all.getSample(x, i * 27 + 2 + y, 0) / 255.0 } })
            val scores = Planters.TITLES.map { Titles.score(title, it) to it }.sortedBy { it.first }
            println("$name: ${scores.take(2).map { "%.2f %s".format(it.first, it.second) }}")
            assertEquals(name, name.takeIf { it in Planters.TITLES }, Titles.match(title, Planters.TITLES))
            if (name in Planters.TITLES) assertTrue("$name $scores", scores[0].first < 0.1 && scores[1].first > scores[0].first + 0.08)
            else assertTrue("$name $scores", scores[0].first > 0.25)
        }
    }

    @Test fun tellsGumdropsFromEverythingElse() {
        val names = javaClass.getResource("/planters/titles.txt")!!.readText().trim().lines()
        val all = ImageIO.read(javaClass.getResource("/planters/titles.png")).raster
        for ((i, name) in names.withIndex()) {
            val score = Titles.score(Title(0, Array(24) { y -> DoubleArray(178) { x -> all.getSample(x, i * 27 + 2 + y, 0) / 255.0 } }), "Gumdrops")
            assertTrue("$name $score", if (name == "Gumdrops") score < 0.1 else score > 0.4)
        }
    }

    @Test fun boxesAndSigns() {
        for ((name, open) in listOf("question-place" to true, "question-early" to true, "question-none1" to false, "question-none2" to false))
            assertEquals(name, open, Hud.question(picture(name, 250, 180)))
        for (name in listOf("sign-harvest", "sign-harvest2")) assertTrue(name, Signs.prompt(picture(name, 300, 70)))
        for (name in listOf("refused-none1", "refused-none2", "refused-none3")) assertEquals(name, false, Hud.refused(picture(name, 640, 430)))
    }

    @Test fun requiresTheDialogPanelAndToleratesOneDamagedButtonCorner() {
        val f = picture("question-place", 250, 180)
        f.pixels[310 * 960 + 330] = 0
        assertTrue(Hud.question(f))
        for (x in listOf(320, 480, 642)) f.pixels[328 * 960 + x] = 0
        assertEquals(false, Hud.question(f))
    }

    @Test fun growTimesCoverEveryFieldAndPlanter() {
        for (field in Field.all.keys) for (planter in Planters.CHOICES) assertTrue("$planter in $field", Planters.grow(field, planter).hours in 0.5..24.0)
        assertEquals(5.34, Planters.grow("Blue Flower", "Tacky").hours, 0.0)
        for (field in Field.all.keys) File(System.getProperty("natro"), "paths/gtp-${field.replace(" ", "").lowercase()}.ahk").let { assertTrue("$it", it.exists()) }
    }

    private val game = FakeBeeSwarm(FakeClock(20_000_000)).apply { settings += mapOf("PlanterMode" to "1", "FieldUntilMins1" to "10") }
    private fun slot(n: Int, vararg cycles: Pair<String, String>, harvest: String = "Full") {
        game.settings["MSlot${n}MaxCycle"] = "${cycles.size}"
        cycles.forEachIndexed { i, (planter, field) -> game.settings += mapOf("MSlot${n}Cycle${i + 1}Planter" to planter, "MSlot${n}Cycle${i + 1}Field" to field, "MSlot${n}Cycle${i + 1}AutoFull" to harvest) }
    }
    @Test fun harvestsAPlanterItPassesWhileGathering() {
        slot(1, "Plastic" to "Pine Tree")
        game.stray = "pinetree"
        game.garden.growing["pinetree"] = FakeGarden.Growing("Plastic Planter", game.now() - 90_000, game.now() - 1000)
        game.settings += mapOf("PlanterName1" to "Plastic", "PlanterField1" to "Pine Tree", "PlanterHarvestTime1" to "${game.now() - 1000}", "PlanterHarvestFull1" to "Full")
        game.play(25)
        assertEquals("$told", listOf("Plastic Planter in pinetree"), game.garden.harvests)
        assertTrue("$told\n${game.statuses}", "harvested the Plastic Planter in Pine Tree" in game.statuses && game.honey >= 1 && game.statuses.none { "problem" in it })
    }

    @Test fun aDuePlanterInterruptsGathering() {
        for (on in listOf("0", "1")) {
            val game = FakeBeeSwarm(FakeClock(20_000_000))
            val due = game.now() + 480
            game.garden.growing["rose"] = FakeGarden.Growing("Plastic Planter", game.now() - 90_000, game.now() - 1000)
            game.settings += mapOf("PlanterMode" to "1", "FieldUntilMins1" to "30", "ConvertBalloon" to "Never", Options.INTERRUPT_PLANTERS to on,
                "PlanterName1" to "Plastic", "PlanterField1" to "Rose", "PlanterHarvestTime1" to "$due", "PlanterHarvestFull1" to "Full")
            var harvested = 0L
            game.play(60) { if (game.place == FakeBeeSwarm.Place.FIELD && game.bag > 0.5) game.bag = 0.1; if (harvested == 0L && game.garden.harvests.isNotEmpty()) harvested = game.now() }
            assertEquals("${game.statuses}", listOf("Plastic Planter in rose"), game.garden.harvests)
            assertEquals("${game.statuses}", on == "1", harvested - due < 240)
            assertEquals("${game.statuses}", if (on == "1") 1 else 0, game.statuses.count { "the Plastic Planter in Rose is due; going home" in it })
        }
    }

    private val told get() = game.statuses.filter { "lanter" in it }.joinToString("\n")

    @Test fun placesWaitsAndHarvestsAllDay() {
        game.garden.own("Plastic Planter", "Candy Planter", "Red Clay Planter")
        slot(1, "Plastic" to "Pine Tree", "Candy" to "Rose")
        slot(2, "Plastic" to "Clover")
        slot(3, "Red Clay" to "Pepper")
        game.play(24 * 60)
        val planters = game.garden.items + game.garden.growing.values.map { it.planter }
        assertTrue("${game.garden.harvests}\n$told", game.garden.harvests.size >= 10)
        assertEquals(told, 0, game.garden.early)
        assertEquals(1, planters.count { it == "Plastic Planter" })
        assertTrue("${game.garden.harvests}", listOf("Plastic Planter in pinetree", "Candy Planter in rose", "Red Clay Planter in pepper").all { it in game.garden.harvests })
        assertTrue("${game.honey}", game.honey >= 60)
        assertEquals("$told\n${game.statuses.filter { "problem" in it }}", 1, game.joins)
    }

    @Test fun aMissingPlanterDoesNotStopTheRest() {
        game.garden.own("Plastic Planter")
        slot(1, "Hydroponic" to "Pine Tree")
        slot(2, "Plastic" to "Rose")
        game.play(180)
        assertTrue(told, "the Hydroponic Planter is missing in the inventory" in game.statuses)
        assertTrue(told, game.statuses.count { "missing" in it } in 2..3)
        assertEquals(listOf("Plastic Planter in rose"), game.garden.harvests)
        assertTrue(game.honey >= 8)
    }

    @Test fun answersNoWhileItIsStillGrowing() {
        game.garden.own("Plastic Planter")
        game.garden.slowness = 1.3
        slot(1, "Plastic" to "Rose")
        game.play(200)
        assertTrue(told, game.statuses.any { "still growing" in it })
        assertEquals(told, 0 to 1, game.garden.early to game.garden.harvests.size)
    }

    @Test fun aTimedPlanterIsHarvestedOnTimeEvenIfItGrows() {
        game.garden.own("Candy Planter")
        slot(1, "Candy" to "Rose", harvest = "Timed")
        game.settings["MHarvestInterval"] = "1 hour"
        game.play(150)
        assertEquals(told, 2, game.garden.early)
    }

    @Test fun noticesAPlanterThatIsBackInTheInventory() {
        game.garden.own("Plastic Planter")
        slot(1, "Plastic" to "Rose")
        game.settings += mapOf("PlanterName1" to "Plastic", "PlanterField1" to "Rose", "PlanterHarvestTime1" to "1")
        game.play(30)
        assertTrue(told, "the Plastic Planter is in the inventory, not in Rose" in game.statuses && "rose" in game.garden.growing)
    }

    @Test fun carriesOnWhenTheGameRefuses() {
        game.garden.own("Plastic Planter")
        for (f in listOf("stump", "clover", "cactus")) game.garden.growing[f] = FakeGarden.Growing("Tacky Planter", 0, Long.MAX_VALUE)
        slot(1, "Plastic" to "Rose")
        game.play(80)
        assertTrue(told, game.statuses.count { "did not accept" in it } in 4..9)
        assertEquals(null, game.settings["PlanterName1"].takeIf { it != "None" })
        assertTrue(game.honey >= 4)
    }

    /** Both modes: whatever fails at first, a planter must be in the ground soon, also if it means leaving the field. */
    @Test fun keepsTryingUntilThePlanterStands() {
        for (mode in listOf("1", "2")) for (lost in listOf(6, 9, 15)) {
            val game = FakeBeeSwarm(FakeClock(20_000_000))
            game.garden.own("Plastic Planter")
            game.garden.ignoredDrags = lost // three for each trip
            game.settings += mapOf("PlanterMode" to mode, "FieldUntilMins1" to "60", "MSlot1Cycle1Planter" to "Plastic", "MSlot1Cycle1Field" to "Rose", "MaxAllowedPlanters" to "1")
            for (p in Planters.CHOICES) game.settings[Planters.key(p) + "PlanterCheck"] = if (p == "Plastic") "1" else "0"
            var placed = 0L
            val from = game.now()
            game.play(40) { if (game.bag > 0.5) game.bag = 0.1; if (placed == 0L && game.garden.growing.isNotEmpty()) placed = game.now() }
            assertTrue("mode $mode, $lost lost: $placed\n${game.statuses}", placed > 0 && placed - from < if (lost < 9) 300 else 900)
        }
    }

    @Test fun aPlanterOfOursThatWasOverlookedIsLookedForAgainSoon() {
        for (mode in listOf("1", "2")) {
            val game = FakeBeeSwarm(FakeClock(20_000_000))
            game.settings += mapOf("PlanterMode" to mode, "FieldUntilMins1" to "10", "MSlot1Cycle1Planter" to "Plastic", "MSlot1Cycle1Field" to "Rose", "PlanterOwnedPlastic" to "1")
            for (p in Planters.CHOICES) game.settings[Planters.key(p) + "PlanterCheck"] = if (p == "Plastic") "1" else "0"
            val from = game.now()
            var there = false
            game.play(45) { if (!there && game.now() - from > 360) { there = true; game.garden.own("Plastic Planter") } }
            assertTrue("mode $mode: ${game.statuses}", game.garden.growing.isNotEmpty() && game.statuses.any { "missing" in it })
        }
    }

    @Test fun forgottenPlantersThatAreGrownMakeRoom() {
        game.garden.own("Plastic Planter")
        for ((f, p) in listOf("rose" to "Tacky Planter", "clover" to "Candy Planter", "cactus" to "Red Clay Planter")) game.garden.growing[f] = FakeGarden.Growing(p, 0, 1)
        slot(1, "Plastic" to "Rose")
        game.play(12)
        assertEquals("$told", listOf("Tacky Planter in rose"), game.garden.harvests)
        assertEquals(told, "Plastic Planter", game.garden.growing["rose"]?.planter)
    }

    @Test fun dragsAgainWhenTheGameMissesOne() {
        game.garden.own("Plastic Planter")
        game.garden.ignoredDrags = 2
        slot(1, "Plastic" to "Rose")
        game.play(10)
        assertTrue(told, "rose" in game.garden.growing)
    }

    @Test fun droppedScrollIsNotTheEndOfTheInventory() {
        game.place = FakeBeeSwarm.Place.PATCH
        game.appear(0)
        game.garden.own("Plastic Planter")
        val input = object : Input by game {
            var dropped = false
            override fun wheel(x: Int, y: Int, notches: Int) {
                if (notches < 0) dropped = false
                else if (!dropped) { dropped = true; return }
                game.wheel(x, y, notches)
            }
        }
        val inventory = Inventory(game.clock, input, game)
        assertTrue(inventory.find("Plastic Planter") != null)
    }

    @Test fun damagedTitleEdgeDoesNotHideAnItemOrInventOneOnABlankPanel() {
        val f = picture("list-planters", 0, 165)
        f.pixels[320 * 960 + 88] = 0
        assertEquals(listOf("Candy Planter", "Red Clay Planter", "Blue Clay Planter"), Titles.read(f).map { Titles.match(it, Planters.TITLES) })
        f.pixels.fill(0xFFE0E0E0.toInt())
        assertTrue(Titles.read(f).isEmpty())
    }

    @Test fun findsThePlanterWhileTheGameStutters() {
        for (every in listOf(2, 3, 5, 11, 12, 13, 14)) {
            val game = FakeBeeSwarm(FakeClock(20_000_000)).apply { settings += mapOf("PlanterMode" to "1", "MSlot1Cycle1Planter" to "Plastic", "MSlot1Cycle1Field" to "Rose") }
            game.garden.own("Plastic Planter")
            game.garden.items.addAll(List(20) { "Blueberry" })
            game.garden.freezeEvery = every
            game.play(5)
            assertTrue("$every: ${game.statuses}", "rose" in game.garden.growing && game.statuses.none { "missing" in it })
        }
    }

    /** Stopping and starting at any moment must neither lose a planter nor harvest one early. */
    @Test fun stopAndStartAtAnyMoment() {
        // 31 separate games, side by side
        (20..110 step 3).toList().parallelStream().forEach { second ->
            val game = FakeBeeSwarm(FakeClock(20_000_000)).apply { settings += this@PlantersTest.game.settings }
            game.garden.own("Plastic Planter")
            game.settings += mapOf("MSlot1Cycle1Planter" to "Plastic", "MSlot1Cycle1Field" to "Rose")
            var stop = false
            val end = game.clock.now + second * 1_000_000_000L
            try { game.play(10) { if (game.clock.now > end && !stop) { stop = true; throw InterruptedException() } } } catch (_: InterruptedException) { }
            game.releaseAll()
            game.clock.ticks.removeAt(game.clock.ticks.size - 1)
            game.play(200)
            assertEquals("$second: ${game.statuses}", 0 to 1, game.garden.early to game.garden.harvests.size)
            assertEquals("$second: ${game.statuses}", 1, game.joins)
        }
    }

    @Test fun survivesDisconnects() {
        game.garden.own("Plastic Planter")
        slot(1, "Plastic" to "Rose")
        var next = game.clock.now + 47_000_000_000
        game.play(600) { if (game.clock.now > next) { next += 611_000_000_000; game.garden.leave(); game.place = FakeBeeSwarm.Place.HOME } }
        assertTrue(told, game.garden.harvests.size >= 3 && game.garden.early == 0)
    }
}
