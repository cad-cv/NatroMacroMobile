// A tiny top-down game on a fake clock: keys move a dot by the real speed formula (PLAN.md 8b).
package bss.engine

import kotlin.math.hypot

class FakeClock(private val step: Long = 1_000_000) : Clock {
    var now = 1_000_000_000L
    val ticks = ArrayList<(Long) -> Unit>()
    override fun nanos() = now
    override fun sleepUntil(at: Long) { while (now < at) { val next = minOf(at, now + step); ticks.forEach { it(next - now) }; now = next } }
}

class FakeGame(private val clock: FakeClock, private val speed: Speed) : Input, Eyes {
    val held = LinkedHashSet<String>()
    var buffs = Buffs()
    var x = 0.0; var y = 0.0 // tiles
    var heading = 0 // camera, in steps of 45 degrees to the right
    val keys = ArrayList<Pair<Long, String>>() // everything that was pressed and released
    var frozenFrom = Long.MAX_VALUE; var frozenTo = Long.MAX_VALUE
    private val frozen get() = clock.now in frozenFrom until frozenTo
    init {
        clock.ticks += { ns ->
            var dx = 0.0; var dy = 0.0
            if ("W" in held) dy += 1; if ("S" in held) dy -= 1; if ("D" in held) dx += 1; if ("A" in held) dx -= 1
            val len = hypot(dx, dy)
            if (len > 0 && !frozen) { val d = speed.now(buffs) / 4 * ns / 1e9 / len; val (gx, gy) = Spot(0, 0.0, 0.0, heading).toGround(dx * d, dy * d); x += gx; y += gy }
        }
    }
    override fun key(key: String, down: Boolean) {
        check(if (down) held.add(key) else held.remove(key)) { "$key twice" }
        keys += clock.now to if (down) "+$key" else "-$key"
        if (down) when (key) { "PERIOD" -> heading++; "COMMA" -> heading-- }
    }
    override fun click(x: Int, y: Int) = Unit
    override fun drag(x1: Int, y1: Int, x2: Int, y2: Int, ms: Long) = Unit
    override fun wheel(x: Int, y: Int, notches: Int) = Unit
    override fun hold(x: Int, y: Int, down: Boolean) = Unit
    override fun releaseAll() = held.clear()
    override fun frame(): Frame? = null
    override fun ageMs() = if (frozen) (clock.now - frozenFrom) / 1_000_000 else 20
}
