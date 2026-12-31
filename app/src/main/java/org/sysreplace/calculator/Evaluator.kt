package org.sysreplace.calculator

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * Recursive-descent evaluator for + − × ÷ ^ %, parentheses, unary minus and √.
 * Uses BigDecimal so 0.1 + 0.2 = 0.3.
 */
object Evaluator {
    private val MC = MathContext(20, RoundingMode.HALF_EVEN)

    fun eval(expr: String): BigDecimal = Parser(expr.replace(" ", "")).run {
        val v = expression()
        if (pos < s.length) throw IllegalArgumentException("Unexpected '${s[pos]}'")
        v
    }

    fun format(v: BigDecimal): String {
        val r = v.round(MathContext(12, RoundingMode.HALF_EVEN)).stripTrailingZeros()
        return if (r.abs() >= BigDecimal("1e12") || (r.signum() != 0 && r.abs() < BigDecimal("1e-9"))) {
            // Exact and language-independent ("1.234568E+15"), and the parser reads it back, so the result can be used again.
            r.round(MathContext(7, RoundingMode.HALF_EVEN)).stripTrailingZeros().toString()
        } else r.toPlainString()
    }

    private class Parser(val s: String) {
        var pos = 0
        private fun peek() = if (pos < s.length) s[pos] else '\u0000'
        private fun eat(c: Char) = if (peek() == c) { pos++; true } else false

        fun expression(): BigDecimal {
            var v = term()
            while (true) v = when {
                eat('+') -> v.add(term(), MC)
                eat('−') || eat('-') -> v.subtract(term(), MC)
                else -> return v
            }
        }

        private fun term(): BigDecimal {
            var v = power()
            while (true) v = when {
                eat('×') || eat('*') -> v.multiply(power(), MC)
                eat('÷') || eat('/') -> {
                    val d = power()
                    if (d.signum() == 0) throw ArithmeticException("Can't divide by zero")
                    v.divide(d, MC)
                }
                else -> return v
            }
        }

        private fun power(): BigDecimal {
            val base = unary()
            if (eat('^')) {
                val e = power()
                return if (e.stripTrailingZeros().scale() <= 0 && e.abs() < BigDecimal(1000)) {
                    val n = e.toInt()
                    if (n >= 0) base.pow(n, MC) else BigDecimal.ONE.divide(base.pow(-n, MC), MC)
                } else BigDecimal(Math.pow(base.toDouble(), e.toDouble()), MC)
            }
            return base
        }

        private fun unary(): BigDecimal = when {
            eat('−') || eat('-') -> unary().negate()
            eat('+') -> unary()
            eat('√') -> {
                val v = unary()
                if (v.signum() < 0) throw ArithmeticException("Invalid input")
                BigDecimal(Math.sqrt(v.toDouble()), MC)
            }
            else -> postfix(primary())
        }

        private fun postfix(v0: BigDecimal): BigDecimal {
            var v = v0
            while (eat('%')) v = v.divide(BigDecimal(100), MC)
            return v
        }

        private fun primary(): BigDecimal {
            if (eat('(')) {
                val v = expression()
                eat(')') // tolerate a missing closing bracket
                return v
            }
            val start = pos
            while (peek().isDigit() || peek() == '.') pos++
            if (start == pos) throw IllegalArgumentException("Number expected")
            // A big or tiny result shown as "1.5E+12" can be calculated with again.
            if (peek() == 'E' && pos + 1 < s.length && (s[pos + 1] == '+' || s[pos + 1] == '-' || s[pos + 1].isDigit())) {
                pos++
                if (peek() == '+' || peek() == '-') pos++
                while (peek().isDigit()) pos++
            }
            return BigDecimal(s.substring(start, pos))
        }
    }
}
