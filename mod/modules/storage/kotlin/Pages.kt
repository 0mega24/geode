package dev.omega24.geode.module.storage

import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Menus
import dev.omega24.geode.hud.Beside
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Layers
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.light
import dev.omega24.geode.module.storage.Size.Companion.PAD
import dev.omega24.geode.module.storage.Size.Companion.SLOT
import dev.omega24.geode.ui.Clicks
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.world.item.ItemStack
import kotlin.math.roundToInt

/** Draws pages of the storage, and what the mouse does on them. */
class Pages(private val view: View, private val search: Search, clicks: Clicks) : Clickable by clicks {
    /**
     * One layer after the other, as nothing in a layer overlaps. The slots of the open page are left to the menu, but not
     * [while you arrange][isArranging]. [framed] has the frame.
     */
    fun Canvas.pages(pages: List<Panel>, framed: Panel?, isArranging: Boolean) {
        val closed = if (isArranging) pages else pages.filter { !it.isLive }
        val found = if (search.isLooking) pages.filter { it.matches > 0 } else emptyList()
        layer(pages) {
            val edge = when (it) {
                in found -> Theme.aqua
                framed -> Theme.selectedTop
                else -> Theme.cardEdge
            }
            tile(it.width, it.height, Theme.card, edge)
        }
        layer(pages) { page ->
            val color = when (page) {
                in found -> Theme.aqua
                framed -> Theme.title
                else -> Theme.text
            }
            // The button that takes it out of the layout is where the free slots are.
            title(page, color, hasFree = !isArranging)
            at(PAD.toFloat(), page.size.head.toFloat(), page.size.scale) {
                (if (page in closed) page.backs else page.plain).draw(graphics)
            }
            if (!page.isKnown) unknown(page)
        }
        items(closed) { page, i, x, y -> page.pictures[i].draw(graphics, page.shelf.items[i], x, y) }
        items(closed) { page, i, x, y ->
            val count = page.counts[i]
            if (count.isNotEmpty()) text(count, x + 17 - font.width(count), y + 9)
        }
        if (!search.isLooking) return
        items(closed.filter { it in found }) { page, i, x, y -> shade(search, x, y, page.shelf.items[i]) }
        layer(closed.filter { it !in found }) { spot(0, 0, it.width, it.height, Theme.hide) }
    }

    private fun Canvas.layer(pages: List<Panel>, draw: (Panel) -> Unit) = Layers.flat(graphics) {
        for (page in pages) at(page.x.toFloat(), page.y.toFloat()) { draw(page) }
    }

    private fun Canvas.items(pages: List<Panel>, draw: (Panel, Int, Int, Int) -> Unit) = layer(pages) { page ->
        at(PAD.toFloat(), page.size.head.toFloat(), page.size.scale) {
            page.shelf.items.forEachIndexed { i, stack ->
                if (!stack.isEmpty) draw(page, i, i % 9 * SLOT, i / 9 * SLOT)
            }
        }
    }

    private fun Canvas.title(panel: Panel, color: Int, hasFree: Boolean) = at(PAD + 1f, 2f, panel.size.title) {
        val width = ((panel.width - 2 * PAD - 2) / panel.size.title).toInt()
        panel.fit(width)
        text(panel.head, 0, 0, color)
        if (hasFree) textRight(panel.free, width, 0, Theme.quiet)
    }

    private fun Canvas.unknown(panel: Panel) {
        val size = panel.size
        val middle = size.head + (panel.height - size.head - PAD - 8 * size.title) / 2
        at(size.width / 2f, middle, size.title) {
            text(UNKNOWN, -font.width(UNKNOWN) / 2, 0, Theme.quiet)
        }
    }

    fun Canvas.hover(panel: Panel) {
        if (!panel.isLive && panel.shelf.key != view.asked?.key) {
            // Hypixel opens only one page, so a click on another one asks for that.
            spot(panel.x, panel.y, panel.width, panel.height) {
                Menus.keepCursor()
                panel.shelf.command?.let(Chats::send)
            }
        }
        if (!over(panel.x, panel.y, panel.width, panel.height)) return
        if (mouseY < panel.y + panel.size.head && panel.head != panel.name) {
            val head = ScreenRectangle(panel.x, panel.y, panel.width, panel.size.head)
            Beside(head).show(graphics, panel.name)
        }
        // The menu itself lights the slots of the open page and tells what is in them.
        if (panel.isLive || !panel.isKnown) return
        val index = panel.cell(mouseX, mouseY) ?: return
        at(panel.left(index), panel.top(index), panel.size.scale) { light(0, 0) }
        val stack = panel.shelf.items[index]
        if (stack.isEmpty) return
        val side = (16 * panel.size.scale).roundToInt()
        val cell = ScreenRectangle(panel.left(index).toInt(), panel.top(index).toInt(), side, side)
        Beside(cell).show(graphics, stack)
    }

    private companion object {
        const val UNKNOWN = "not opened"
    }
}

/** While you look for something: a frame around it, and the rest goes dark. */
fun Canvas.shade(search: Search, x: Int, y: Int, stack: ItemStack) {
    if (!search.isLooking || stack.isEmpty) return
    if (search.wants(stack)) {
        light(x, y)
    } else {
        spot(x, y, 17, 17, Theme.hide)
    }
}
