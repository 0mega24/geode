package dev.omega24.geode.ui.components

import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.light
import net.minecraft.world.item.ItemStack
import kotlin.math.abs

/** A thing on a [chart], with its middle at [x] and [y]. Dots lead to it [from] another one. */
class Spot(
    val x: Int,
    val y: Int,
    val stack: ItemStack,
    val name: String,
    val from: Spot?,
    val isChosen: Boolean,
    val click: () -> Unit,
)

/** How wide a name on a chart may be that is as wide as it asks for, and how high a thing with its name is. */
private const val NAME = 66
private const val PLACE = 27

/** Where the name starts, in the place of its thing. */
private const val BELOW = 1 + Picture.SIDE + Space.NEAR

/**
 * Things where they lie, on a chart of [width] that ends below the lowest name. It gets wider when their names need that;
 * with less than [Box.least] a name is cut or lies under the box of another.
 */
fun StyledComponents.chart(width: Int, all: List<Spot>): Box {
    val names = all.map { builder.width(Theme.paint(it.name)) * small }
    val low = (all.maxOf { it.y } - PLACE / 2) * unit + placeHigh
    val need = maxOf(width * unit, width * names.max() / NAME)
    return Box(need, least(width, all, names)) { room ->
        fun x(spot: Spot) = room * spot.x / width / unit
        val wide = room * NAME / width / unit
        val dots = all
            .flatMap { spot ->
                spot.from?.let { between(x(it), it.y, x(spot), spot.y) }.orEmpty()
            }.filter { (x, y) -> all.none { abs(x - x(it)) <= wide / 2 && abs(y - it.y) <= PLACE / 2 } }
        val shape =
            Shape(room / unit, low / unit, dots.size).apply { for ((x, y) in dots) fill(x, y, 1, 1, Theme.quiet) }
        val lines = Mark({ shape.draw(it.graphics) }, 0, 0, room, low, unit.toFloat())
        val marks = all.map { place(it, wide).moved((x(it) - wide / 2) * unit, (it.y - PLACE / 2) * unit) }
        FinishedLayout(listOf(lines) + marks, room, low)
    }
}

/** Without any room between two things it is more than any window has. */
private fun least(width: Int, all: List<Spot>, names: List<Int>) = all.indices.maxOf { i ->
    val spot = all[i]
    val inside = names[i] * width / maxOf(1, 2 * minOf(spot.x, width - spot.x))
    // Those in the same row, whose box or name could reach this one.
    val beside = all.indices.filter { it != i && abs(all[it].y - spot.y) < PLACE }.maxOfOrNull {
        val far = abs(all[it].x - spot.x)
        maxOf(names[i] * width / maxOf(1, 2 * far - NAME), (names[i] + names[it]) * width / maxOf(1, 2 * far))
    }
    maxOf(inside, beside ?: 0)
}

private fun between(fromX: Int, fromY: Int, toX: Int, toY: Int): List<Pair<Int, Int>> {
    val steps = maxOf(abs(toX - fromX), abs(toY - fromY)) / Space.APART
    return (1 until steps).map { fromX + (toX - fromX) * it / steps to fromY + (toY - fromY) * it / steps }
}

/** From the top of a thing to the end of its name. */
private val StyledComponents.placeHigh get() = BELOW * unit + LayoutBuilder.LETTER * small

/** Without a card, so that all of the chart is one picture. */
private fun StyledComponents.place(spot: Spot, wide: Int): Mark {
    val picture = ItemPicture()
    return Frame(wide * unit, placeHigh, Press(click = spot.click)) { width, _, isLit ->
        val x = (width - Picture.SIDE) / 2
        if (isLit) light(x, 1)
        picture.draw(graphics, spot.stack, x, 1)
        val color = if (spot.isChosen) {
            Theme.accent
        } else if (isLit) {
            Theme.text
        } else {
            Theme.quiet
        }
        val scale = small / unit.toFloat()
        val left = (width - font.width(spot.name) * scale) / 2
        at(left, BELOW.toFloat(), scale) { text(spot.name, 0, 0, color) }
    }.mark
}
