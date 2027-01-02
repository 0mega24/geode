package dev.omega24.geode.module.storage

import dev.omega24.geode.game.RomanLevels
import dev.omega24.geode.hud.Beside
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.light
import dev.omega24.geode.module.storage.Packing.BETWEEN
import dev.omega24.geode.module.storage.Packing.MARGIN
import dev.omega24.geode.module.storage.Size.Companion.SLOT
import dev.omega24.geode.ui.Clicks
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle

/** Your own items below the pages, and the ideas for sorting at their right. */
class Own(private val search: Search, clicks: Clicks) : Clickable by clicks {
    /** Your own items, where no menu draws them. */
    private val pictures by lazy { List(SLOTS) { ItemPicture() } }

    /** A menu has the items itself; without one they are only to look at. */
    fun Canvas.own(room: Room, hasMenu: Boolean) {
        at(room.from.toFloat(), room.top.toFloat()) {
            tile(Room.OWN_WIDTH, Room.OWN_HEIGHT)
            GROUND.draw(graphics)
        }
        if (hasMenu) return
        val inventory = Minecraft.getInstance().player?.inventory ?: return
        for (i in 0 until SLOTS) {
            val stack = inventory.getItem(if (i < SLOTS - 9) i + 9 else i - (SLOTS - 9))
            if (stack.isEmpty) continue
            val (x, y) = room.own(i)
            pictures[i].draw(graphics, stack, x, y)
            graphics.itemDecorations(font, stack, x, y)
            shade(search, x, y, stack)
            if (over(x, y, 17, 17)) {
                light(x, y)
                Beside(ScreenRectangle(x, y, 17, 17)).show(graphics, stack)
            }
        }
    }

    /** In a window that is so [wide]. A click on one lights its items, and then the board has [turned]. */
    fun Canvas.ideas(room: Room, wide: Int, turned: () -> Unit) {
        val x = room.from + Room.OWN_WIDTH + BETWEEN
        val width = minOf(Room.OWN_WIDTH, wide - MARGIN - x)
        at(x.toFloat(), room.top.toFloat()) { tile(width, Room.OWN_HEIGHT) }
        val title = if (search.ideas.isEmpty()) "Nothing to sort" else "Sort ideas"
        text(font.plainSubstrByWidth(title, width - 8), x + 4, room.top + 3, Theme.title)
        search.ideas.take((Room.OWN_HEIGHT - LINE - 3) / IDEA).forEachIndexed { i, one ->
            val top = room.top + 2 + LINE + i * IDEA
            idea(one, x + 3, top, width - 6)
            spot(x + 3, top, width - 6, IDEA - BETWEEN) {
                search.turn(one)
                turned()
            }
        }
    }

    private fun Canvas.idea(one: Idea, x: Int, y: Int, width: Int) {
        val isOver = over(x, y, width, IDEA - BETWEEN)
        spot(x, y, width, IDEA - BETWEEN, if (one === search.idea || isOver) Theme.cardEdge else Theme.slot)
        search.icon(one)?.let { graphics.item(it, x + 2, y + 2) }
        text(font.plainSubstrByWidth(RomanLevels.inNumbers(one.title), width - 24), x + 21, y + 1)
        text(font.plainSubstrByWidth(RomanLevels.inNumbers(one.text), width - 24), x + 21, y + 11, Theme.quiet)
        val at = ScreenRectangle(x, y, width, IDEA - BETWEEN)
        if (isOver) Beside(at).show(graphics, one.text)
    }

    private companion object {
        const val SLOTS = 36
        const val LINE = 11
        const val IDEA = 21
        val GROUND by lazy {
            Shape(Room.OWN_WIDTH, Room.OWN_HEIGHT, SLOTS * 3).apply {
                for (i in 0 until SLOTS) {
                    spot(Room.OWN_PAD + i % 9 * SLOT, Room.OWN_PAD + i / 9 * SLOT, 17, 17, Theme.cell)
                }
            }
        }
    }
}
