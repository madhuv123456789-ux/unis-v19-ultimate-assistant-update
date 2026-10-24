package com.unis.assistant

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

object LocalCalculationEngine {
    data class Result(val recognized: Boolean, val value: Double?)

    private val numberWords = mapOf(
        "zero" to "0", "one" to "1", "two" to "2", "three" to "3", "four" to "4",
        "five" to "5", "six" to "6", "seven" to "7", "eight" to "8", "nine" to "9",
        "ten" to "10", "eleven" to "11", "twelve" to "12", "thirteen" to "13",
        "fourteen" to "14", "fifteen" to "15", "sixteen" to "16", "seventeen" to "17",
        "eighteen" to "18", "nineteen" to "19", "twenty" to "20", "thirty" to "30",
        "forty" to "40", "fifty" to "50", "sixty" to "60", "seventy" to "70",
        "eighty" to "80", "ninety" to "90"
    )
    private val numberWordPattern = (numberWords.keys + listOf("hundred", "thousand", "million", "and"))
        .sortedByDescending(String::length)
        .joinToString("|")

    fun evaluateQuery(query: String): Result? {
        val original = query.trim()
        if (original.isEmpty()) return null

        if (original.contains('/') && !Regex("(?i)(?=.*\\d).*(?:/|÷)").containsMatchIn(original)) {
            return null
        }

        val explicitCalculation = Regex("(?i)^(?:(?:please|can you|could you)\\s+)*(?:calculate|compute|solve|evaluate)\\b")
            .containsMatchIn(original)
        val containsOperator = Regex("[+*/%×÷^()√]|(?<=\\d)\\s*[xX]\\s*(?=\\d)|(?i)\\b(plus|minus|times|multiplied by|divided by|percent(?:age)? of|square root of|squared|cubed|power of|add|subtract|multiply|divide)\\b")
            .containsMatchIn(original)
        val numericOverDivision = Regex("(?i)\\b\\d+(?:\\.\\d+)?\\s+over\\s+\\d+(?:\\.\\d+)?\\b")
            .containsMatchIn(original)
        val mathQuestion = Regex("(?i)^(?:what(?:\\s+is|['’]s)|how much is)\\s+.*(?:\\d|\\b(?:zero|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|sixteen|seventeen|eighteen|nineteen|twenty|thirty|forty|fifty|sixty|seventy|eighty|ninety)\\b).*$")
            .matches(original)
        if (!explicitCalculation && !containsOperator && !numericOverDivision && !mathQuestion) return null

        val expression = normalizeExpression(original)
        if (expression.length > MAX_EXPRESSION_LENGTH) return Result(true, null)
        if (!explicitCalculation && Regex("(?i)\\b[a-z]+\\b").findAll(expression)
            .any { !it.value.equals("sqrt", ignoreCase = true) }
        ) return null

        return try {
            val value = Parser(expression).parse()
            Result(true, value.takeIf { it.isFinite() && abs(it) <= MAX_MAGNITUDE })
        } catch (_: Exception) {
            Result(true, null)
        }
    }

    fun format(value: Double): String {
        if (!value.isFinite()) return ""
        return BigDecimal.valueOf(value)
            .setScale(8, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
    }

    private fun normalizeExpression(query: String): String {
        var expression = query.trim()
            .replace(Regex("(?i)^(?:(?:please|can you|could you)\\s+)*(?:calculate|compute|solve|evaluate)\\s+"), "")
            .replace(Regex("(?i)^(?:(?:please|can you|could you)\\s+)*(?:what(?:\\s+is|['’]s)?|how much is)\\s+"), "")
            .replace(Regex("(?i)^what(?:\\s+is|['’]s)\\s+"), "")
            .replace(Regex("(?i)^how much is\\s+"), "")
            .replace(Regex("(?i)^(?:the\\s+)?(?:result|answer)\\s+(?:of|for)\\s+"), "")
            .replace(Regex("(?i)^(?:(?:please|can you|could you)\\s+)*(?=(?:add|subtract|multiply|divide)\\s+)"), "")
            .replace(Regex("(?i)^subtract\\s+(.+?)\\s+from\\s+(.+)$")) { match ->
                "${match.groupValues[2]} - ${match.groupValues[1]}"
            }
            .replace(Regex("(?i)^multiply\\s+(.+?)\\s+(?:by|and)\\s+(.+)$")) { match ->
                "${match.groupValues[1]} * ${match.groupValues[2]}"
            }
            .replace(Regex("(?i)^divide\\s+(.+?)\\s+by\\s+(.+)$")) { match ->
                "${match.groupValues[1]} / ${match.groupValues[2]}"
            }
            .replace(Regex("(?i)^add\\s+(.+?)\\s+and\\s+(.+)$")) { match ->
                "${match.groupValues[1]} + ${match.groupValues[2]}"
            }
            .replace('×', '*')
            .replace('÷', '/')
            .replace('−', '-')
            .replace(Regex("√\\s*(\\([^()]*\\)|\\d+(?:\\.\\d+)?)")) { match -> "sqrt(${match.groupValues[1]})" }
            .replace(Regex("(?<=\\d)\\s*[xX]\\s*(?=\\d|\\()"), "*")

        expression = expression.replace(
            Regex("(?i)(\\d+(?:\\.\\d+)?)\\s+percent(?:age)?\\s+of\\s+(\\d+(?:\\.\\d+)?)")
        ) { match -> "(${match.groupValues[1]}/100)*${match.groupValues[2]}" }
        expression = expression.replace(
            Regex("(?i)(\\d+(?:\\.\\d+)?)%\\s*of\\s*(\\d+(?:\\.\\d+)?)")
        ) { match -> "(${match.groupValues[1]}/100)*${match.groupValues[2]}" }
        expression = expression
            .replace(Regex("(?i)\\b(multiplied by|times)\\b"), "*")
            .replace(Regex("(?i)\\b(divided by|over)\\b"), "/")
            .replace(Regex("(?i)\\b(plus|add)\\b"), "+")
            .replace(Regex("(?i)\\b(minus|subtract)\\b"), "-")
            .replace(Regex("(?i)\\b(modulo|mod)\\b"), "%")
            .replace(Regex("(?i)\\bto the power of\\b|\\bpower(?: of)?\\b"), "^")
            .replace(Regex("(?i)^(?:the\\s+)?square root of\\s*(.+)$"), "sqrt($1)")
            .replace(Regex("(?i)\\s+squared\\b"), "^2")
            .replace(Regex("(?i)\\s+cubed\\b"), "^3")
            .replace(Regex("(?i)\\b(?:$numberWordPattern)(?:[\\s-]+(?:and[\\s-]+)?(?:$numberWordPattern))*\\b")) { match ->
                parseNumberWords(match.value) ?: match.value
            }
            .replace(Regex("(?<=\\d),(?=\\d{3}(?:\\D|$))"), "")
            .replace(Regex("[?=]"), " ")
            .trim()

        return expression
    }

    private fun parseNumberWords(phrase: String): String? {
        var total = 0L
        var current = 0L
        val words = phrase.lowercase(Locale.ROOT).split(Regex("[\\s-]+")).filter { it != "and" }
        if (words.isEmpty()) return null
        var foundNumberWord = false
        for (word in words) {
            val value = numberWords[word]?.toLongOrNull()
            when {
                value != null -> {
                    current += value
                    foundNumberWord = true
                }
                word == "hundred" -> {
                    if (current == 0L) current = 1
                    current *= 100
                    foundNumberWord = true
                }
                word == "thousand" || word == "million" -> {
                    if (current == 0L) current = 1
                    total += current * if (word == "thousand") 1_000 else 1_000_000
                    current = 0
                    foundNumberWord = true
                }
                else -> return null
            }
        }
        if (!foundNumberWord) return null
        return (total + current).toString()
    }

    private class Parser(private val source: String) {
        private var position = 0
        private var operations = 0

        fun parse(): Double {
            val value = expression()
            whitespace()
            require(position == source.length)
            require(value.isFinite() && abs(value) <= MAX_MAGNITUDE)
            return value
        }

        private fun expression(): Double {
            var value = term()
            while (true) {
                whitespace()
                when (peek()) {
                    '+' -> { consume(); value += term(); countOperation() }
                    '-' -> { consume(); value -= term(); countOperation() }
                    else -> return checked(value)
                }
            }
        }

        private fun term(): Double {
            var value = unary()
            while (true) {
                whitespace()
                when (peek()) {
                    '*' -> { consume(); value *= unary(); countOperation() }
                    '/' -> {
                        consume()
                        val divisor = unary()
                        require(divisor != 0.0)
                        value /= divisor
                        countOperation()
                    }
                    '%' -> {
                        consume()
                        val divisor = unary()
                        require(divisor != 0.0)
                        value %= divisor
                        countOperation()
                    }
                    else -> return checked(value)
                }
            }
        }

        private fun unary(): Double {
            whitespace()
            return when (peek()) {
                '+' -> { consume(); unary() }
                '-' -> { consume(); -unary() }
                else -> power()
            }
        }

        private fun power(): Double {
            val base = primary()
            whitespace()
            if (peek() != '^') return base
            consume()
            val exponent = unary()
            require(abs(exponent) <= MAX_EXPONENT)
            countOperation()
            return checked(base.pow(exponent))
        }

        private fun primary(): Double {
            whitespace()
            if (source.regionMatches(position, "sqrt(", 0, 5, ignoreCase = true)) {
                position += 5
                val radicand = expression()
                whitespace()
                require(peek() == ')')
                consume()
                require(radicand >= 0.0)
                countOperation()
                return checked(sqrt(radicand))
            }
            if (peek() == '(') {
                consume()
                val value = expression()
                whitespace()
                require(peek() == ')')
                consume()
                return value
            }

            val start = position
            var decimalPointSeen = false
            var digitSeen = false
            while (position < source.length) {
                val character = source[position]
                when {
                    character.isDigit() -> { digitSeen = true; position++ }
                    character == '.' && !decimalPointSeen -> { decimalPointSeen = true; position++ }
                    else -> break
                }
            }
            require(digitSeen)
            return checked(source.substring(start, position).toDouble())
        }

        private fun checked(value: Double): Double {
            require(value.isFinite() && abs(value) <= MAX_MAGNITUDE)
            return value
        }

        private fun countOperation() {
            operations++
            require(operations <= MAX_OPERATIONS)
        }

        private fun whitespace() {
            while (position < source.length && source[position].isWhitespace()) position++
        }

        private fun peek(): Char? = source.getOrNull(position)

        private fun consume() {
            position++
            require(position <= source.length)
        }
    }

    private const val MAX_EXPRESSION_LENGTH = 256
    private const val MAX_OPERATIONS = 128
    private const val MAX_EXPONENT = 100.0
    private const val MAX_MAGNITUDE = 1.0e100
}