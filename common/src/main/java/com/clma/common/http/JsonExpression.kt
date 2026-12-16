package com.clma.common.http

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Small expression language over a JSON object.
 *
 * Grammar (lowest precedence first):
 *   concat         := additive { "++" additive }
 *   additive       := multiplicative { ("+" | "-") multiplicative }
 *   multiplicative := unary { ("*" | "/" | "x" | "X") unary }
 *   unary          := ("+" | "-") unary | primary
 *   primary        := number | string | path | "(" concat ")"
 *   path           := identifier { "." identifier | "[" number "]" }
 *
 * Results are strings. Missing paths and JSON null give "". Objects and arrays give their JSON text.
 * Numeric JSON values are rounded to two decimals before use. Arithmetic treats non-numeric strings as 0.
 */

data class ParseResult(
    val success: Boolean,
    val expr: Expr? = null,
    val errorMessage: String? = null,
)

/** Marker for parsed expressions; instances are produced by [parseExpression]. */
sealed interface Expr

fun parseExpression(input: String): ParseResult = try {
    ParseResult(success = true, expr = Parser(scan(input)).parseAll())
} catch (e: ExpressionError) {
    ParseResult(success = false, errorMessage = e.message)
} catch (e: Exception) {
    ParseResult(success = false, errorMessage = e.message ?: "Unknown error")
}

fun isJsonExprValid(input: String): Boolean = parseExpression(input).success

/** Evaluates [input] against [root]. Throws on syntax errors. */
fun evaluateJsonExpr(input: String, root: JsonObject): String {
    val tree = Parser(scan(input)).parseAll()
    return when (val result = Evaluator(root).run(tree)) {
        is Text -> result.s
        is Number -> formatPlain(result.d)
    }
}

private class ExpressionError(message: String) : RuntimeException(message)

// ---------------------------------------------------------------- tokens

private enum class Kind { NAME, NUMBER, TEXT, DOT, OPEN_INDEX, CLOSE_INDEX, OPEN, CLOSE, PLUS, MINUS, TIMES, DIVIDE, CONCAT, END }

private class Token(val kind: Kind, val text: String, val at: Int)

private fun scan(src: String): List<Token> {
    val out = ArrayList<Token>()
    var p = 0
    while (true) {
        while (p < src.length && src[p].isWhitespace()) p++
        if (p >= src.length) break
        val start = p
        val c = src[p]
        val single = when (c) {
            '.' -> Kind.DOT
            '[' -> Kind.OPEN_INDEX
            ']' -> Kind.CLOSE_INDEX
            '(' -> Kind.OPEN
            ')' -> Kind.CLOSE
            '-' -> Kind.MINUS
            '*' -> Kind.TIMES
            '/' -> Kind.DIVIDE
            'x', 'X' -> Kind.TIMES
            else -> null
        }
        if (single != null) {
            out += Token(single, c.toString(), start)
            p++
            continue
        }
        if (c == '+') {
            if (p + 1 < src.length && src[p + 1] == '+') {
                out += Token(Kind.CONCAT, "++", start)
                p += 2
            } else {
                out += Token(Kind.PLUS, "+", start)
                p++
            }
            continue
        }
        if (c == '"') {
            val text = StringBuilder()
            p++
            var closed = false
            while (p < src.length) {
                val ch = src[p++]
                if (ch == '"') {
                    closed = true
                    break
                }
                if (ch != '\\') {
                    text.append(ch)
                    continue
                }
                if (p >= src.length) break
                when (val e = src[p++]) {
                    'n' -> text.append('\n')
                    'r' -> text.append('\r')
                    't' -> text.append('\t')
                    else -> text.append(e) // includes \\ and \" and unknown escapes
                }
            }
            if (!closed) throw ExpressionError("Unterminated string starting at " + start)
            out += Token(Kind.TEXT, text.toString(), start)
            continue
        }
        if (c.isDigit()) {
            while (p < src.length && src[p].isDigit()) p++
            if (p < src.length && src[p] == '.') {
                p++
                while (p < src.length && src[p].isDigit()) p++
            }
            out += Token(Kind.NUMBER, src.substring(start, p), start)
            continue
        }
        if (c == '_' || c.isLetter()) {
            p++
            while (p < src.length && (src[p] == '_' || src[p].isLetterOrDigit())) p++
            out += Token(Kind.NAME, src.substring(start, p), start)
            continue
        }
        throw ExpressionError("Unexpected character '" + c + "' at " + start)
    }
    out += Token(Kind.END, "", src.length)
    return out
}

// ---------------------------------------------------------------- syntax tree

private class Literal(val value: Value) : Expr
private class Signed(val negative: Boolean, val operand: Expr) : Expr
private class Operation(val symbol: Kind, val left: Expr, val right: Expr) : Expr
private class Path(val steps: List<Step>) : Expr
private sealed interface Step {
    class Field(val name: String) : Step
    class Element(val index: Int) : Step
}

private class Parser(private val tokens: List<Token>) {
    private var i = 0

    private val current get() = tokens[i]
    private fun take(): Token = tokens[i++]
    private fun accept(kind: Kind): Boolean = if (current.kind == kind) { i++; true } else false
    private fun expect(kind: Kind): Token {
        if (current.kind != kind) throw ExpressionError("Expected " + kind + " but got " + current.kind)
        return take()
    }

    fun parseAll(): Expr {
        val e = concat()
        expect(Kind.END)
        return e
    }

    private fun concat(): Expr {
        var left = additive()
        while (accept(Kind.CONCAT)) left = Operation(Kind.CONCAT, left, additive())
        return left
    }

    private fun additive(): Expr {
        var left = multiplicative()
        while (current.kind == Kind.PLUS || current.kind == Kind.MINUS) {
            val op = take().kind
            left = Operation(op, left, multiplicative())
        }
        return left
    }

    private fun multiplicative(): Expr {
        var left = unary()
        while (current.kind == Kind.TIMES || current.kind == Kind.DIVIDE) {
            val op = take().kind
            left = Operation(op, left, unary())
        }
        return left
    }

    private fun unary(): Expr {
        if (current.kind == Kind.MINUS || current.kind == Kind.PLUS) {
            val negative = take().kind == Kind.MINUS
            return Signed(negative, unary())
        }
        return primary()
    }

    private fun primary(): Expr = when (current.kind) {
        Kind.NUMBER -> Literal(Number(take().text.toDouble()))
        Kind.TEXT -> Literal(Text(take().text))
        Kind.NAME -> path()
        Kind.OPEN -> {
            take()
            val inner = concat()
            expect(Kind.CLOSE)
            inner
        }
        else -> throw ExpressionError("Expected primary expression, got " + current.kind)
    }

    private fun path(): Expr {
        val steps = ArrayList<Step>()
        steps += Step.Field(expect(Kind.NAME).text)
        while (true) {
            if (accept(Kind.DOT)) {
                steps += Step.Field(expect(Kind.NAME).text)
            } else if (accept(Kind.OPEN_INDEX)) {
                val n = expect(Kind.NUMBER).text.toDouble().toInt()
                steps += Step.Element(n)
                expect(Kind.CLOSE_INDEX)
            } else {
                break
            }
        }
        return Path(steps)
    }
}

// ---------------------------------------------------------------- evaluation

private sealed interface Value
private class Text(val s: String) : Value
private class Number(val d: Double) : Value

private class Evaluator(private val root: JsonObject) {
    fun run(e: Expr): Value = when (e) {
        is Literal -> e.value
        is Signed -> {
            val n = asNumber(run(e.operand))
            Number(if (e.negative) -n else n)
        }
        is Operation -> operate(e)
        is Path -> fromJson(lookup(e))
        else -> throw ExpressionError("Unknown expression")
    }

    private fun operate(e: Operation): Value {
        val l = run(e.left)
        val r = run(e.right)
        return when (e.symbol) {
            Kind.CONCAT -> Text(asText(l) + asText(r))
            Kind.PLUS -> Number(asNumber(l) + asNumber(r))
            Kind.MINUS -> Number(asNumber(l) - asNumber(r))
            Kind.TIMES -> Number(asNumber(l) * asNumber(r))
            Kind.DIVIDE -> Number(asNumber(l) / asNumber(r))
            else -> throw ExpressionError("Unsupported binary operator")
        }
    }

    private fun lookup(path: Path): JsonElement? {
        var node: JsonElement = root
        for (step in path.steps) {
            node = when (step) {
                is Step.Field -> (node as? JsonObject)?.get(step.name) ?: return null
                is Step.Element -> (node as? JsonArray)?.getOrNull(step.index) ?: return null
            }
        }
        return node
    }

    private fun fromJson(element: JsonElement?): Value {
        if (element == null || element is JsonNull) return Text("")
        if (element is JsonPrimitive) {
            if (element.isString) return Text(element.content)
            val numeric = element.content.toDoubleOrNull() ?: return Text(element.content)
            return Number("%.2f".format(numeric).toDouble())
        }
        return Text(element.toString())
    }

    private fun asNumber(v: Value): Double = when (v) {
        is Number -> v.d
        is Text -> v.s.toDoubleOrNull() ?: 0.0
    }

    private fun asText(v: Value): String = when (v) {
        is Text -> v.s
        is Number -> formatPlain(v.d)
    }
}

private fun formatPlain(d: Double): String {
    if (!d.isFinite()) return d.toString()
    val whole = d.toLong()
    return if (whole.toDouble() == d) whole.toString() else d.toString()
}
