package dev.omega24.geode.ui.components

import dev.omega24.geode.hud.Canvas
import net.minecraft.network.chat.Component

/** A drawing in its place, in pixels of the screen. One pixel of its own has [scale] of them. */
class Mark(val what: Drawing, val x: Int, val y: Int, val width: Int, val height: Int, val scale: Float = 1f) {
    val bottom get() = y + height

    fun moved(x: Int, y: Int) = Mark(what, this.x + x, this.y + y, width, height, scale)
}

/** Where a row starts, and what it [says] to all that reads texts: null for nothing, [GAP] between two groups. */
class LayoutRow(val top: Int, val says: Component?) {
    val isGap get() = says === GAP

    companion object {
        val GAP: Component = Component.empty()
    }
}

/** Marks in their places. The next thing below starts at [height]; what you see of this one ends at [low]. */
class FinishedLayout(
    val marks: List<Mark>,
    val width: Int,
    val height: Int,
    val low: Int = height,
    val rows: List<LayoutRow> = listOf(LayoutRow(0, null)),
) {
    /** Where all of it ends, with what letters have below their line. */
    val bottom get() = marks.maxOfOrNull { it.bottom } ?: 0

    fun moved(x: Int, y: Int) =
        FinishedLayout(
            marks.map { it.moved(x, y) },
            width + x,
            height + y,
            low + y,
            rows.map { LayoutRow(it.top + y, it.says) },
        )

    /** The first row says all of it. */
    fun saying(text: Component?) =
        FinishedLayout(
            marks,
            width,
            height,
            low,
            rows.mapIndexed { i, row -> LayoutRow(row.top, text.takeIf { i == 0 }) },
        )

    companion object {
        val NOTHING = FinishedLayout(emptyList(), 0, 0, 0, emptyList())
    }
}

/**
 * What can stand on a card. [need] is how much width it asks for, and with less than [least] it says less than it
 * should; it is laid out into the width that there is.
 */
class Box(val need: Int = 0, val least: Int = need, private val other: Box? = null, val lay: (Int) -> FinishedLayout) {
    /** The same, which takes what width there is. */
    val modest get() = Box(0, lay = lay)

    fun saying(text: Component?) = Box(need, least) { lay(it).saying(text) }

    /** With [left] pixels free before it. */
    fun indented(left: Int) = Box(need + left, least + left) { lay(it - left).moved(left, 0) }

    /** The [other] one where there is no room for this. */
    fun or(other: Box) = Box(need, other.least, other) { room -> if (need <= room) lay(room) else other.lay(room) }

    /** What it is in this [room]: this one or the other one. */
    fun within(room: Int): Box = if (need <= room || other == null) this else other.within(room)
}

fun Canvas.draw(mark: Mark) = at(mark.x.toFloat(), mark.y.toFloat(), mark.scale) { mark.what.draw(this) }
