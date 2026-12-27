// Records everything a script does, on a clock that only moves when the script waits.
package bss.ahk

class FakeHost(private val speed: Double = 28.0) : Host {
    data class Event(val ms: Double, val key: String, val down: Boolean)
    data class Step(val keys: Set<String>, val tiles: Double)
    private var now = 1_000_000_000L
    val events = ArrayList<Event>()
    val steps = ArrayList<Step>()
    val warnings = ArrayList<String>()
    val held = LinkedHashSet<String>()
    var walkedMs = 0.0
    var cannon = 0
    val ms get() = (now - 1_000_000_000L) / 1e6

    override fun nanos() = now
    override fun key(key: String, down: Boolean) {
        check(if (down) held.add(key) else held.remove(key)) { "$key sent twice" }
        events += Event(ms, key, down)
    }
    override fun sleepUntil(at: Long) { now = maxOf(now, at) }
    override fun walk(tiles: Double, hasteCap: Int) {
        steps += Step(held.toSet(), tiles)
        val t = tiles * 4000 / speed
        walkedMs += t
        now += (t * 1e6).toLong()
    }
    override fun gotoCannon() { cannon++ }
    override fun warn(message: String) { warnings += message }
}
