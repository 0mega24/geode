package dev.omega24.geode.module.menu

import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Theme

/** The buttons of the chest that turn a page or go back, and one of ours at the right. */
class Footer(
    private val screen: GeodeMenu,
    slots: List<Int>,
    private val own: String,
    /** What to leave out of the names; null shows only the pictures. */
    private val without: String? = "",
    private val click: () -> Unit,
) {
    private inner class Button(val slot: Int) {
        val stack = screen.stack(slot)
        val picture = ItemPicture()
        val name = without?.let { stack.plainName.replace(it, "").trim() }.orEmpty()
        lateinit var tile: Tile
    }

    private val buttons = slots.map { Button(it) }.filter { !it.stack.isEmpty && !Outfits.isPane(it.stack) }
    private var y = 0
    private var right = 0

    fun place(x: Int, y: Int, width: Int, tiles: MutableList<Tile>, move: (Int, Int, Int) -> Unit) {
        this.y = y
        right = x + width
        var at = x
        for (button in buttons) {
            val wide = if (button.name.isEmpty()) 20 else 26 + screen.text.width(button.name)
            button.tile = Tile(at, y, at, y, wide, TALL)
            tiles += button.tile
            move(button.slot, at, y)
            at += wide + 2
        }
    }

    fun Canvas.draw() {
        for (button in buttons) {
            val isOver = screen.isOver(button.tile)
            at(button.tile.x.toFloat(), button.tile.y.toFloat()) {
                val edge = if (isOver) Theme.selectedTop else Theme.cardEdge
                tile(button.tile.width, TALL, if (isOver) Theme.cardEdge else Theme.slot, edge, cut = 1)
                button.picture.draw(graphics, button.stack, 2, 0)
                text(button.name, 21, 4, Theme.quiet)
            }
        }
        val wide = font.width(own) + 12
        val (x, top) = screen.left + right - wide to screen.top + y
        // The button of a screen counts from the corner of the window.
        at(-screen.left.toFloat(), -screen.top.toFloat()) {
            with(screen) { button(own, x, top, wide, TALL, click = click) }
        }
    }

    companion object {
        const val HEIGHT = 20
        private const val TALL = 16
    }
}
