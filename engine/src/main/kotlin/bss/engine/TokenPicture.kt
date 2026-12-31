// What goes into the token model and what comes out; the same as shrink() and find() in scripts/tokens/net.py.
// Entry points: TokenPicture.shrink, TokenPicture.find.
package bss.engine

import java.nio.FloatBuffer

object TokenPicture {
    /** The rows of the screen that the model sees; above are the game's own bars and icons. */
    val ROWS = 108..539
    const val WIDTH = 640
    const val HEIGHT = 288
    private const val CELL = 12.0 // screen pixels per cell of the answer
    const val COLS = 80
    const val LINES = 36

    /** Two pixels out of three, both ways: red, green and blue from 0 to 255. Each is 3/4 of its nearest old pixel and 1/4 of the next. */
    fun shrink(f: Frame, to: FloatBuffer) {
        for (y in 0 until HEIGHT) {
            val near = ROWS.first + y / 2 * 3 + y % 2 * 2
            val next = ROWS.first + y / 2 * 3 + 1
            for (x in 0 until WIDTH) {
                val a = x / 2 * 3 + x % 2 * 2
                val b = x / 2 * 3 + 1
                val p = f[a, near]; val q = f[b, near]; val r = f[a, next]; val s = f[b, next]
                to.put((9 * p.r + 3 * (q.r + r.r) + s.r) / 16f)
                to.put((9 * p.g + 3 * (q.g + r.g) + s.g) / 16f)
                to.put((9 * p.b + 3 * (q.b + r.b) + s.b) / 16f)
            }
        }
    }

    /** The answer has for each cell a score per kind, then where in the cell the middle is. A token is a cell that beats its neighbours. */
    fun find(answer: FloatBuffer, names: List<String>, sure: Double = 0.3): List<Seen> {
        val each = names.size + 2
        val best = FloatArray(COLS * LINES)
        val kind = IntArray(COLS * LINES)
        for (i in best.indices) for (k in names.indices) answer[i * each + k].let { if (it > best[i]) { best[i] = it; kind[i] = k } }
        return best.indices.filter { i ->
            best[i] >= sure && (-1..1).all { dy -> (-1..1).all { dx ->
                val x = i % COLS + dx
                val y = i / COLS + dy
                x !in 0 until COLS || y !in 0 until LINES || best[y * COLS + x] <= best[i]
            } }
        }.map { i -> Seen(names[kind[i]], best[i].toDouble(), (i % COLS + answer[i * each + names.size]) * CELL, (i / COLS + answer[i * each + names.size + 1]) * CELL + ROWS.first) }
    }
}
