package dev.omega24.geode.module.storage

import kotlin.math.pow

/**
 * Works out what you type, such as `3*160+1.2k`. The letters behind numbers are those of Skyblocker's calculator
 * (LGPL-3.0): k, m, b, t, s for a stack of 64 and e for 160.
 */
object Sums {
    /** Null when it is not a sum; a number alone is none, because then you search for it. */
    fun of(text: String): Double? {
        val sum = Reader(text.lowercase().replace(",", "").replace(" ", ""))
        val value = sum.plus() ?: return null
        return value.takeIf { sum.isDone && sum.steps > 0 && it.isFinite() }
    }

    private class Reader(private val text: String) {
        private var at = 0
        var steps = 0
            private set
        val isDone get() = at == text.length

        private fun take(signs: String): Char? {
            val sign = text.getOrNull(at)?.takeIf { it in signs } ?: return null
            at++
            return sign
        }

        fun plus(): Double? {
            var left = times() ?: return null
            while (true) {
                val sign = take("+-") ?: return left
                val right = times() ?: return null
                steps++
                left = if (sign == '+') left + right else left - right
            }
        }

        private fun times(): Double? {
            var left = power() ?: return null
            while (true) {
                val sign = take("*x/%") ?: return left
                val right = power() ?: return null
                steps++
                left = when (sign) {
                    '/' -> left / right
                    '%' -> left % right
                    else -> left * right
                }
            }
        }

        private fun power(): Double? {
            val left = number() ?: return null
            if (take("^") == null) return left
            steps++
            return left.pow(power() ?: return null)
        }

        private fun number(): Double? {
            if (take("-") != null) return number()?.let { -it }
            if (take("(") != null) return plus()?.takeIf { take(")") != null }
            val start = at
            while (text.getOrNull(at)?.let { it.isDigit() || it == '.' } == true) at++
            var value = text.substring(start, at).toDoubleOrNull() ?: return null
            while (true) {
                val sign = take(SIZES.keys.joinToString("")) ?: return value
                steps++
                value *= SIZES.getValue(sign)
            }
        }
    }

    private val SIZES = mapOf('k' to 1e3, 'm' to 1e6, 'b' to 1e9, 't' to 1e12, 's' to 64.0, 'e' to 160.0)
}
