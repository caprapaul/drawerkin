package com.paul.launcher

import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.pow

/**
 * The value of arithmetic [query] (`+ − × ÷ ^ %`, brackets, `.` or `,` decimals), or null when it isn't arithmetic,
 * divides by zero or overflows. Missing `)` at the end are closed; `a + b%` and `a - b%` are relative to `a`.
 */
fun evaluate(query: String): Double? = parse(query)?.first

/**
 * The answer for the calculator line: [query]'s value with at most 12 significant digits, plain or in E notation, or null
 * when [query] isn't arithmetic, has no binary operator or `%`, or has no finite answer.
 */
fun calculate(query: String): String? {
    val (value, hasOperator) = parse(query) ?: return null
    if (!hasOperator) return null
    val rounded = BigDecimal(value).round(MathContext(12)).stripTrailingZeros()
    val size = rounded.abs()
    return if (rounded.signum() == 0 || (size >= BigDecimal("1E-9") && size < BigDecimal("1E15"))) {
        rounded.toPlainString()
    } else {
        rounded.toString()
    }
}

/** [query]'s value and whether it has a binary operator or `%`, or null when it isn't arithmetic or not finite. */
private fun parse(query: String): Pair<Double, Boolean>? {
    val tokens = tokenize(query) ?: return null
    if (tokens.isEmpty()) return null
    val parser = CalcParser(tokens)
    val value = parser.expr() ?: return null
    if (parser.pos != tokens.size) return null
    return value.v to parser.hasOperator
}

/** One token: [op] is the operator or bracket, or `n` for a number of value [num]. */
private class Token(val op: Char, val num: Double = 0.0)

/** [query]'s tokens with `−`, `×` and `÷` read as `-`, `*` and `/`, or null when it holds any other character. */
private fun tokenize(query: String): List<Token>? {
    val tokens = mutableListOf<Token>()
    var i = 0
    while (i < query.length) {
        val c = query[i]
        when {
            c.isWhitespace() -> i++
            c in '0'..'9' || c == '.' || c == ',' -> {
                val number = StringBuilder()
                while (i < query.length && query[i] in '0'..'9') number.append(query[i++])
                if (i < query.length && (query[i] == '.' || query[i] == ',')) {
                    number.append('.')
                    i++
                    val fraction = number.length
                    while (i < query.length && query[i] in '0'..'9') number.append(query[i++])
                    if (number.length == fraction) return null
                }
                val value = number.toString().toDouble()
                if (!value.isFinite()) return null
                tokens += Token('n', value)
            }
            else -> {
                val op = when (c) {
                    '+', '-', '*', '/', '^', '%', '(', ')' -> c
                    '−' -> '-'
                    '×' -> '*'
                    '÷' -> '/'
                    else -> return null
                }
                tokens += Token(op)
                i++
            }
        }
    }
    return tokens
}

/** A value [v] and whether it is a percent term, which `+` and `-` take relative to their left side. */
private class Value(val v: Double, val percent: Boolean = false)

/** Recursive descent over [tokens]; each rule gives null when the tokens don't fit it or a result isn't finite. */
private class CalcParser(private val tokens: List<Token>) {
    var pos = 0
    var hasOperator = false

    private fun peek(): Char? = tokens.getOrNull(pos)?.op

    private fun finite(v: Double): Value? = if (v.isFinite()) Value(v) else null

    fun expr(): Value? {
        var left = term() ?: return null
        while (peek() == '+' || peek() == '-') {
            val op = tokens[pos++].op
            hasOperator = true
            val right = term() ?: return null
            val sign = if (op == '+') 1.0 else -1.0
            left = finite(if (right.percent) left.v * (1 + sign * right.v) else left.v + sign * right.v) ?: return null
        }
        return left
    }

    private fun term(): Value? {
        var left = unary() ?: return null
        while (peek() == '*' || peek() == '/') {
            val op = tokens[pos++].op
            hasOperator = true
            val right = unary() ?: return null
            if (op == '/' && right.v == 0.0) return null
            left = finite(if (op == '*') left.v * right.v else left.v / right.v) ?: return null
        }
        return left
    }

    private fun unary(): Value? {
        val op = peek()
        if (op == '-' || op == '+') {
            pos++
            val inner = unary() ?: return null
            return if (op == '-') Value(-inner.v, inner.percent) else inner
        }
        return power()
    }

    private fun power(): Value? {
        val base = postfix() ?: return null
        if (peek() != '^') return base
        pos++
        hasOperator = true
        val exponent = unary() ?: return null
        return finite(base.v.pow(exponent.v))
    }

    private fun postfix(): Value? {
        val value = primary() ?: return null
        if (peek() != '%') return value
        pos++
        hasOperator = true
        return Value(value.v / 100, percent = true)
    }

    private fun primary(): Value? {
        val token = tokens.getOrNull(pos) ?: return null
        return when (token.op) {
            'n' -> {
                pos++
                Value(token.num)
            }
            '(' -> {
                pos++
                val inner = expr() ?: return null
                when (peek()) {
                    ')' -> pos++
                    null -> Unit
                    else -> return null
                }
                Value(inner.v)
            }
            else -> null
        }
    }
}
