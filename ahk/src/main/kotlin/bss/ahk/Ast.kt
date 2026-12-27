// Syntax tree of a script. Built by Parser, run by Interpreter.
package bss.ahk

sealed interface Expr { val line: Int }
data class Lit(override val line: Int, val value: Any) : Expr
data class Var(override val line: Int, val name: String) : Expr
data class Unary(override val line: Int, val op: String, val x: Expr) : Expr
data class Binary(override val line: Int, val op: String, val a: Expr, val b: Expr) : Expr
data class Ternary(override val line: Int, val cond: Expr, val yes: Expr, val no: Expr) : Expr
data class Assign(override val line: Int, val name: String, val op: String, val value: Expr) : Expr
data class Step(override val line: Int, val name: String, val by: Int, val before: Boolean) : Expr
data class Ref(override val line: Int, val name: String, val initial: Expr?) : Expr
data class ArrayLit(override val line: Int, val items: List<Arg>) : Expr
data class Index(override val line: Int, val target: Expr, val index: Expr) : Expr
data class Call(override val line: Int, val name: String, val args: List<Arg>) : Expr
data class Arg(val value: Expr?, val spread: Boolean)

sealed interface Stmt { val line: Int }
data class Do(override val line: Int, val exprs: List<Expr>) : Stmt
data class Block(override val line: Int, val body: List<Stmt>) : Stmt
data class If(override val line: Int, val cond: Expr, val yes: Stmt, val no: Stmt?) : Stmt
data class Loop(override val line: Int, val count: Expr?, val body: Stmt, val until: Expr?) : Stmt
data class While(override val line: Int, val cond: Expr, val body: Stmt) : Stmt
data class For(override val line: Int, val names: List<String>, val list: Expr, val body: Stmt) : Stmt
data class Switch(override val line: Int, val value: Expr, val cases: List<Case>) : Stmt
data class Case(val values: List<Expr>?, val body: List<Stmt>) // null = default
data class Break(override val line: Int) : Stmt
data class Continue(override val line: Int) : Stmt
data class Return(override val line: Int, val value: Expr?) : Stmt
data class Declare(override val line: Int, val scope: String, val names: List<Pair<String, Expr?>>) : Stmt

class Param(val name: String, val default: Expr?, val rest: Boolean)
class Func(val name: String, val line: Int, val params: List<Param>, val body: List<Stmt>)
class Script(val body: List<Stmt>, val functions: Map<String, Func>)
