package dev.omega24.geode.game

import java.math.BigDecimal

/** A line such as `Health: +431 (+40) (+16)`. [parts] are the brackets, by the letter of their colour. */
class Stat(val name: String, val value: BigDecimal, val unit: String, val parts: List<Pair<Char, BigDecimal>>) {
    companion object {
        private val CODES = Regex("§.")
        private val LINE = Regex("""^([A-Z][A-Za-z ]+): ([+-][\d,]+(?:\.\d+)?)(%?)((?: \([+-][\d,.]+%?\))*)\s*$""")
        private val PART = Regex("""§([0-9a-f])(?:§[k-or])*\(([+-][\d,]+(?:\.\d+)?)%?\)""")

        // Its colour and the space before it can come in any order.
        private val BRACKETS = Regex("""(?:§.|\s)*\([+-][\d,.]+%?\)""")

        /** The line without its brackets; any other line stays as it is. */
        fun short(coded: String) = if (isStat(coded.replace(CODES, ""))) coded.replace(BRACKETS, "") else coded

        fun isStat(plain: String) = LINE.matches(plain)

        fun read(coded: String): Stat? {
            val (name, value, unit) = LINE.find(coded.replace(CODES, ""))?.destructured ?: return null
            val parts = PART.findAll(coded).map { it.groupValues[1][0] to number(it.groupValues[2]) }
            return Stat(name, number(value), unit, parts.toList())
        }

        fun number(text: String) = BigDecimal(text.replace(",", ""))
    }
}
