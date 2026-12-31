package dev.omega24.geode.core

/** The words without the `§` codes of their colours. */
val String.plain: String get() = replace(CODE, "")

/** A gem without the sign in front: items have it, the lines of the sacks do not. Colours and other signs stay. */
val String.withoutSign: String get() = replace(SIGN, "")

private val CODE = Regex("§.")
private val SIGN = Regex("(?<=^(?:§.){0,4})[\\uE000-\\uF8FF] (?=.+ Gemstone$)")
