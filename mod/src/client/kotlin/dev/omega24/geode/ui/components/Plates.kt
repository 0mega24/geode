package dev.omega24.geode.ui.components

import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.RomanLevels
import dev.omega24.geode.hud.MenuTheme
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.frame
import dev.omega24.geode.hud.rarity
import dev.omega24.geode.hud.row
import net.minecraft.world.item.ItemStack

/** A card with anything on it, [around] which it is so high. All of it is one button, dark until the mouse comes when it [isDim]. */
fun StyledComponents.plate(
    inside: Box,
    state: MenuItemState? = null,
    press: Press = Press(),
    around: Int = Space.APART,
    isDim: Boolean = false,
): Box {
    val (side, top) = Space.APART * unit to around * unit
    return Box(inside.need + 2 * side, inside.least + 2 * side) { room ->
        val laid = inside.lay(room - 2 * side).moved(side, top)
        val height = (laid.low + top).whole()
        val frame = Frame(room, height, press) { width, high, isLit ->
            row(width, high, isLit, state)
            if (state == MenuItemState.LOCKED) spot(0, 0, width, high, Theme.shade)
        }
        val shade = Drawing { canvas ->
            if (!frame.isLit) canvas.spot(1, 1, room / unit - 2, height / unit - 2, Theme.shade)
        }
        val over = if (isDim) listOf(Mark(shade, 0, 0, room, height, unit.toFloat())) else emptyList()
        FinishedLayout(listOf(frame.mark) + laid.marks + over, room, height)
    }
}

/** The same without a card: you see that it is a button when the mouse is on it. */
fun StyledComponents.bare(inside: Box, press: Press) = Box(inside.need, inside.least) { room ->
    val laid = inside.lay(room)
    val edge = Space.NEAR
    val frame = Frame(room, laid.low.whole(), press) { width, high, isLit ->
        if (isLit) spot(-edge, -edge, width + 2 * edge, high + 2 * edge, Theme.selected)
    }
    FinishedLayout(listOf(frame.mark) + laid.marks, room, laid.low.whole())
}

/**
 * What a line of a list says: its [name], a [value] at the right, and how far it is ([share]) below that. A [note] is
 * what you read second; it goes when there is no room for all of it, or it [stands below][isBelow] the name. With that
 * all lines are as high as the two texts need.
 */
class LineText(
    val name: String,
    val value: String = "",
    val note: String = "",
    val isBelow: Boolean = false,
    val share: Float? = null,
)

/** One line of a list: a picture, if it has one, and its [text]. */
fun StyledComponents.line(
    stack: ItemStack?,
    text: LineText,
    state: MenuItemState? = null,
    press: Press = Press(),
): Box {
    val name = row(RomanLevels.inNumbers(text.name))
    val note = row(text.note, isSmall = true)
    val words = when {
        text.isBelow && text.note.isNotEmpty() -> rows(name, note)
        text.value.isNotEmpty() -> ends(name, row(text.value))
        text.note.isNotEmpty() -> ends(name, note).or(name)
        else -> name
    }
    val main = if (text.share == null) words else rows(words, thin(text.share, MenuTheme.color(state) ?: Theme.accent))
    val high = if (text.isBelow) (LayoutBuilder.LETTER + Space.NEAR) * unit + LayoutBuilder.LETTER * small else 0
    if (stack == null) return plate(main, state, press)
    return plate(pictured(tinted(stack, high), main), state, press, Space.NEAR)
}

/** A thing without a slot, in the middle of what is at least so [high]. */
fun StyledComponents.picture(stack: ItemStack, high: Int = 0): Box {
    val side = Picture.SIDE * unit
    val all = maxOf(side, high)
    return Box(side) {
        FinishedLayout(
            builder
                .picture(side) { stack }
                .lay(side)
                .moved(0, (all - side) / 2)
                .marks,
            side,
            all,
        )
    }
}

/** A thing so many [times] as large as in its slot. */
fun StyledComponents.large(stack: ItemStack, times: Int) = builder.picture(Picture.SIDE * unit * times) { stack }

/** The same with the colour of its rarity behind it, as in the inventory. */
private fun StyledComponents.tinted(stack: ItemStack, high: Int): Box {
    val picture = picture(stack, high)
    val rarity = Rarity.of(stack) ?: return picture
    val side = Picture.SIDE * unit
    val ground = Drawing { it.graphics.rarity(0, 0, Picture.SIDE, rarity) }
    return Box(side) {
        val laid = picture.lay(side)
        val mark = Mark(ground, 0, (laid.height - side) / 2, side, side, unit.toFloat())
        FinishedLayout(listOf(mark) + laid.marks, side, laid.height)
    }
}

/** A button that is a picture with its name below. */
fun StyledComponents.sign(stack: ItemStack, name: String, slot: Int? = null, click: (() -> Unit)? = null) =
    plate(
        centred(builder.picture(Picture.SIDE * unit) { stack }, row(RomanLevels.inNumbers(name), isSmall = true)),
        press = Press(slot = slot, click = click),
    )

/** Below each other, each in the middle. */
fun StyledComponents.centred(vararg all: Box) = Box(all.maxOf { it.need }) { room ->
    val middle = all.map { box -> Box { box.lay(room).run { moved((room - width) / 2, 0) } } }
    rows(middle).lay(room)
}

/** No wider than it asks for, in the middle: where the headline is longer, a grid would get gaps that differ. */
fun StyledComponents.middle(box: Box) = Box(box.need, box.least) { room ->
    box.lay(minOf(room, box.need)).run { moved((room - width) / 2 / unit * unit, 0) }
}

/** As large as the largest of them. It shows the one that is [chosen] now. */
fun StyledComponents.oneOf(all: List<Box>, chosen: () -> Int) = Box(all.maxOf { it.need }) { room ->
    val laid = all.map { it.seen().lay(room) }
    val high = laid.maxOf { it.low }
    val shown = Drawing { canvas -> laid[chosen()].marks.forEach(canvas::draw) }
    FinishedLayout(listOf(Mark(shown, 0, 0, room, high)), room, high)
}

/** The [shown] one of [all] in the room that the widest needs, so nothing moves when another one takes its place. */
fun steady(all: List<Box>, shown: Int) = Box(all.maxOf { it.need }, all.maxOf { it.least }) { all[shown].lay(it) }

/** All about one thing, for the side of a page. */
fun StyledComponents.details(stack: ItemStack, title: String, lines: List<String>): Box {
    val head = pictured(builder.picture(Picture.SIDE * unit) { stack }, text(RomanLevels.inNumbers(title)))
    return groups(head, builder.stack(lines.map { text(RomanLevels.inNumbers(it), isSmall = true) }))
}

/** [rest] at the right in its own width, or in all that a [head] so [wide] leaves. The head has what is left. */
fun StyledComponents.headed(head: Box, rest: Box, wide: Int? = null) =
    ends(head, Box(rest.need) { room -> rest.lay(if (wide == null) rest.need else room - wide * unit) })
