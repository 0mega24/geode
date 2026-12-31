package dev.omega24.geode.core

import java.util.Locale

/** Reads `1,234.5`, `25k` or `1.2M` as Hypixel writes them; null for any other text. */
fun readNumber(text: String): Double? {
    val size = SIZES[text.lastOrNull()?.lowercaseChar()] ?: return text.replace(",", "").toDoubleOrNull()
    return readNumber(text.dropLast(1))?.times(size)
}

/** Reads a count in full, such as `1,234`; null for any other text. */
fun readCount(text: String): Long? = text.replace(",", "").toLongOrNull()

/** `1,234`, whatever the language of the PC. */
fun grouped(count: Number): String = "%,d".format(Locale.ROOT, count.toLong())

private val SIZES = mapOf('k' to 1e3, 'm' to 1e6, 'b' to 1e9)
