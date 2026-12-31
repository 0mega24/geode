package dev.omega24.geode.module.tooltips

import dev.omega24.geode.data.HypixelValues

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

private val COST by HypixelValues.pattern("tooltips.cost")

/** Such as `Mana Cost: 45`. */
fun isCost(line: String) = COST.matches(plain(line))

/** In lists of what stands together: a new one begins where [isNew] says so of an item and the one above it. */
fun <T> List<T>.runs(isNew: (T, T) -> Boolean) = fold(emptyList<List<T>>()) { all, item ->
    val last = all.lastOrNull()
    if (last == null || isNew(last.last(), item)) all + listOf(listOf(item)) else all.dropLast(1) + listOf(last + item)
}
