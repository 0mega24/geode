package dev.omega24.geode.ui.components

import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.MenuTheme
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.cell
import dev.omega24.geode.hud.frame
import dev.omega24.geode.hud.light
import dev.omega24.geode.hud.rarity
import net.minecraft.world.item.ItemStack

private const val DOT = 3

/** A thing in its slot. The frame has the colour of its [state], the ground that of its [rarity]; pinned has a dot. */
fun StyledComponents.slot(
    stack: ItemStack,
    state: MenuItemState? = null,
    rarity: Rarity? = Rarity.of(stack),
    isPinned: Boolean = false,
    press: Press = Press(itemTip(stack)),
): Box {
    val picture = ItemPicture()
    val count = if (stack.count > 1) "${stack.count}" else ""
    val edge = MenuTheme.color(state.takeIf { it != MenuItemState.NEW })
    val art: Canvas.(Int, Int, Boolean) -> Unit = { side, _, isLit ->
        cell(0, 0)
        if (rarity != null) graphics.rarity(0, 0, side, rarity)
        if (edge != null) graphics.frame(0, 0, side, edge, MenuTheme.BREATH)
        if (isLit) light(0, 0)
        picture.draw(graphics, stack, 0, 0)
        if (count.isNotEmpty()) textRight(count, side + 1, side - LayoutBuilder.LOW)
        if (state == MenuItemState.LOCKED) spot(0, 0, side, side, Theme.hide)
        if (state == MenuItemState.NEW) fill(side - DOT, 0, DOT, DOT, Theme.aqua)
        if (isPinned) fill(0, 0, DOT, DOT, Theme.title)
    }
    val side = Picture.SIDE * unit
    val mark = Frame(side, side, Press(press.tip.takeIf { !stack.isEmpty }, press.slot, click = press.click), art).mark
    return Box(side) { FinishedLayout(listOf(mark), side, side) }
}

/** The [slot] with [words] in its corner, inside of its frame; small where they have no room. */
fun StyledComponents.counted(slot: Box, words: String): Box {
    val side = Picture.SIDE * unit
    val ink = Ink(Theme.paint(words))
    val size = if (builder.width(ink) <= Picture.SIDE) unit else small
    val x = side - builder.width(ink) * size
    val y = side - unit - LayoutBuilder.LOW * size
    val art = Drawing { canvas -> canvas.at(x.toFloat(), y.toFloat(), size.toFloat()) { canvas.text(ink.text, 0, 0) } }
    return Box(side) { FinishedLayout(slot.lay(side).marks + Mark(art, 0, 0, side, side), side, side) }
}

/** A [slot] of the open menu, in which the game [draws] what is in it now. */
fun StyledComponents.slot(slot: Int, draws: Drawing): Box {
    val side = Picture.SIDE * unit
    val frame = Frame(side, side, Press(slot = slot)) { _, _, isLit ->
        cell(0, 0)
        if (isLit) light(0, 0)
        draws.draw(this)
    }
    return Box(side) { FinishedLayout(listOf(frame.mark), side, side) }
}

/** Where a slot could be. */
fun StyledComponents.gap() = (Picture.SIDE * unit).let { side -> Box(side) { FinishedLayout(emptyList(), side, side) } }

/** Slots in rows of [wide], as in a chest. */
fun StyledComponents.slots(
    all: List<Box>,
    wide: Int,
) = rows(all.chunked(wide).map { builder.row(it, Space.NEAR * unit) })

/** [all] as wide as the widest of them, and not less than [least] pixels of the game: a column in rows of their own. */
fun StyledComponents.even(least: Int, all: List<Box>): List<Box> {
    val wide = maxOf(least * unit, all.maxOfOrNull { it.need } ?: 0).whole()
    return all.map { box -> Box(wide) { box.lay(box.need).run { FinishedLayout(marks, wide, height, low, rows) } } }
}

/** [box] in the width that [like] asks for. */
fun StyledComponents.asWide(box: Box, like: Box) = like.need.whole().let { wide -> Box(wide) { box.lay(wide) } }

/** A [box] with its corner at [x] and [y], [wide]; all in pixels of the game. */
class Placed(val x: Int, val y: Int, val wide: Int, val box: Box)

/** Each in its own place, as the slots of the game have them. */
fun StyledComponents.placed(wide: Int, all: List<Placed>) = Box(wide * unit) {
    val laid = all.map { one -> one.box.lay(one.wide * unit).moved(one.x * unit, one.y * unit) }
    FinishedLayout(laid.flatMap { one -> one.marks }, wide * unit, laid.maxOf { one -> one.low })
}
