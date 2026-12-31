package dev.omega24.geode.ui.components

import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.row
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack

private const val HIGH = 16
private const val PICTURE = 12

/** One of many in a list, and the room above and below that list. */
private const val LOW = 8
private const val AROUND = 3

/** Something with a name that leads somewhere, where there is little room. */
class Tag(val stack: ItemStack, val name: String, val isChosen: Boolean = false, val click: () -> Unit)

/** The game says [words] at the mouse. */
fun wordTip(words: String) = Tip { graphics, x, y ->
    graphics.setTooltipForNextFrame(Minecraft.getInstance().font, Component.literal(words), x, y)
}

/** All with names of one size: the one that the longest needs. */
fun StyledComponents.alike(all: List<Tag>, isLow: Boolean = false): List<Box> {
    val longest = all.maxOfOrNull { builder.width(Component.literal(it.name)) } ?: 0
    return all.map { tag(it, if (isLow) LOW else HIGH, longest) }
}

/** Up to [most] stand as high as slots; more of them are lines of small text on one plate. */
fun StyledComponents.tags(all: List<Tag>, most: Int) =
    if (all.size <= most) rows(alike(all)) else plate(builder.stack(alike(all, isLow = true)), around = AROUND)

/** Where the [longest] name has no room all are small, and one that is too long even so is cut and the mouse is told. */
private fun StyledComponents.tag(tag: Tag, high: Int, longest: Int) = Box(LEAST_TAG * unit) { room ->
    val isLow = high == LOW
    val side = if (isLow) LOW else PICTURE
    val edge = if (isLow) 0 else Space.NEAR
    val from = edge + side + Space.NEAR
    val free = room - (from + edge) * unit
    val ink = Ink(Component.literal(tag.name))
    val size = if (isLow || builder.width(ink) * unit > free) small else unit
    val isCut = builder.width(ink) * size > free
    val name = if (isCut) cut(ink, free / size) else ink
    val picture = ItemPicture()
    val press = Press(wordTip(tag.name).takeIf { isCut }, click = tag.click)
    val frame = Frame(room, high * unit, press) { width, height, isLit ->
        when {
            !isLow -> row(width, height, isLit, MenuItemState.CHOSEN.takeIf { tag.isChosen })
            isLit -> spot(0, 0, width, height, Theme.selected)
        }
        at(edge.toFloat(), (height - side) / 2f, side / Picture.SIDE.toFloat()) {
            picture.draw(graphics, tag.stack, 0, 0)
        }
        val scale = size / unit.toFloat()
        at(from.toFloat(), (height - LayoutBuilder.LOW * scale) / 2, scale) {
            text(name.text, 0, 0, if (isLit || tag.isChosen) Theme.text else Theme.quiet)
        }
    }
    FinishedLayout(listOf(frame.mark), room, high * unit)
}

private const val LEAST_TAG = 50
