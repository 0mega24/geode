package dev.omega24.geode.core

/** Reads `1,234.5`, `25k` or `1.2M` as Hypixel writes them; null for any other text. */
fun readNumber(text: String): Double? {
    val size = SIZES[text.lastOrNull()?.lowercaseChar()] ?: return text.replace(",", "").toDoubleOrNull()
    return readNumber(text.dropLast(1))?.times(size)
}

/** Reads a count in full, such as `1,234`; null for any other text. */
fun readCount(text: String): Long? = text.replace(",", "").toLongOrNull()

/** `1,234`, whatever the language of the PC. By hand, as a format takes ten times as long and runs in each tick. */
fun grouped(count: Number): String {
    val digits = count.toLong().toString()
    val first = if (digits[0] == '-') 1 else 0
    if (digits.length - first <= GROUP) return digits
    return buildString(digits.length + digits.length / GROUP) {
        digits.forEachIndexed { i, digit ->
            if (i > first && (digits.length - i) % GROUP == 0) append(',')
            append(digit)
        }
    }
}

private const val GROUP = 3

private val SIZES = mapOf('k' to 1e3, 'm' to 1e6, 'b' to 1e9)
