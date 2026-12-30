// The item list behind the egg icon: open it, scroll to an item by its name, drag the item into the game (nm_InventorySearch).
package bss.engine

class Inventory(private val clock: Clock, private val input: Input, private val eyes: Eyes) {
    /** The planters found by the last search that went through the whole list. */
    var seen = emptySet<String>()
        private set

    private fun titles() = eyes.clearFrame(clock)?.let(Titles::read) ?: emptyList()

    fun close() { if (titles().isNotEmpty()) { input.click(ICON_X, ICON_Y); clock.sleep(500) } }

    private fun open() {
        repeat(3) {
            if (titles().isNotEmpty()) return
            input.click(ICON_X, ICON_Y)
            val end = clock.ms() + 2500
            while (clock.ms() < end) { clock.sleep(200); if (titles().isNotEmpty()) return }
        }
        throw Lost("the inventory did not open")
    }

    /** Where [name] is on screen, or null if we do not have it. Looks twice, because one look can miss an item. */
    fun find(name: String, fromTop: Boolean = false): Int? = if (fromTop) search(name, -2) ?: search(name, -1) else search(name, 2) ?: search(name, 1)

    /** Scrolls through the whole list, [step] notches at a time (a screen is nearly three): up from its end, or down from its top if negative. */
    private fun search(name: String, step: Int): Int? {
        open()
        repeat(10) { input.wheel(WHEEL_X, WHEEL_Y, if (step > 0) -10 else 10); clock.sleep(60) }
        settle()
        val names = Planters.TITLES + name
        val found = HashSet<String>()
        var before = emptyList<Title>()
        var unchanged = 0
        repeat(MAX_STEPS) {
            var now = titles()
            if (now.isEmpty()) {
                clock.sleep(300)
                now = titles()
                if (now.isEmpty()) throw Lost("lost sight of the inventory")
            }
            // A dropped wheel event looks exactly like the end. Give it another notch on a fresh picture.
            if (same(before, now)) {
                if (++unchanged == 2) { seen = found; return null }
            } else {
                unchanged = 0
                for (title in now) Titles.match(title, names)?.let {
                    if (it == name && title.y <= LOWEST) return title.y
                    found += it
                }
            }
            before = now
            input.wheel(WHEEL_X, WHEEL_Y, step)
            settle()
        }
        throw Lost("could not reach the end of the inventory")
    }

    /** The list glides for a moment. If the game stands still meanwhile, the picture is old and the next step would skip items. */
    private fun settle() {
        clock.sleep(550)
        val end = clock.ms() + 10_000
        var stalled = false
        while (eyes.ageMs() > 150 || stalled) {
            if (clock.ms() >= end) throw Lost("the inventory stopped updating")
            stalled = eyes.ageMs() > 150
            clock.sleep(if (stalled) 50 else 400)
        }
    }

    /** Uses one [name] where we stand by dragging it into the game. False if we have none. */
    fun use(name: String): Boolean {
        val y = find(name, fromTop = true) ?: return false
        input.drag(ITEM_X, y + 30, 480, 270, 700)
        clock.sleep(300)
        close()
        return true
    }

    /** Drags [name] into the game until the game asks whether to place it. */
    fun take(name: String): Take {
        repeat(3) {
            val y = find(name) ?: return Take.MISSING
            input.drag(ITEM_X, y + 30, 480, 270, 700)
            if (Hud.waitFor(eyes, clock, 2500, Hud::question)) return Take.ASKED
        }
        return Take.IGNORED
    }

    enum class Take { ASKED, MISSING, IGNORED }

    private fun same(a: List<Title>, b: List<Title>) = a.isNotEmpty() && a.size == b.size && a.zip(b).all { (p, q) ->
        p.y == q.y && p.ink.indices.sumOf { r -> p.ink[r].indices.sumOf { kotlin.math.abs(p.ink[r][it] - q.ink[r][it]) } } < 12 }

    private companion object {
        const val ICON_X = 24
        const val ICON_Y = 141
        const val ITEM_X = 20
        const val WHEEL_X = 40 // over the icons, so that the pointer covers no name
        const val WHEEL_Y = 350
        const val LOWEST = 455 // below this, the icon is cut off
        const val MAX_STEPS = 120
    }
}
