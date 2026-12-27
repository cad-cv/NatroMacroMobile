// Splits AHK v2 source into tokens. Entry point: lex().
package bss.ahk

class AhkError(val line: Int, message: String) : Exception("line $line: $message")

enum class T { NUM, STR, ID, OP, NEWLINE, EOF }

/** [spaced] = whitespace before it; AHK gives that meaning (`Sleep 500`, `"a" b`). */
data class Token(val type: T, val text: String, val line: Int, val spaced: Boolean) {
    fun op(s: String) = type == T.OP && text == s
    fun word(s: String) = type == T.ID && text.equals(s, ignoreCase = true)
}

private val OPS = listOf(
    ">>>=", "**=", "//=", "<<=", ">>=", ">>>", "!==", ":=", "+=", "-=", "*=", "/=", ".=", "|=", "&=", "^=", "??", "**", "//", "==",
    "!=", "<=", ">=", "&&", "||", "++", "--", "=>", "<<", ">>", "~=", "+", "-", "*", "/", "=", "<", ">", "!", "~", "&", "|", "^",
    "?", ":", ",", "(", ")", "[", "]", "{", "}", ".", "%",
)

fun lex(source: String): List<Token> {
    val s = source.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
    val out = ArrayList<Token>()
    var i = 0
    var line = 1
    var depth = 0 // inside ( ) or [ ] a line break means nothing
    var spaced = true
    fun add(t: T, text: String) { out += Token(t, text, line, spaced); spaced = false }
    while (i < s.length) {
        val c = s[i]
        when {
            c == '\n' -> {
                if (depth == 0 && out.isNotEmpty() && out.last().type != T.NEWLINE) add(T.NEWLINE, "\n")
                line++; i++; spaced = true
            }
            c.isWhitespace() -> { i++; spaced = true }
            c == ';' && spaced -> while (i < s.length && s[i] != '\n') i++
            c == '/' && s.startsWith("/*", i) && (out.isEmpty() || out.last().type == T.NEWLINE) -> {
                val end = s.indexOf("*/", i).let { if (it < 0) s.length else it + 2 }
                line += s.substring(i, end).count { it == '\n' }
                i = end
            }
            c == '"' || c == '\'' -> {
                val b = StringBuilder()
                var j = i + 1
                while (true) {
                    if (j >= s.length || s[j] == '\n') throw AhkError(line, "text is missing its closing quote")
                    if (s[j] == c) break
                    if (s[j] == '`' && j + 1 < s.length) {
                        j++
                        b.append(when (s[j]) { 'n' -> '\n'; 't' -> '\t'; 'r' -> '\r'; 's' -> ' '; else -> s[j] })
                    } else b.append(s[j])
                    j++
                }
                add(T.STR, b.toString()); i = j + 1
            }
            c.isDigit() || (c == '.' && s.getOrNull(i + 1)?.isDigit() == true && out.lastOrNull()?.let { !spaced && (it.type == T.ID || it.op(")")) } != true) -> {
                val m = Regex("0[xX][0-9a-fA-F]+|(\\d+(\\.\\d*)?|\\.\\d+)([eE][+-]?\\d+)?").matchAt(s, i)!!.value
                add(T.NUM, m); i += m.length
                if (s.getOrNull(i)?.let { it.isLetter() || it == '_' } == true) throw AhkError(line, "'$m${s[i]}' is not a number")
            }
            c.isLetter() || c == '_' || c == '#' -> {
                var j = i + 1
                while (j < s.length && (s[j].isLetterOrDigit() || s[j] == '_')) j++
                add(T.ID, s.substring(i, j)); i = j
            }
            else -> {
                val o = OPS.firstOrNull { s.startsWith(it, i) } ?: throw AhkError(line, "unexpected character '$c'")
                if (o == "(" || o == "[") depth++
                if (o == ")" || o == "]") depth = maxOf(0, depth - 1)
                add(T.OP, o); i += o.length
            }
        }
    }
    if (out.isNotEmpty() && out.last().type != T.NEWLINE) add(T.NEWLINE, "\n")
    out += Token(T.EOF, "end of file", line, true)
    return joinLines(out)
}

/** A line that starts with one of these continues the line above it. */
private val CONTINUES = setOf(",", "&&", "||", "?", ":", ".", "+", "*", "/", "//", "**", "=", "==", "!=", "<", ">", "<=", ">=", ":=", "+=", "-=")

private fun joinLines(t: List<Token>) = t.filterIndexed { i, x ->
    x.type != T.NEWLINE || t[i + 1].let { it.type != T.OP || it.text !in CONTINUES }
}
