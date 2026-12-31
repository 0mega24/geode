package dev.omega24.geode.core

/** The words without the `§` codes of their colours. */
val String.plain: String get() = replace(CODE, "")

private val CODE = Regex("§.")
