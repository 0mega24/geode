package dev.omega24.geode.ui.components

import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import kotlin.math.roundToInt

private const val THICK = 2
private const val LEAST_BAR = 40

/** How far something is, always with its number beside it. */
fun StyledComponents.bar(share: Float, number: String, color: Int = Theme.accent): Box {
    val words = row(number, isSmall = true)
    val gap = Space.NEAR * unit
    val high = THICK * unit
    return Box(LEAST_BAR * unit + gap + words.need) { room ->
        val right = words.lay(room)
        val wide = room - right.width - gap
        val y = (right.low - high + 1) / 2
        val marks = right.moved(room - right.width, 0).marks + track(wide, share, color).moved(0, y)
        FinishedLayout(marks, room, right.height, right.low)
    }
}

/** The same without a number, for a line that has it above. */
internal fun StyledComponents.thin(share: Float, color: Int) = Box { room ->
    track(room, share, color).let { FinishedLayout(listOf(it), room, it.height) }
}

private fun StyledComponents.track(wide: Int, share: Float, color: Int): Mark {
    val full = (wide * share.coerceIn(0f, 1f)).roundToInt()
    return Mark(Bar(wide, THICK * unit, full, Theme.meter, color), 0, 0, wide, THICK * unit)
}

/** What the page is about, and below that how far you are, with its [number]. */
fun StyledComponents.head(title: String, value: String, share: Float, number: String, color: Int = Theme.accent) =
    groups(ends(row(title), row(value)), bar(share, number, color))
