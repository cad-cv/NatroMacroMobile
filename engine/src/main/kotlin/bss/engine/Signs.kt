// Reads the blue action signs at the top of the screen ("Claim Hive", "Fire the Red Cannon", ...).
// Templates are text files made from screenshots: '#' white letter, '+' blue sign, '-' red sign, '.' unknown.
package bss.engine

enum class Sign(val file: String) { CLAIM_HIVE("claimhive"), RED_CANNON("redcannon"), BLUE_CANNON("bluecannon"), COLLECT_POLLEN("collectpollen"), MAKE_HONEY("makehoney"), STOP_MAKING("stopmaking") }

object Signs {
    private class Template(val x: Int, val y: Int, val white: List<Pair<Int, Int>>, val back: List<Pair<Int, Int>>, val red: Boolean)

    private val templates = Sign.entries.mapNotNull { sign -> load(sign.file)?.let { sign to it } }.toMap()

    /** Which signs are on screen. The letters must be white and the sign around them blue. */
    fun read(f: Frame): Set<Sign> = templates.filterValues { matches(f, it) }.keys

    /** The "Tap" box in front of an action, whatever the action is; Natro's e_button. Always at the same place. */
    fun prompt(f: Frame) = (-SHIFT..SHIFT).any { dy -> (-SHIFT..SHIFT).any { dx ->
        val right = tapBox.count { (x, y, light) -> f[x + dx, y + dy].let { p ->
            maxOf(p.r, p.g, p.b) - minOf(p.r, p.g, p.b) <= 24 && if (light) minOf(p.r, p.g, p.b) > 215 else maxOf(p.r, p.g, p.b) < 165 } }
        right >= tapBox.size * 0.95
    } }

    /** A red sign without a Tap box, such as "Use the Wealth Clock (58:59)": the right place, but too early. */
    fun cooldown(f: Frame): Boolean {
        val edge = listOf(87, 88, 89, 90, 130, 131, 132, 133).flatMap { y -> (336..626 step 5).map { x -> f[x, y] } }
        return !prompt(f) && edge.count { it.r > 90 && it.r - it.g > 50 && it.r - it.b > 50 } >= edge.size * 0.9
    }

    private val tapBox = Signs::class.java.getResourceAsStream("/signs/tapbox.txt")!!.reader().readLines().let { lines ->
        val (x0, y0) = lines[0].split(" ").map(String::toInt)
        lines.drop(1).flatMapIndexed { j, row -> row.indices.filter { row[it] != '.' }.map { Triple(x0 + it, y0 + j, row[it] == '#') } }
            .filterIndexed { i, _ -> i % 5 == 0 }
    }

    /** 0..1, the worse of the letter match and the sign match, best over small shifts. */
    fun score(f: Frame, sign: Sign) = templates[sign]?.let { score(f, it) } ?: 0.0

    private fun score(f: Frame, t: Template): Double {
        var best = 0.0
        for (dy in -SHIFT..SHIFT) for (dx in -SHIFT..SHIFT)
            best = maxOf(best, minOf(part(f, t, t.white, dx, dy, ::white), part(f, t, t.back, dx, dy) { if (t.red) red(it) else blue(it) }))
        return best
    }

    /** The same as score >= MATCH, but it gives up on a position as soon as too many pixels are wrong. */
    private fun matches(f: Frame, t: Template) = (-SHIFT..SHIFT).any { dy -> (-SHIFT..SHIFT).any { dx ->
        enough(f, t, t.white, dx, dy, ::white) && enough(f, t, t.back, dx, dy) { if (t.red) red(it) else blue(it) } } }

    private inline fun enough(f: Frame, t: Template, points: List<Pair<Int, Int>>, dx: Int, dy: Int, test: (Int) -> Boolean): Boolean {
        val most = points.size - kotlin.math.ceil(points.size * MATCH - 1e-9).toInt()
        var wrong = 0
        for ((x, y) in points) if (!test(f[t.x + x + dx, t.y + y + dy]) && ++wrong > most) return false
        return true
    }

    private inline fun part(f: Frame, t: Template, points: List<Pair<Int, Int>>, dx: Int, dy: Int, test: (Int) -> Boolean) =
        points.count { (x, y) -> test(f[t.x + x + dx, t.y + y + dy]) }.toDouble() / points.size

    private fun white(p: Int) = minOf(p.r, p.g, p.b) > 200
    private fun blue(p: Int) = p.b - p.r > 40 && p.b > 130 && p.r < 200

    private fun red(p: Int) = p.r - p.b > 80 && p.r > 130

    private fun load(name: String): Template? {
        val lines = Signs::class.java.getResourceAsStream("/signs/$name.txt")?.reader()?.readLines() ?: return null
        val (x, y) = lines[0].split(" ").map(String::toInt)
        fun all(c: Char) = lines.drop(1).flatMapIndexed { j, row -> row.indices.filter { row[it] == c }.map { it to j } }
        val red = lines.any { '-' in it }
        return Template(x, y, all('#'), all(if (red) '-' else '+').filterIndexed { i, _ -> i % 7 == 0 }, red)
    }

    private const val SHIFT = 2
    private const val MATCH = 0.85
}
