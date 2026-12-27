// Turns tokens into a Script. Entry point: Parser.parse(source). Anything outside the subset is an error with a line number.
package bss.ahk

class Parser private constructor(private val t: List<Token>) {
    private var p = 0
    private val functions = HashMap<String, Func>()
    private val cur get() = t[p]
    private fun next() = t[p++]
    private fun fail(what: String): Nothing = throw AhkError(cur.line, what)
    private fun accept(op: String) = cur.op(op).also { if (it) p++ }
    private fun expect(op: String) { if (!accept(op)) fail("expected '$op' but found '${cur.text.trim()}'") }
    private fun skipLines() { while (cur.type == T.NEWLINE) p++ }
    private fun name(): String = if (cur.type == T.ID) next().text.lowercase() else fail("expected a name but found '${cur.text.trim()}'")

    private fun script(): Script {
        val body = ArrayList<Stmt>()
        skipLines()
        while (cur.type != T.EOF) {
            if (isFunction()) function() else body += statement()
            skipLines()
        }
        return Script(body, functions)
    }

    // --- functions ---

    /** `Name(...) {` or `Name(...) =>` at the start of a line. */
    private fun isFunction(): Boolean {
        if (cur.type != T.ID || !t[p + 1].op("(") || t[p + 1].spaced || cur.text.lowercase() in KEYWORDS) return false
        var i = p + 1
        var depth = 0
        do {
            if (t[i].op("(") || t[i].op("[")) depth++
            if (t[i].op(")") || t[i].op("]")) depth--
            if (t[i].type == T.EOF) return false
            i++
        } while (depth > 0)
        while (t[i].type == T.NEWLINE) i++
        return t[i].op("{") || t[i].op("=>")
    }

    private fun function() {
        val line = cur.line
        val name = name()
        expect("(")
        val params = ArrayList<Param>()
        while (!accept(")")) {
            if (params.isNotEmpty()) expect(",")
            val n = name()
            val rest = accept("*")
            params += Param(n, if (accept(":=")) expr() else null, rest)
        }
        skipLines()
        val body = if (accept("=>")) listOf(Return(line, expr())) else (block() as Block).body
        if (functions.put(name, Func(name, line, params, body)) != null) throw AhkError(line, "function '$name' is defined twice")
    }

    // --- statements ---

    private fun block(): Stmt {
        val line = cur.line
        expect("{")
        val body = ArrayList<Stmt>()
        skipLines()
        while (!accept("}")) {
            if (cur.type == T.EOF) throw AhkError(line, "this '{' is never closed")
            body += statement()
            skipLines()
        }
        return Block(line, body)
    }

    private fun body(): Stmt { skipLines(); return if (cur.op("{")) block() else statement() }

    private fun statement(): Stmt {
        val line = cur.line
        if (cur.op("{")) return block()
        if (cur.type == T.ID) when (cur.text.lowercase()) {
            "if" -> { p++; return ifStatement(line) }
            "loop" -> {
                p++
                val count = if (cur.type == T.NEWLINE || cur.op("{")) null else expr()
                val body = body()
                val mark = p
                skipLines()
                val until = if (cur.word("until")) { p++; expr() } else { p = mark; null }
                return Loop(line, count, body, until)
            }
            "while" -> { p++; return While(line, expr(), body()) }
            "for" -> {
                p++
                val paren = accept("(")
                val names = arrayListOf(name())
                while (accept(",")) names += name()
                if (!cur.word("in")) fail("expected 'in'")
                p++
                val list = expr()
                if (paren) expect(")")
                return For(line, names, list, body())
            }
            "switch" -> { p++; return switch(line) }
            "break" -> { p++; return Break(line).also { end() } }
            "continue" -> { p++; return Continue(line).also { end() } }
            "return" -> { p++; return Return(line, if (atEnd()) null else expr()).also { end() } }
            "global", "local", "static" -> {
                val scope = next().text.lowercase()
                val names = ArrayList<Pair<String, Expr?>>()
                if (!atEnd()) do names += name() to (if (accept(":=")) expr() else null) while (accept(","))
                end()
                return Declare(line, scope, names)
            }
            "else", "case", "default", "until", "try", "catch", "throw", "class", "goto" -> fail("'${cur.text}' is not expected here")
        }
        if (cur.op("}")) fail("this '}' has no matching '{'")
        return Do(line, expressions()).also { end() }
    }

    private fun atEnd() = cur.type == T.NEWLINE || cur.type == T.EOF || cur.op("}")
    private fun end() { if (!atEnd()) fail("unexpected '${cur.text}'") }

    private fun ifStatement(line: Int): Stmt {
        val cond = expr()
        val yes = body()
        val mark = p
        skipLines()
        if (!cur.word("else")) { p = mark; return If(line, cond, yes, null) }
        p++
        return If(line, cond, yes, body())
    }

    private fun switch(line: Int): Stmt {
        val value = expr()
        skipLines(); expect("{"); skipLines()
        val cases = ArrayList<Case>()
        while (!accept("}")) {
            val values = when {
                cur.word("default") -> { p++; null }
                cur.word("case") -> { p++; arrayListOf(expr()).also { while (accept(",")) it += expr() } }
                else -> fail("expected 'case' or 'default' but found '${cur.text.trim()}'")
            }
            expect(":")
            val body = ArrayList<Stmt>()
            skipLines()
            while (!cur.word("case") && !cur.word("default") && !cur.op("}")) {
                if (cur.type == T.EOF) throw AhkError(line, "this switch is never closed")
                body += statement()
                skipLines()
            }
            cases += Case(values, body)
        }
        return Switch(line, value, cases)
    }

    private fun expressions(): List<Expr> {
        val out = arrayListOf(command() ?: expr())
        while (accept(",")) out += expr()
        return out
    }

    /** `Sleep 500`: a name, a space, then arguments without parentheses. */
    private fun command(): Expr? {
        val id = cur
        if (id.type != T.ID) return null
        val a = t[p + 1]
        if (a.type == T.NEWLINE || a.type == T.EOF || a.op("}")) { p++; return Call(id.line, id.text.lowercase(), emptyList()) }
        val startsValue = a.type != T.OP || a.text in setOf("(", "[", "-", "+", "!", "~", "&")
        val isMaths = a.op("-") || a.op("+") || a.op("&")
        if (!a.spaced || !startsValue || (isMaths && t[p + 2].spaced)) return null
        p++
        val args = ArrayList<Arg>()
        do args += argument() while (accept(","))
        return Call(id.line, id.text.lowercase(), args)
    }

    private fun argument(): Arg {
        if (cur.op(",") || cur.op(")")) return Arg(null, false)
        val e = expr()
        return Arg(e, cur.op("*").also { if (it) p++ })
    }

    // --- expressions, loosest binding first ---

    private fun expr(): Expr {
        val id = cur
        if (id.type == T.ID && t[p + 1].type == T.OP && t[p + 1].text in ASSIGN) {
            p++
            return Assign(id.line, id.text.lowercase(), next().text, expr())
        }
        val c = binary(0)
        if (!accept("?")) return c
        val yes = expr()
        expect(":")
        return Ternary(c.line, c, yes, expr())
    }

    private fun binary(level: Int): Expr {
        if (level == LEVELS.size) return unary()
        if (level == NOT && cur.word("not")) { val l = next().line; return Unary(l, "!", binary(level)) }
        var a = binary(level + 1)
        while (true) {
            val op = when {
                cur.type == T.OP && cur.text in LEVELS[level] && !endsSpread() -> next().text
                cur.type == T.ID && cur.text.lowercase() in LEVELS[level] -> next().text.lowercase()
                level == CONCAT && startsOperand() -> "."
                else -> return a
            }
            a = Binary(a.line, op, a, binary(level + 1))
        }
    }

    /** The `*` in `f(params*)`. */
    private fun endsSpread() = cur.op("*") && (t[p + 1].op(")") || t[p + 1].op(",") || t[p + 1].op("]") || t[p + 1].type == T.NEWLINE)

    /** AHK joins two values that simply stand next to each other. */
    private fun startsOperand() = when (cur.type) {
        T.STR -> true
        T.NUM -> cur.spaced
        T.ID -> (cur.spaced || t[p - 1].type == T.STR) && cur.text.lowercase() !in WORD_OPS
        T.OP -> cur.spaced && cur.text == "("
        else -> false
    }

    private fun unary(): Expr {
        val o = cur
        if (o.op("-") || o.op("+") || o.op("!") || o.op("~")) { p++; return Unary(o.line, o.text, unary()) }
        if (o.op("++") || o.op("--")) { p++; return Step(o.line, name(), if (o.text == "++") 1 else -1, true) }
        if (o.op("&")) { p++; val n = name(); return Ref(o.line, n, if (accept(":=")) expr() else null) }
        val a = postfix()
        // ** binds tighter than a minus on its left, and is right-associative
        return if (cur.op("**")) { p++; Binary(a.line, "**", a, unary()) } else a
    }

    private fun postfix(): Expr {
        var e = primary()
        while (true) {
            e = when {
                cur.op("[") && !cur.spaced -> { p++; val i = expr(); expect("]"); Index(e.line, e, i) }
                e is Var && (cur.op("++") || cur.op("--")) && !cur.spaced -> Step(e.line, e.name, if (next().text == "++") 1 else -1, false)
                cur.op(".") && !cur.spaced && !t[p + 1].spaced -> fail("objects are not supported")
                else -> return e
            }
        }
    }

    private fun primary(): Expr {
        val k = next()
        return when {
            k.type == T.NUM -> Lit(k.line, number(k.text) ?: throw AhkError(k.line, "'${k.text}' is not a number"))
            k.type == T.STR -> Lit(k.line, k.text)
            k.type == T.ID && cur.op("(") && !cur.spaced -> { p++; Call(k.line, k.text.lowercase(), args(")")) }
            k.type == T.ID -> when (k.text.lowercase()) {
                "true" -> Lit(k.line, 1L)
                "false" -> Lit(k.line, 0L)
                else -> Var(k.line, k.text.lowercase())
            }
            k.op("(") -> { var e = expr(); while (accept(",")) e = Binary(e.line, ",", e, expr()); expect(")"); e }
            k.op("[") -> ArrayLit(k.line, args("]"))
            else -> throw AhkError(k.line, "unexpected '${k.text.replace("\n", "end of line")}'")
        }
    }

    private fun args(close: String): List<Arg> {
        val out = ArrayList<Arg>()
        if (accept(close)) return out
        do out += argument() while (accept(","))
        expect(close)
        return out
    }

    companion object {
        fun parse(source: String): Script = Parser(lex(source)).script()

        private val KEYWORDS = setOf("if", "while", "for", "loop", "switch", "return", "until", "else", "case")
        private val ASSIGN = setOf(":=", "+=", "-=", "*=", "/=", "//=", "**=", ".=")
        private val WORD_OPS = setOf("and", "or", "not", "in", "is", "until", "else")
        private val LEVELS = listOf(
            setOf("||", "or"), setOf("&&", "and"), setOf(), setOf("=", "==", "!=", "!=="), setOf("<", ">", "<=", ">="),
            setOf("."), setOf("|", "&", "^"), setOf("<<", ">>"), setOf("+", "-"), setOf("*", "/", "//"),
        )
        private const val NOT = 2
        private const val CONCAT = 5
    }
}
