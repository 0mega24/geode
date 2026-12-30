package dev.omega24.geode.module.tooltips

private val CODE = Regex("§.")

/** A colour, also one of any number as [Paint.code] writes it. */
private val COLOR = Regex("§x(?:§.){6}|§.")

/** The game gives lore a colour of its own, which stands before that of Hypixel and colours nothing. */
private val UNUSED = Regex("§[0-9a-fr](?=(?:§.)*§[0-9a-fr])")

/** The words without their `§` codes. */
fun plain(coded: String) = coded.replace(CODE, "")

fun clean(coded: String) = coded.replace(UNUSED, "")

/** The colour of the last word, as a code: the first can be a sign. */
fun lastColor(coded: String) = COLOR
    .findAll(coded)
    .lastOrNull()
    ?.value
    .orEmpty()
