// AHK values are Long, Double, String or AhkArray. Conversion and arithmetic rules live here.
package bss.ahk

import kotlin.math.floor
import kotlin.math.pow

class AhkArray(val items: List<Any>)

/** The number a text stands for, or null. */
fun number(s: String): Number? {
    val x = s.trim()
    if (x.startsWith("0x", true)) return x.drop(2).toLongOrNull(16)
    if (x.isEmpty() || !(x.last().isDigit() || x.last() == '.')) return null // toDouble would accept "1d" and "NaN"
    return x.toLongOrNull() ?: x.toDoubleOrNull()
}

internal fun num(v: Any, line: Int): Number = when (v) {
    is Number -> v
    is String -> number(v) ?: throw AhkError(line, "expected a number but got \"$v\"")
    else -> throw AhkError(line, "expected a number but got a list")
}

fun text(v: Any): String = if (v is AhkArray) "Array" else v.toString()
fun truthy(v: Any): Boolean = when (v) {
    is Number -> v.toDouble() != 0.0
    is String -> v.isNotEmpty() && number(v)?.let { it.toDouble() != 0.0 } != false
    else -> true
}

internal fun bool(b: Boolean): Any = if (b) 1L else 0L

internal fun binary(op: String, a: Any, b: Any, line: Int): Any {
    if (op == ".") return text(a) + text(b)
    if (op == "=" || op == "==" || op == "!=" || op == "!==") {
        val x = if (a is String && b is String) null else asNumber(a)
        val y = asNumber(b)
        val same = if (x != null && y != null) x.toDouble() == y.toDouble() else text(a).equals(text(b), ignoreCase = op == "=" || op == "!=")
        return bool(same != op.startsWith("!"))
    }
    val x = num(a, line)
    val y = num(b, line)
    val whole = x is Long && y is Long
    val p = x.toDouble()
    val q = y.toDouble()
    return when (op) {
        "+" -> if (whole) x.toLong() + y.toLong() else p + q
        "-" -> if (whole) x.toLong() - y.toLong() else p - q
        "*" -> if (whole) x.toLong() * y.toLong() else p * q
        "/" -> { if (q == 0.0) throw AhkError(line, "division by zero"); p / q }
        "//" -> {
            if (q == 0.0) throw AhkError(line, "division by zero")
            if (whole) x.toLong() / y.toLong() else floor(p / q)
        }
        "**" -> if (whole && y.toLong() >= 0) p.pow(q).let { if (it < 9e15 && it > -9e15) it.toLong() else it } else p.pow(q)
        "<" -> bool(p < q)
        ">" -> bool(p > q)
        "<=" -> bool(p <= q)
        ">=" -> bool(p >= q)
        "&" -> x.toLong() and y.toLong()
        "|" -> x.toLong() or y.toLong()
        "^" -> x.toLong() xor y.toLong()
        "<<" -> x.toLong() shl y.toInt()
        ">>" -> x.toLong() shr y.toInt()
        else -> throw AhkError(line, "'$op' is not supported")
    }
}

private fun asNumber(v: Any): Number? = when (v) { is Number -> v; is String -> number(v); else -> null }
