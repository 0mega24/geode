package dev.omega24.geode.module.wiki

import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.Goals
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.key
import dev.omega24.geode.module.wiki.WikiColumn.Companion.ICON
import dev.omega24.geode.module.wiki.WikiColumn.Companion.LINE
import dev.omega24.geode.module.wiki.WikiColumn.Companion.PLUS
import dev.omega24.geode.ui.Clickable
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import kotlin.math.roundToInt

/** Shows a [WikiColumn], and what the mouse does in it. */
internal class WikiDrawing(private val clicks: Clickable, private val goals: WikiGoals) {
    private var copied = ""

    /** The [column] from [top], of which [view] can be seen. */
    fun Canvas.column(column: WikiColumn, x: Int, top: Int, view: IntRange) {
        for (item in column.items) {
            val y = top + item.y
            if (y > view.last || y + maxOf(item.slot, item.box?.height ?: 0) < 0) continue
            item.box?.let { fill(x + item.x, y, it.width, it.height, it.color) }
            item.goal?.let { plus(it, x + item.x, y, item.scale, view) }
            item.stack?.let {
                if (item.isIcon) icon(item, it, x + item.x, y, view) else slot(item, it, x + item.x, y, view)
            }
            if (item.text != null) line(column, item, x, y)
        }
    }

    private fun Canvas.icon(item: Item, stack: ItemStack, x: Int, y: Int, view: IntRange) {
        val size = (ICON * item.scale).toInt()
        at(x.toFloat(), y.toFloat(), item.scale * ICON / 16) { graphics.item(stack, 0, 0) }
        if (clicks.over(x, y, size, size) && y in view) tip(stack)
    }

    private fun Canvas.slot(item: Item, stack: ItemStack, x: Int, y: Int, view: IntRange) {
        val size = (item.slot * item.scale).toInt()
        val isOver = clicks.over(x, y, size, size) && y in view.first - size..view.last
        at(x.toFloat(), y.toFloat(), item.scale) {
            tile(item.slot, item.slot, if (isOver) Theme.selected else Theme.slot, Theme.cardEdge, cut = 1)
            if (!stack.isEmpty) {
                val inside = (item.slot - 16) / 2
                graphics.item(stack, inside, inside)
                graphics.itemDecorations(font, stack, inside, inside)
            }
        }
        if (isOver && !stack.isEmpty) tip(stack)
    }

    private fun Canvas.line(column: WikiColumn, item: Item, x: Int, y: Int) {
        val line = item.text ?: return
        val isOver = clicks.mouseY in y until y + (LINE * item.scale).toInt() && clicks.mouseX >= x + item.x
        // A line under the link that the mouse points at.
        val link = if (isOver) column.link(line, ((clicks.mouseX - x - item.x) / item.scale).toInt()) else null
        at((x + item.x).toFloat(), y.toFloat(), item.scale) {
            text(line, 0, 0)
            link?.let { fill(it.start, 8, it.end - it.start, 1, Theme.aqua) }
        }
        item.copy?.let { copy(it, x, y, column.width, isOver) }
    }

    private fun Canvas.tip(stack: ItemStack) =
        graphics.setTooltipForNextFrame(font, stack, clicks.mouseX, clicks.mouseY)

    private fun Canvas.tip(text: String) =
        graphics.setTooltipForNextFrame(font, Component.literal(text), clicks.mouseX, clicks.mouseY)

    private fun Canvas.copy(id: String, x: Int, y: Int, width: Int, isOver: Boolean) {
        clicks.spot(x, y - 1, width, LINE) {
            Minecraft.getInstance().keyboardHandler.clipboard = id
            copied = id
        }
        if (!isOver) return
        fill(x, y + 8, width, 1, Theme.aqua)
        tip(if (copied == id) "Copied" else "Click: copy")
    }

    /** Only where the column shows it: what was scrolled away takes no click. */
    private fun Canvas.plus(goal: Goal, x: Int, y: Int, scale: Float, view: IntRange) {
        val size = (PLUS * scale).roundToInt()
        if (y < view.first || y + size > view.last) return
        val isOver = clicks.over(x, y, size, size)
        val isMine = goal in goals
        at(x.toFloat(), y.toFloat(), scale) {
            key(PLUS, PLUS, isOver || isMine)
            text(if (isMine) "-" else "+", 3, 2, if (isOver) Theme.text else Theme.quiet)
        }
        clicks.spot(x, y, size, size) { goals.turn(goal) }
        if (isOver) tip(if (isMine) "No longer my goal" else "Make it my goal: $goal")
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
