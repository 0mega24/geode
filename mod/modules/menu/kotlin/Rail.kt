package dev.omega24.geode.module.menu

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.key
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack

/** A button of ours on the [Rail]. */
class Own(val icon: ItemStack, val title: String, val click: () -> Unit)

/** The buttons of the chest and ours, as pictures at the left of the card, so the card has only content. */
class Rail(private val screen: GeodeMenu, slots: List<Int>, private val own: Own?, height: Int) {
    private inner class Button(val slot: Int?, val stack: ItemStack) {
        val picture = ItemPicture()
        lateinit var tile: Tile
    }

    private val buttons = slots.map { Button(it, screen.stack(it)) }.filter { it.isButton() } +
        listOfNotNull(own?.let { Button(null, it.icon) })
    private val perColumn = maxOf(MOST, (height - TOP) / PITCH)

    /** The first place is free for the button to the menu of the server. */
    val spare get() = ScreenRectangle(screen.left - PITCH - 1, screen.top + TOP, SIZE, SIZE)

    /** How much room it takes beside the card. */
    val width = (buttons.size + perColumn) / perColumn * PITCH + 2

    private fun Button.isButton() = !stack.isEmpty && !Outfits.isPane(stack) && !GeodeMenu.isFiller(stack)

    fun place(tiles: MutableList<Tile>, move: (Int, Int, Int) -> Unit) = buttons.forEachIndexed { index, button ->
        val i = index + 1
        val x = -PITCH * (1 + i / perColumn) - 1
        val y = TOP + i % perColumn * PITCH
        button.tile = Tile(x, y, x, y, SIZE, SIZE)
        if (button.slot == null) return@forEachIndexed
        tiles += button.tile
        move(button.slot, x, y)
    }

    fun Canvas.draw() {
        for (button in buttons) {
            val isOver = screen.isOver(button.tile)
            val (x, y) = button.tile.x to button.tile.y
            at(x.toFloat(), y.toFloat()) {
                key(SIZE, SIZE, isOver)
                button.picture.draw(graphics, button.stack, 1, 1)
            }
            if (button.slot == null) screen.spot(screen.left + x, screen.top + y, SIZE, SIZE) { own?.click() }
        }
    }

    fun tip(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int): Boolean {
        val button = buttons.firstOrNull { screen.isOver(it.tile) } ?: return false
        if (button.slot == null) {
            graphics.setTooltipForNextFrame(screen.text, Component.literal(own!!.title), mouseX, mouseY)
        } else {
            graphics.setTooltipForNextFrame(screen.text, button.stack, mouseX, mouseY)
        }
        return true
    }

    companion object {
        private const val SIZE = 18
        private const val PITCH = 20
        private const val TOP = 3

        /** So many go into one column, however low the card is. */
        private const val MOST = 5
    }
}
