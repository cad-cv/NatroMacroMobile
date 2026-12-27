// Runs a parsed Script against a Host. Entry point: Interpreter(host, vars).run(script).
package bss.ahk

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** @property stillHeld keys the script itself forgot to release; they were released afterwards. */
class RunResult(val stillHeld: Set<String>)

class Interpreter(private val host: Host, variables: Map<String, Any>, tapHoldMs: Int = 40, tapGapMs: Int = 40) {
    private val globals = HashMap<String, Any>().apply { variables.forEach { (k, v) -> put(k.lowercase(), v) } }
    private val statics = HashMap<String, Any>()
    private val timing = Timing(host, tapHoldMs, tapGapMs)
    private var functions: Map<String, Func> = emptyMap()
    private var keyDelay: Any = globals["keydelay"] ?: 20L
    private var turnedLR = 0L // camera turns made through nm_CameraRotation, undone at the end
    private var turnedUD = 0L
    private var idleSteps = 0
    private var depth = 0

    private class Frame(val func: Func?) {
        val locals = HashMap<String, Any>()
        val global = HashSet<String>()
        val static = HashSet<String>()
        val index = ArrayDeque<Long>()
    }

    private class RefValue(val get: () -> Any, val set: (Any) -> Unit)
    private object BreakLoop : RuntimeException(null, null, false, false) { private fun readResolve(): Any = BreakLoop }
    private object ContinueLoop : RuntimeException(null, null, false, false) { private fun readResolve(): Any = ContinueLoop }
    private class ReturnValue(val value: Any) : RuntimeException(null, null, false, false)

    /** Always releases every key, also when the script fails or the macro is stopped. */
    fun run(script: Script): RunResult {
        functions = script.functions
        val left: Set<String>
        try {
            try { block(script.body, Frame(null)) } catch (_: ReturnValue) {}
            undoCamera()
        } catch (e: Exception) { // ended from outside, such as by a planter's sign: the next script expects the usual camera
            if (e !is InterruptedException) { timing.releaseAll(); undoCamera() }
            throw e
        } finally {
            left = timing.releaseAll()
        }
        return RunResult(left)
    }

    // --- statements ---

    private fun block(body: List<Stmt>, f: Frame) = body.forEach { exec(it, f) }

    private fun exec(s: Stmt, f: Frame) {
        if (++idleSteps > 1_000_000) throw AhkError(s.line, "the script runs in circles without ever waiting")
        if (Thread.interrupted()) throw InterruptedException()
        when (s) {
            is Do -> s.exprs.forEach { eval(it, f) }
            is Block -> block(s.body, f)
            is If -> if (truthy(eval(s.cond, f))) exec(s.yes, f) else s.no?.let { exec(it, f) }
            is Loop -> {
                val n = s.count?.let { num(eval(it, f), s.line).toLong() } ?: Long.MAX_VALUE
                repeating(f, s.body, { it <= n }) { s.until == null || !truthy(eval(s.until, f)) }
            }
            is While -> repeating(f, s.body, { truthy(eval(s.cond, f)) }) { true }
            is For -> {
                val list = (eval(s.list, f) as? AhkArray ?: throw AhkError(s.line, "'for' needs a list")).items
                repeating(f, s.body, { i ->
                    (i <= list.size).also { more ->
                        if (more) {
                            assign(s.names.last(), list[i.toInt() - 1], f)
                            if (s.names.size > 1) assign(s.names[0], i, f)
                        }
                    }
                }) { true }
            }
            is Switch -> {
                val v = eval(s.value, f)
                val hit = s.cases.firstOrNull { c -> c.values?.any { truthy(binary("=", v, eval(it, f), s.line)) } == true }
                    ?: s.cases.firstOrNull { it.values == null }
                hit?.let { block(it.body, f) }
            }
            is Break -> throw BreakLoop
            is Continue -> throw ContinueLoop
            is Return -> throw ReturnValue(s.value?.let { eval(it, f) } ?: "")
            is Declare -> s.names.forEach { (n, init) ->
                when (s.scope) {
                    "global" -> { f.global += n; init?.let { assign(n, eval(it, f), f) } }
                    "static" -> { f.static += n; if (key(f, n) !in statics) statics[key(f, n)] = init?.let { eval(it, f) } ?: "" }
                    else -> f.locals[n] = init?.let { eval(it, f) } ?: ""
                }
            }
        }
    }

    private fun repeating(f: Frame, body: Stmt, more: (Long) -> Boolean, again: () -> Boolean) {
        var i = 1L
        f.index.addLast(i)
        try {
            while (true) {
                f.index[f.index.size - 1] = i
                if (!more(i)) break
                try { exec(body, f) } catch (_: ContinueLoop) {}
                if (!again()) break
                i++
            }
        } catch (_: BreakLoop) {
        } finally { f.index.removeLast() }
    }

    // --- variables ---

    private fun key(f: Frame, n: String) = "${f.func?.name}:$n"

    private fun read(n: String, f: Frame, line: Int): Any = when {
        n == "a_index" -> f.index.lastOrNull() ?: 0L
        n == "a_keydelay" -> keyDelay
        n == "a_tickcount" -> host.nanos() / 1_000_000
        n in f.static -> statics.getValue(key(f, n))
        else -> f.locals[n] ?: globals[n] ?: throw AhkError(line, "'$n' has no value")
    }

    private fun assign(n: String, v: Any, f: Frame): Any {
        when {
            n in f.static -> statics[key(f, n)] = v
            f.func == null || n in f.global -> globals[n] = v
            else -> f.locals[n] = v
        }
        return v
    }

    // --- expressions ---

    private fun eval(e: Expr, f: Frame): Any = when (e) {
        is Lit -> e.value
        is Var -> read(e.name, f, e.line)
        is Unary -> eval(e.x, f).let { v ->
            when (e.op) {
                "!" -> bool(!truthy(v))
                "-" -> num(v, e.line).let { if (it is Long) -it else -it.toDouble() }
                "+" -> num(v, e.line)
                else -> num(v, e.line).toLong().inv()
            }
        }
        is Binary -> when (e.op) {
            "&&", "and" -> eval(e.a, f).let { if (truthy(it)) eval(e.b, f) else it }
            "||", "or" -> eval(e.a, f).let { if (truthy(it)) it else eval(e.b, f) }
            "," -> { eval(e.a, f); eval(e.b, f) }
            else -> binary(e.op, eval(e.a, f), eval(e.b, f), e.line)
        }
        is Ternary -> if (truthy(eval(e.cond, f))) eval(e.yes, f) else eval(e.no, f)
        is Assign -> {
            val v = eval(e.value, f)
            assign(e.name, if (e.op == ":=") v else binary(e.op.dropLast(1), read(e.name, f, e.line), v, e.line), f)
        }
        is Step -> {
            val old = read(e.name, f, e.line)
            val new = assign(e.name, binary("+", old, e.by.toLong(), e.line), f)
            if (e.before) new else old
        }
        is Ref -> { e.initial?.let { assign(e.name, eval(it, f), f) }; RefValue({ read(e.name, f, e.line) }) { assign(e.name, it, f) } }
        is ArrayLit -> AhkArray(arguments(e.items, f).map { it ?: "" })
        is Index -> {
            val list = (eval(e.target, f) as? AhkArray ?: throw AhkError(e.line, "only lists can be indexed")).items
            val i = num(eval(e.index, f), e.line).toInt()
            list.getOrNull(if (i < 0) list.size + i else i - 1) ?: throw AhkError(e.line, "the list has no item $i")
        }
        is Call -> call(e, f)
    }

    private fun arguments(a: List<Arg>, f: Frame): List<Any?> = a.flatMap {
        val v = it.value?.let { x -> eval(x, f) }
        if (it.spread) (v as? AhkArray ?: throw AhkError(it.value!!.line, "only a list can be spread with *")).items else listOf(v)
    }

    private fun call(e: Call, f: Frame): Any {
        val a = arguments(e.args, f)
        functions[e.name]?.let { return callFunction(it, a, e.line) }
        val min = BUILT_IN[e.name] ?: throw AhkError(e.line, "'${e.name}' is not supported")
        if (a.size < min.first || a.size > min.last) throw AhkError(e.line, "'${e.name}' got ${a.size} values")
        fun value(i: Int) = a.getOrNull(i) ?: throw AhkError(e.line, "'${e.name}' needs a value here")
        fun n(i: Int) = num(value(i), e.line)
        fun d(i: Int) = n(i).toDouble()
        when (e.name) {
            "send", "sendinput", "sendevent" -> timing.send(parseSend(text(value(0))) { host.warn("line ${e.line}: $it") })
            "sleep", "hypersleep" -> { idleSteps = 0; timing.sleep(d(0)) }
            "walk" -> { idleSteps = 0; timing.walk(d(0), if (a.size > 1) n(1).toInt() else 0) }
            "nm_walk" -> { idleSteps = 0; walkKeys(d(0), value(1), a.getOrNull(2), e.line) }
            "nm_gotoramp" -> {
                walkKeys(5.0, globals.getValue("fwdkey"), null, e.line)
                walkKeys(9.2 * num(globals.getValue("hiveslot"), e.line).toDouble() - 4, globals.getValue("rightkey"), null, e.line)
            }
            "nm_gotocannon" -> { idleSteps = 0; host.gotoCannon(); timing.resync() }
            "nm_camerarotation" -> rotate(text(value(0)), n(1).toLong(), e.line)
            "setkeydelay" -> a.getOrNull(0)?.let { keyDelay = num(it, e.line) }
            "dllcall" -> {
                if (!text(value(0)).equals("GetSystemTimeAsFileTime", true)) throw AhkError(e.line, "DllCall \"${text(value(0))}\" is not supported")
                (value(2) as? RefValue ?: throw AhkError(e.line, "DllCall needs &variable")).set(host.nanos() / 100)
            }
            "sqrt" -> return if (d(0) < 0) throw AhkError(e.line, "square root of a negative number") else kotlin.math.sqrt(d(0))
            "abs" -> return n(0).let { if (it is Long) abs(it) else abs(it.toDouble()) }
            "floor" -> return kotlin.math.floor(d(0)).toLong()
            "ceil" -> return kotlin.math.ceil(d(0)).toLong()
            "sin" -> return kotlin.math.sin(d(0))
            "cos" -> return kotlin.math.cos(d(0))
            "round" -> return round(d(0), if (a.size > 1) n(1).toInt() else 0)
            "mod" -> {
                if (d(1) == 0.0) throw AhkError(e.line, "division by zero")
                return if (n(0) is Long && n(1) is Long) n(0).toLong() % n(1).toLong() else d(0) % d(1)
            }
            "max", "min" -> {
                val all = a.indices.map { n(it) }
                val pick: (Number, Number) -> Number = { x, y -> if ((x.toDouble() > y.toDouble()) == (e.name == "max")) x else y }
                return all.reduce(pick)
            }
            "random" -> return n(0).toLong() + (Math.random() * (max(n(0).toLong(), n(1).toLong()) - min(n(0).toLong(), n(1).toLong()) + 1)).toLong()
        }
        return ""
    }

    /** AHK rounds halves away from zero. */
    private fun round(x: Double, digits: Int): Any {
        val r = java.math.BigDecimal(x.toString()).setScale(digits, java.math.RoundingMode.HALF_UP)
        return if (digits > 0) r.toDouble() else r.toLong()
    }

    private fun callFunction(fn: Func, a: List<Any?>, line: Int): Any {
        if (depth > 50) throw AhkError(line, "'${fn.name}' calls itself too often")
        val f = Frame(fn)
        fn.params.forEachIndexed { i, p ->
            f.locals[p.name] = when {
                p.rest -> AhkArray(a.drop(i).map { it ?: "" })
                else -> a.getOrNull(i) ?: p.default?.let { eval(it, f) } ?: throw AhkError(line, "'${fn.name}' needs '${p.name}'")
            }
        }
        if (a.size > fn.params.size && fn.params.lastOrNull()?.rest != true) throw AhkError(line, "'${fn.name}' got too many values")
        depth++
        try { block(fn.body, f) } catch (r: ReturnValue) { return r.value } finally { depth-- }
        return ""
    }

    private fun walkKeys(tiles: Double, k1: Any, k2: Any?, line: Int) {
        val keys = listOfNotNull(k1, k2?.takeIf(::truthy)).map { KeyNames.of(text(it)) ?: throw AhkError(line, "'${text(it)}' is not a key") }
        timing.send(keys.map { KeyAction(it, true) })
        timing.walk(tiles, 0)
        timing.send(keys.map { KeyAction(it, false) })
    }

    private fun rotate(dir: String, count: Long, line: Int) {
        val key = globals["rot${dir.lowercase()}"] ?: throw AhkError(line, "unknown camera direction '$dir'")
        tap(key, count)
        when (dir.lowercase()) { "left" -> turnedLR -= count; "right" -> turnedLR += count; "up" -> turnedUD -= count; "down" -> turnedUD += count }
    }

    private fun tap(key: Any, times: Long) = timing.send(parseSend("{${text(key)} $times}") { host.warn(it) })

    private fun undoCamera() {
        if (turnedLR != 0L) tap(globals.getValue(if (turnedLR > 0) "rotleft" else "rotright"), abs(turnedLR) % 8)
        if (turnedUD != 0L) tap(globals.getValue(if (turnedUD > 0) "rotup" else "rotdown"), abs(turnedUD))
    }

    private companion object {
        /** name -> how many values it takes */
        val BUILT_IN = mapOf("send" to 1..1, "sendinput" to 1..1, "sendevent" to 1..1, "sleep" to 1..1, "hypersleep" to 1..1, "walk" to 1..2,
            "nm_walk" to 2..3, "nm_gotoramp" to 0..0, "nm_gotocannon" to 0..0, "nm_camerarotation" to 2..2, "setkeydelay" to 0..3,
            "dllcall" to 3..3, "sqrt" to 1..1, "abs" to 1..1, "floor" to 1..1, "ceil" to 1..1, "sin" to 1..1, "cos" to 1..1, "round" to 1..2,
            "mod" to 2..2, "max" to 1..99, "min" to 1..99, "random" to 2..2)
    }
}
