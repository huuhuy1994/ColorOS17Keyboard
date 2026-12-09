package com.example.coloros17ime.core.engine

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Evaluates inline math expressions ending with '=' (e.g. "125000*3=", "(450+320)/2=", "200+15%=").
 * Pure-Kotlin recursive-descent parser with zero external dependencies.
 */
object InlineCalculatorEngine {

    data class CalcResult(
        val formatted: String,
        val raw: String,
        val expression: String
    )

    private val exprTailRegex = Regex("""([(+\-]*[0-9][0-9.,+\-*/×÷xX()% ]*[+\-*/×÷xX%][0-9.,+\-*/×÷xX()% ]*)=$""")

    fun evaluateFromContext(textBeforeCursor: String): CalcResult? {
        val trimmed = textBeforeCursor.trimEnd()
        if (!trimmed.endsWith("=")) return null
        val match = exprTailRegex.find(trimmed) ?: return null
        val rawExpr = match.groupValues[1].trim()
        val value = evaluateExpression(rawExpr) ?: return null
        if (value.isNaN() || value.isInfinite()) return null

        val rawStr = formatRaw(value)
        val formattedStr = formatLocalized(value)
        return CalcResult(formatted = formattedStr, raw = rawStr, expression = rawExpr)
    }

    fun evaluateExpression(expression: String): Double? {
        val cleaned = expression
            .replace("×", "*")
            .replace("÷", "/")
            .replace("x", "*")
            .replace("X", "*")
            .replace(" ", "")
        if (cleaned.isEmpty()) return null
        val normalized = normalizeNumbers(cleaned)
        return try {
            val parser = Parser(normalized)
            val result = parser.parseExpression()
            if (parser.isAtEnd()) result else null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Converts Vietnamese thousand separators like "125.000" -> "125000" while keeping decimals like "3.5".
     */
    private fun normalizeNumbers(input: String): String {
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (c.isDigit()) {
                val start = i
                while (i < input.length && (input[i].isDigit() || input[i] == '.' || input[i] == ',')) {
                    i++
                }
                val token = input.substring(start, i)
                sb.append(cleanNumberToken(token))
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    private fun cleanNumberToken(token: String): String {
        // Pattern like 125.000 or 1.250.000 -> strip dots
        if (Regex("""^\d{1,3}(\.\d{3})+$""").matches(token)) {
            return token.replace(".", "")
        }
        // Pattern like 125,000 or 1,250,000 -> strip commas
        if (Regex("""^\d{1,3}(,\d{3})+$""").matches(token)) {
            return token.replace(",", "")
        }
        return token.replace(',', '.')
    }

    private fun formatRaw(value: Double): String {
        val rounded = value.roundToLong()
        return if (abs(value - rounded) < 1e-9) {
            rounded.toString()
        } else {
            val df = DecimalFormat("0.####", DecimalFormatSymbols(Locale.US))
            df.format(value)
        }
    }

    private fun formatLocalized(value: Double): String {
        val symbols = DecimalFormatSymbols(Locale.US).apply {
            groupingSeparator = '.'
            decimalSeparator = ','
        }
        val rounded = value.roundToLong()
        return if (abs(value - rounded) < 1e-9) {
            DecimalFormat("#,##0", symbols).format(rounded)
        } else {
            DecimalFormat("#,##0.####", symbols).format(value)
        }
    }

    private class Parser(private val s: String) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= s.length

        private fun peek(): Char? = if (pos < s.length) s[pos] else null

        fun parseExpression(): Double {
            var left = parseTerm()
            while (true) {
                when (peek()) {
                    '+' -> {
                        pos++
                        val right = parseTermWithRelativePercent(left)
                        left += right
                    }
                    '-' -> {
                        pos++
                        val right = parseTermWithRelativePercent(left)
                        left -= right
                    }
                    else -> return left
                }
            }
        }

        private fun parseTermWithRelativePercent(base: Double): Double {
            val savedPos = pos
            val valTerm = parseTerm()
            // Handle shorthand like "200+15%" -> 200 + (200 * 0.15)
            val slice = s.substring(savedPos, pos)
            return if (slice.endsWith("%") && !slice.contains('*') && !slice.contains('/')) {
                base * valTerm
            } else {
                valTerm
            }
        }

        private fun parseTerm(): Double {
            var left = parseFactor()
            while (true) {
                when (peek()) {
                    '*' -> { pos++; left *= parseFactor() }
                    '/' -> {
                        pos++
                        val right = parseFactor()
                        if (abs(right) < 1e-12) throw ArithmeticException("Division by zero")
                        left /= right
                    }
                    else -> return left
                }
            }
        }

        private fun parseFactor(): Double {
            var sign = 1.0
            while (peek() == '+' || peek() == '-') {
                if (peek() == '-') sign = -sign
                pos++
            }
            var value = if (peek() == '(') {
                pos++
                val inner = parseExpression()
                if (peek() != ')') throw IllegalArgumentException("Unclosed parenthesis")
                pos++
                inner
            } else {
                parseNumber()
            }
            while (peek() == '%') {
                pos++
                value /= 100.0
            }
            return sign * value
        }

        private fun parseNumber(): Double {
            val start = pos
            var hasDot = false
            while (pos < s.length && (s[pos].isDigit() || (s[pos] == '.' && !hasDot))) {
                if (s[pos] == '.') hasDot = true
                pos++
            }
            if (start == pos) throw IllegalArgumentException("Expected number at $pos")
            return s.substring(start, pos).toDouble()
        }
    }
}
