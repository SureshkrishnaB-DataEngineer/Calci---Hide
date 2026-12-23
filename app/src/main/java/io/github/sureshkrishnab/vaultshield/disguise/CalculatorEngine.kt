package io.github.sureshkrishnab.vaultshield.disguise

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure Kotlin basic + scientific calculator engine.
 * Supports +, −, ×, ÷, %, parentheses, ^, √, sin, cos, tan (degrees), ln, log, π, e, and factorial.
 * Zero Android imports so it is 100% unit-testable on the JVM.
 */
object CalculatorEngine {

    sealed interface EvalResult {
        data class Value(val formatted: String, val numericValue: Double) : EvalResult
        data class Error(val message: String) : EvalResult
    }

    /**
     * Checks if the raw calculator input is purely digits (candidate PIN for vault gate).
     */
    fun extractCandidatePin(expression: String): String? {
        val trimmed = expression.trim()
        if (trimmed.length in io.github.sureshkrishnab.vaultshield.security.PinHasher.MIN_PIN_LENGTH..io.github.sureshkrishnab.vaultshield.security.PinHasher.MAX_PIN_LENGTH &&
            trimmed.all { it.isDigit() }
        ) {
            return trimmed
        }
        return null
    }

    fun evaluate(rawExpression: String, useRadians: Boolean = false): EvalResult {
        val normalized = normalize(rawExpression)
        if (normalized.isBlank()) return EvalResult.Value("0", 0.0)

        return try {
            val parser = Parser(normalized, useRadians)
            val result = parser.parseExpression()
            parser.skipWhitespace()
            if (!parser.isAtEnd()) {
                return EvalResult.Error("Syntax error")
            }
            if (result.isNaN() || result.isInfinite()) {
                return EvalResult.Error("Math error")
            }
            EvalResult.Value(formatNumber(result), result)
        } catch (e: ArithmeticException) {
            EvalResult.Error(e.message ?: "Math error")
        } catch (_: IllegalArgumentException) {
            EvalResult.Error("Syntax error")
        }
    }

    fun formatNumber(value: Double): String {
        if (value == 0.0) return "0"
        val bd = BigDecimal.valueOf(value)
            .setScale(10, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        val absVal = kotlin.math.abs(value)
        return if (absVal >= 1e12 || (absVal > 0 && absVal < 1e-9)) {
            "%.6E".format(value)
        } else {
            bd.toPlainString()
        }
    }

    private fun normalize(expr: String): String {
        var s = expr.trim()
            .replace('×', '*')
            .replace('÷', '/')
            .replace('−', '-')
            .replace('–', '-')
            .replace("π", PI.toString())
            .replace("sqrt(", "√(")
        // Implicit multiplication: 2(3) -> 2*(3), )( -> )*(
        val sb = StringBuilder(s.length + 8)
        for (i in s.indices) {
            val c = s[i]
            if (i > 0) {
                val prev = s[i - 1]
                val prevIsValue = prev.isDigit() || prev == ')' || prev == '!' || prev == '%'
                val currStartsGroup = c == '(' || c == '√'
                if (prevIsValue && currStartsGroup) {
                    sb.append('*')
                } else if (prev == ')' && c.isDigit()) {
                    sb.append('*')
                }
            }
            sb.append(c)
        }
        return sb.toString()
    }

    private class Parser(
        private val input: String,
        private val useRadians: Boolean
    ) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= input.length

        fun skipWhitespace() {
            while (!isAtEnd() && input[pos].isWhitespace()) pos++
        }

        private fun peek(): Char = if (isAtEnd()) '\u0000' else input[pos]

        private fun eat(expected: Char): Boolean {
            skipWhitespace()
            if (peek() == expected) {
                pos++
                return true
            }
            return false
        }

        fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                when {
                    eat('+') -> x += parseTerm()
                    eat('-') -> x -= parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parsePower()
            while (true) {
                when {
                    eat('*') -> x *= parsePower()
                    eat('/') -> {
                        val divisor = parsePower()
                        if (divisor == 0.0) throw ArithmeticException("Cannot divide by 0")
                        x /= divisor
                    }
                    else -> return x
                }
            }
        }

        private fun parsePower(): Double {
            var x = parseUnary()
            skipWhitespace()
            if (eat('^')) {
                val exponent = parsePower() // right-associative
                x = x.pow(exponent)
            }
            return x
        }

        private fun parseUnary(): Double {
            skipWhitespace()
            if (eat('+')) return parseUnary()
            if (eat('-')) return -parseUnary()
            return parsePostfix()
        }

        private fun parsePostfix(): Double {
            var x = parsePrimary()
            while (true) {
                when {
                    eat('%') -> x /= 100.0
                    eat('!') -> x = factorial(x)
                    else -> return x
                }
            }
        }

        private fun parsePrimary(): Double {
            skipWhitespace()
            val startPos = pos
            return when {
                eat('(') -> {
                    val value = parseExpression()
                    if (!eat(')')) throw IllegalArgumentException("Missing closing parenthesis")
                    value
                }
                eat('√') -> {
                    val arg = parseUnary()
                    if (arg < 0.0) throw ArithmeticException("Invalid square root")
                    sqrt(arg)
                }
                peek().isDigit() || peek() == '.' -> {
                    while (!isAtEnd() && (input[pos].isDigit() || input[pos] == '.')) pos++
                    if (!isAtEnd() && (input[pos] == 'E' || input[pos] == 'e')) {
                        val saved = pos
                        pos++
                        if (!isAtEnd() && (input[pos] == '+' || input[pos] == '-')) pos++
                        if (!isAtEnd() && input[pos].isDigit()) {
                            while (!isAtEnd() && input[pos].isDigit()) pos++
                        } else {
                            pos = saved
                        }
                    }
                    val token = input.substring(startPos, pos)
                    token.toDoubleOrNull() ?: throw IllegalArgumentException("Invalid number")
                }
                peek().isLetter() -> {
                    while (!isAtEnd() && input[pos].isLetter()) pos++
                    val ident = input.substring(startPos, pos).lowercase()
                    when (ident) {
                        "e" -> kotlin.math.E
                        "pi" -> PI
                        "sin" -> sin(if (useRadians) parseFunctionArg() else Math.toRadians(parseFunctionArg()))
                        "cos" -> cos(if (useRadians) parseFunctionArg() else Math.toRadians(parseFunctionArg()))
                        "tan" -> tan(if (useRadians) parseFunctionArg() else Math.toRadians(parseFunctionArg()))
                        "ln" -> {
                            val arg = parseFunctionArg()
                            if (arg <= 0.0) throw ArithmeticException("Invalid logarithm")
                            ln(arg)
                        }
                        "log" -> {
                            val arg = parseFunctionArg()
                            if (arg <= 0.0) throw ArithmeticException("Invalid logarithm")
                            log10(arg)
                        }
                        else -> throw IllegalArgumentException("Unknown function: $ident")
                    }
                }
                else -> throw IllegalArgumentException("Unexpected character: ${peek()}")
            }
        }

        private fun parseFunctionArg(): Double {
            skipWhitespace()
            return if (eat('(')) {
                val value = parseExpression()
                if (!eat(')')) throw IllegalArgumentException("Missing closing parenthesis")
                value
            } else {
                parseUnary()
            }
        }

        private fun factorial(n: Double): Double {
            if (n < 0.0 || n != kotlin.math.floor(n) || n > 170.0) {
                throw ArithmeticException("Invalid factorial")
            }
            var acc = 1.0
            var i = 2
            while (i <= n.toInt()) {
                acc *= i
                i++
            }
            return acc
        }
    }
}
