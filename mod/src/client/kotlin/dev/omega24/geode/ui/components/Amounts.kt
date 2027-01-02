package dev.omega24.geode.ui.components

import dev.omega24.geode.core.grouped
import dev.omega24.geode.game.short

/** A short number, such as `2.4M`. Under the mouse it says the whole one and of what: `2,412,345 Mithril Powder`. */
fun StyledComponents.amount(count: Long, name: String, color: String = "") =
    told(row(color + short(count.toDouble())), exact(count, name))

fun exact(count: Long, name: String) = "${grouped(count)} $name"

/** The same for what you have of what you want. */
fun exact(have: Long, wanted: Long, name: String) = "${grouped(have)} of ${exact(wanted, name)}"

/** [inside] says [words] when the mouse is on it, and stays as high as it is. A click goes to what is below. */
fun StyledComponents.told(inside: Box, words: String) = Box(inside.need, inside.least) { room ->
    val laid = inside.lay(room)
    val frame = Frame(laid.width, laid.bottom, Press(wordTip(words))) { _, _, _ -> }
    FinishedLayout(laid.marks + frame.mark, laid.width, laid.height, laid.low, laid.rows)
}

/** A number of a drawing, in pixels of the game, and the [words] for it. */
class NumberAt(val x: Int, val y: Int, val wide: Int, val high: Int, val words: String)

/** The same for a drawing with many [numbers], which stand where its width puts them. */
fun StyledComponents.told(
    inside: Box,
    numbers: (wide: Int) -> List<NumberAt>,
) = Box(inside.need, inside.least) { room ->
    val laid = inside.lay(room)
    val frames = numbers(room / unit).map { one ->
        val frame = Frame(one.wide * unit, one.high * unit, Press(wordTip(one.words))) { _, _, _ -> }
        frame.mark.moved(one.x * unit, one.y * unit)
    }
    FinishedLayout(laid.marks + frames, laid.width, laid.height, laid.low, laid.rows)
}
