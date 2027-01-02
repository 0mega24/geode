package dev.omega24.geode.module.wiki

import dev.omega24.geode.game.BesidePage
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.Goals
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.key
import dev.omega24.geode.module.wiki.WikiColumn.Companion.LETTER
import dev.omega24.geode.module.wiki.WikiColumn.Companion.PLUS
import dev.omega24.geode.ui.components.Controls
import dev.omega24.geode.ui.components.Drawing
import dev.omega24.geode.ui.components.FinishedLayout
import dev.omega24.geode.ui.components.Mark
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.pieces
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.ItemStack
import kotlin.math.ceil

/** Each thing of a [WikiColumn] as a piece of the page, and what the mouse does with it. [open] takes the name of a page. */
internal class WikiDrawing(
    private val goals: WikiGoals,
    private val page: () -> ScreenRectangle,
    private val open: (String) -> Unit,
) {
    private var copied = ""

    fun StyledComponents.blocks(all: List<Block>) = pieces { room, unit ->
        val column = WikiColumn(Minecraft.getInstance().font, Sizes(unit), room)
        all.forEach(column::add)
        FinishedLayout(column.items.map { mark(it, column) }, room, column.height)
    }

    private fun mark(item: Item, column: WikiColumn): Mark {
        fun piece(width: Int, height: Int, show: Drawing) =
            Mark(show, item.x, item.y, ceil(width * item.scale).toInt(), ceil(height * item.scale).toInt(), item.scale)
        val (box, goal, stack) = Triple(item.box, item.goal, item.stack)
        return when {
            box?.isArrow == true -> {
                piece(box.width, box.height, arrow(box))
            }

            box != null -> {
                piece(box.width, box.height, Drawing { it.fill(0, 0, box.width, box.height, box.color) })
            }

            goal != null -> {
                piece(PLUS, PLUS, Controls { plus(goal, it) })
            }

            stack != null && item.isIcon -> {
                piece(SIDE, SIDE, Controls { icon(item, stack, it) })
            }

            stack != null -> {
                piece(item.slot, item.slot, Controls { slot(item, stack, it) })
            }

            else -> {
                piece(
                    column.font.width(item.text ?: FormattedCharSequence.EMPTY),
                    LETTER,
                    Controls { line(item, column, it) },
                )
            }
        }
    }

    /** One piece, as all of it is one thing. */
    private fun arrow(box: Box): Drawing {
        val (high, head) = box.height to box.height / 2
        val shape = Shape(box.width, high, 1 + head)
        shape.fill(0, head - 1, box.width - head, 2, box.color)
        for (i in 0 until head) shape.fill(box.width - head + i, i, 1, high - 2 * i, box.color)
        return Drawing { shape.draw(it.graphics) }
    }

    private fun Canvas.icon(item: Item, stack: ItemStack, clicks: Clickable) {
        graphics.item(stack, 0, 0)
        if (clicks.over(0, 0, SIDE, SIDE)) tip(stack, clicks)
        item.link?.let { clicks.spot(0, 0, SIDE, SIDE) { open(it) } }
    }

    private fun Canvas.slot(item: Item, stack: ItemStack, clicks: Clickable) {
        val isOver = clicks.over(0, 0, item.slot, item.slot)
        tile(item.slot, item.slot, if (isOver) Theme.selected else Theme.slot, Theme.cardEdge, cut = 1)
        if (stack.isEmpty) return
        val inside = (item.slot - SIDE) / 2
        graphics.item(stack, inside, inside)
        graphics.itemDecorations(font, stack, inside, inside)
        if (isOver) tip(stack, clicks)
        item.link?.let { clicks.spot(0, 0, item.slot, item.slot) { open(it) } }
    }

    private fun Canvas.line(item: Item, column: WikiColumn, clicks: Clickable) {
        val line = item.text ?: return
        text(line, 0, 0)
        if (!clicks.over(0, 0, font.width(line), LETTER)) return
        item.copy?.let { return copy(it, font.width(line), clicks) }
        // A line under the link that the mouse points at.
        val link = column.link(line, clicks.mouseX) ?: return
        fill(link.start, 8, link.end - link.start, 1, Theme.aqua)
        clicks.spot(link.start, 0, link.end - link.start, LETTER) { open(link.name) }
    }

    private fun Canvas.copy(id: String, width: Int, clicks: Clickable) {
        clicks.spot(0, 0, width, LETTER) {
            Minecraft.getInstance().keyboardHandler.clipboard = id
            copied = id
        }
        fill(0, 8, width, 1, Theme.aqua)
        tip(if (copied == id) "Copied" else "Click: copy", clicks.place(0, 0, width, LETTER))
    }

    private fun Canvas.plus(goal: Goal, clicks: Clickable) {
        val isOver = clicks.over(0, 0, PLUS, PLUS)
        val isMine = goal in goals
        key(PLUS, PLUS, isOver || isMine)
        text(if (isMine) "-" else "+", 3, 2, if (isOver) Theme.text else Theme.quiet)
        clicks.spot(0, 0, PLUS, PLUS) { goals.turn(goal) }
        if (isOver) tip(if (isMine) "Remove goal" else "Add goal: $goal", clicks.place(0, 0, PLUS, PLUS))
    }

    private fun Canvas.tip(stack: ItemStack, clicks: Clickable) = tip(clicks) { x, y ->
        graphics.setTooltipForNextFrame(font, stack, x, y)
    }

    private fun Canvas.tip(words: String, at: ScreenRectangle) = BesidePage(at, page()).show(graphics, words)

    /** The game wants to know where the mouse is in the window. */
    private fun tip(clicks: Clickable, show: (x: Int, y: Int) -> Unit) =
        clicks.place(clicks.mouseX, clicks.mouseY, 1, 1).run { show(left(), top()) }

    private companion object {
        /** An item of the game. */
        const val SIDE = 16
    }
}

/** What you work for, by the names of the items. */
internal class WikiGoals {
    private var names = emptySet<String>()

    fun read() {
        names = Goals.all.mapTo(HashSet()) { it.item.lowercase() }
    }

    operator fun contains(goal: Goal) = goal.item.lowercase() in names

    /** The newest is the one that you work for now. */
    fun turn(goal: Goal) {
        if (goal in this) {
            Goals.all.filter { it.item.equals(goal.item, ignoreCase = true) }.forEach(Goals::remove)
        } else {
            Goals.first(goal)
        }
        read()
    }
}
