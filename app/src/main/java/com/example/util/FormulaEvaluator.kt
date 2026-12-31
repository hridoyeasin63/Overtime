package com.example.util

import java.util.Locale
import kotlin.math.abs

data class FormulaEvaluationResult(
    val isValid: Boolean,
    val rate: Double = 0.0,
    val errorMessage: String? = null
)

object FormulaEvaluator {

    const val BASIC_SALARY_OFFSET = 3230.0
    const val BASIC_SALARY_DIVISOR = 1.5

    fun calculateBasicFromSalary(salary: Double): Double {
        if (salary.isNaN() || salary.isInfinite()) return 0.0
        val raw = (salary - BASIC_SALARY_OFFSET) / BASIC_SALARY_DIVISOR
        if (raw <= 0.0 || raw.isNaN() || raw.isInfinite()) return 0.0
        return kotlin.math.round(raw * 100.0) / 100.0
    }

    fun evaluateOtRate(formula: String, salary: Double, basic: Double = 0.0): Double {
        val result = evaluateWithStatus(formula, salary, basic)
        return if (result.isValid) result.rate else 0.0
    }

    fun evaluateWithStatus(formula: String, salary: Double, basic: Double = 0.0): FormulaEvaluationResult {
        val normalized = normalizeFormula(formula)
        if (normalized.isBlank()) {
            return FormulaEvaluationResult(
                isValid = false,
                rate = 0.0,
                errorMessage = "সূত্র খালি রাখা যাবে না"
            )
        }

        return try {
            val tokens = tokenize(normalized, salary, basic)
            if (tokens.isEmpty()) {
                return FormulaEvaluationResult(
                    isValid = false,
                    rate = 0.0,
                    errorMessage = "সঠিক সূত্র লিখুন"
                )
            }
            val parser = Parser(tokens)
            val rawValue = parser.parseExpression()
            if (parser.hasMore()) {
                return FormulaEvaluationResult(
                    isValid = false,
                    rate = 0.0,
                    errorMessage = "সূত্রে অপ্রত্যাশিত চিহ্ন রয়েছে"
                )
            }
            val clamped = if (rawValue.isNaN() || rawValue.isInfinite() || rawValue < 0.0) {
                0.0
            } else {
                rawValue
            }
            val rounded = try {
                String.format(Locale.US, "%.2f", clamped).toDouble()
            } catch (e: Exception) {
                clamped
            }
            FormulaEvaluationResult(isValid = true, rate = rounded)
        } catch (e: IllegalArgumentException) {
            FormulaEvaluationResult(
                isValid = false,
                rate = 0.0,
                errorMessage = e.message ?: "সঠিক সূত্র লিখুন"
            )
        }
    }

    private fun normalizeFormula(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '০'..'৯' -> sb.append(('0'.code + (ch.code - '০'.code)).toChar())
                '×' -> sb.append('*')
                '÷' -> sb.append('/')
                '−' -> sb.append('-')
                else -> sb.append(ch)
            }
        }
        return sb.toString().trim()
    }

    private sealed interface Token {
        data class Number(val value: Double) : Token
        data class Op(val symbol: Char) : Token
        data object LParen : Token
        data object RParen : Token
    }

    private fun tokenize(expr: String, salary: Double, basic: Double): List<Token> {
        val tokens = mutableListOf<Token>()
        var i = 0
        while (i < expr.length) {
            val ch = expr[i]
            when {
                ch.isWhitespace() -> i++
                ch == '(' -> {
                    tokens.add(Token.LParen)
                    i++
                }
                ch == ')' -> {
                    tokens.add(Token.RParen)
                    i++
                }
                ch == '+' || ch == '-' || ch == '*' || ch == '/' -> {
                    tokens.add(Token.Op(ch))
                    i++
                }
                ch.isDigit() || ch == '.' -> {
                    val start = i
                    var dotCount = 0
                    while (i < expr.length && (expr[i].isDigit() || expr[i] == '.')) {
                        if (expr[i] == '.') dotCount++
                        i++
                    }
                    if (dotCount > 1) {
                        throw IllegalArgumentException("ভুল দশমিক সংখ্যা")
                    }
                    val numStr = expr.substring(start, i)
                    val value = numStr.toDoubleOrNull()
                        ?: throw IllegalArgumentException("ভুল সংখ্যা: $numStr")
                    tokens.add(Token.Number(value))
                }
                ch.isLetter() -> {
                    val start = i
                    while (i < expr.length && (
                            expr[i].isLetter() ||
                                expr[i] == '_' ||
                                expr[i].category == CharCategory.NON_SPACING_MARK ||
                                expr[i].category == CharCategory.COMBINING_SPACING_MARK
                            )
                    ) {
                        i++
                    }
                    val word = expr.substring(start, i)
                    when (word.lowercase(Locale.US)) {
                        "basic", "b", "বেসিক" -> tokens.add(Token.Number(basic))
                        "salary", "s", "সেলারি", "বেতন" -> tokens.add(Token.Number(salary))
                        else -> throw IllegalArgumentException("অজানা শব্দ: $word (Basic বা Salary ব্যবহার করুন)")
                    }
                }
                else -> throw IllegalArgumentException("ভুল চিহ্ন: $ch")
            }
        }
        return tokens
    }

    private class Parser(private val tokens: List<Token>) {
        private var pos = 0

        fun hasMore(): Boolean = pos < tokens.size

        fun parseExpression(): Double {
            var result = parseTerm()
            while (pos < tokens.size) {
                val tok = tokens[pos]
                if (tok is Token.Op && (tok.symbol == '+' || tok.symbol == '-')) {
                    pos++
                    val rhs = parseTerm()
                    result = if (tok.symbol == '+') result + rhs else result - rhs
                } else {
                    break
                }
            }
            return result
        }

        private fun parseTerm(): Double {
            var result = parseFactor()
            while (pos < tokens.size) {
                val tok = tokens[pos]
                if (tok is Token.Op && (tok.symbol == '*' || tok.symbol == '/')) {
                    pos++
                    val rhs = parseFactor()
                    result = if (tok.symbol == '*') {
                        result * rhs
                    } else {
                        if (abs(rhs) < 1e-12) 0.0 else result / rhs
                    }
                } else {
                    break
                }
            }
            return result
        }

        private fun parseFactor(): Double {
            if (pos >= tokens.size) {
                throw IllegalArgumentException("সূত্র অসম্পূর্ণ")
            }
            val tok = tokens[pos]
            if (tok is Token.Op && (tok.symbol == '+' || tok.symbol == '-')) {
                pos++
                val value = parseFactor()
                return if (tok.symbol == '-') -value else value
            }
            return parsePrimary()
        }

        private fun parsePrimary(): Double {
            if (pos >= tokens.size) {
                throw IllegalArgumentException("সূত্র অসম্পূর্ণ")
            }
            return when (val tok = tokens[pos]) {
                is Token.Number -> {
                    pos++
                    tok.value
                }
                is Token.LParen -> {
                    pos++
                    val value = parseExpression()
                    if (pos >= tokens.size || tokens[pos] !is Token.RParen) {
                        throw IllegalArgumentException("বন্ধনী ')' মেলেনি")
                    }
                    pos++
                    value
                }
                else -> throw IllegalArgumentException("ভুল বিন্যাস")
            }
        }
    }
}
