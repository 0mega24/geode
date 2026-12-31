package dev.omega24.geode.ui.components

import dev.omega24.geode.hud.Space

/** A hole in a plate that is as high as so many [lines] of a list beside it. */
fun StyledComponents.window(wide: Int, lines: Int, window: Window): Box {
    val (width, height) = wide * unit to high(lines)
    return Box(width) { FinishedLayout(listOf(Mark(window, 0, 0, width, height, unit.toFloat())), width, height) }
}

/** A hole of its own size, [wide] and [high] with its edge. */
fun StyledComponents.hole(wide: Int, high: Int, window: Window) = Box(wide * unit) {
    val mark = Mark(window, unit, unit, (wide - 2) * unit, (high - 2) * unit, unit.toFloat())
    FinishedLayout(listOf(mark), wide * unit, high * unit)
}

/** Inside a plate that is as high as so many [lines] of a list. */
private fun StyledComponents.high(lines: Int) =
    (lines * (Picture.SIDE + 3 * Space.NEAR) - Space.NEAR - 2 * Space.APART) * unit

/** Rows with the same gap between them, from the top to the bottom of a [window]. They are small without room. */
fun StyledComponents.spread(lines: Int, rows: (isSmall: Boolean) -> List<Box>): Box {
    val normal = rows(false)
    val little = spread(rows(true), small, high(lines))
    val isTight = normal.size * (LayoutBuilder.LETTER + Space.NEAR) - Space.NEAR > high(lines) / unit
    return if (isTight) little else spread(normal, unit, high(lines)).or(little)
}

private fun StyledComponents.spread(all: List<Box>, size: Int, high: Int): Box {
    val need = all.maxOfOrNull { it.need } ?: 0
    return Box(need) { room ->
        val letter = LayoutBuilder.LETTER * size
        val step = maxOf((high - letter) / maxOf(1, all.size - 1), letter + Space.NEAR * unit)
        val spare = maxOf(0, high - letter - step * (all.size - 1))
        val laid = all.mapIndexed { i, box -> box.lay(room).moved(0, i * step + minOf(i, spare)) }
        FinishedLayout(laid.flatMap { it.marks }, room, maxOf(high, laid.maxOfOrNull { it.bottom } ?: 0))
    }
}
