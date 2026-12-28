package dev.omega24.geode.module.storage

import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Shelf
import dev.omega24.geode.game.Stock
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.mixin.SlotAccessor
import dev.omega24.geode.ui.CanvasScreen
import dev.omega24.geode.ui.Clickable
import dev.omega24.geode.ui.Clicks
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.ChestMenu

/**
 * A storage menu of Hypixel, drawn as the board. The slots are the real ones and only stand elsewhere, so clicks,
 * shift clicks and dragging are the game's own. The idea is that of Firmament's storage overlay (GPL-3.0).
 */
class StorageMenu(
    private val view: View,
    menu: ChestMenu,
    private val inventory: Inventory,
    title: Component,
    /** Null for the menu that lists all pages. */
    private val live: Pair<Shelf.Kind, Int>?,
    private val clicks: Clicks = Clicks(),
) : ContainerScreen(menu, inventory, title),
    Clickable by clicks,
    CoversHud {
    private val board = Board(view, clicks, this, live, true)
    private val places = Menus.places(menu, inventory)
    private val pageSize = menu.container.containerSize

    override fun init() {
        super.init()
        leftPos = 0
        topPos = 0
        addRenderableWidget(board.open())
    }

    override fun removed() {
        putBack()
        super.removed()
    }

    fun changed() = board.changed()

    /** The next screen may show the same menu in the usual way. */
    private fun putBack() = menu.slots.indices.forEach { move(it, places[it]) }

    private fun move(index: Int, place: Pair<Int, Int>) {
        val slot = menu.slots[index] as SlotAccessor
        slot.`geode$x`(place.first)
        slot.`geode$y`(place.second)
    }

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        extractTransparentBackground(graphics)
        clicks.draw(mouseX, mouseY) {
            with(board) {
                Canvas(graphics, font, minecraft.window.guiScale, delta).apply {
                    draw()
                    own()
                    button("Usual view", this@StorageMenu.width - 80, 10, 70, 18) { usual() }
                }
            }
            menu.slots.indices.forEach(::place)
        }
    }

    private fun place(index: Int) {
        val place = when {
            index >= pageSize -> board.ownSlot(index - pageSize)
            live == null || index < Stock.ROW -> null
            else -> board.slot(index - Stock.ROW)
        }
        move(index, place ?: AWAY)
    }

    private fun usual() {
        view.plain = menu.containerId
        // It reads the places when it is made, which is before this one is removed.
        putBack()
        minecraft.gui.setScreen(ContainerScreen(menu, inventory, title))
    }

    override fun isHovering(left: Int, top: Int, width: Int, height: Int, x: Double, y: Double) =
        super.isHovering(left, top, width, height, x, y) || board.isInGrid(left, top, x.toInt(), y.toInt())

    override fun extractLabels(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) = Unit

    override fun extractSlots(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val canvas = Canvas(graphics, font, minecraft.window.guiScale, 0f)
        for (slot in menu.slots) {
            if (slot.x < 0) continue
            extractSlot(graphics, slot, mouseX, mouseY)
            with(board) { canvas.shade(slot.x, slot.y, slot.item) }
        }
    }

    /** Beside the panels is not outside: a wrong click there would throw the item away. */
    override fun hasClickedOutside(x: Double, y: Double, left: Int, top: Int) = false

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean): Boolean {
        val x = event.x().toInt()
        val y = event.y().toInt()
        if (event.button() == RIGHT && board.rename(x, y)) return true
        if (event.button() == LEFT && clicks.click(x, y)) return true
        return super.mouseClicked(event, isDouble)
    }

    override fun mouseReleased(event: MouseButtonEvent) =
        board.drop(event.x().toInt(), event.y().toInt()) || super.mouseReleased(event)

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double): Boolean {
        if (!super.mouseScrolled(x, y, sideways, amount)) board.scroll((amount * STEP).toInt())
        return true
    }

    override fun keyPressed(event: KeyEvent) = board.key(event) || super.keyPressed(event)

    private companion object {
        val AWAY = -1000 to -1000
        const val STEP = 36
        const val LEFT = 1
        const val RIGHT = 3
    }
}

/** The same board without a menu, to look things up anywhere. */
class StorageScreen(private val view: View) :
    CanvasScreen("Storage"),
    CoversHud {
    private val board = Board(view, clicks, this, null, false)

    override fun init() {
        val box = addRenderableWidget(board.open())
        setInitialFocus(box)
    }

    fun changed() = board.changed()

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        extractTransparentBackground(graphics)
        super.extractBackground(graphics, mouseX, mouseY, delta)
    }

    override fun Canvas.draw() = with(board) { draw() }

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean) =
        (event.button() == 3 && board.rename(event.x().toInt(), event.y().toInt())) ||
            super.mouseClicked(event, isDouble)

    override fun mouseReleased(event: MouseButtonEvent) =
        board.drop(event.x().toInt(), event.y().toInt()) || super.mouseReleased(event)

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double): Boolean {
        board.scroll((amount * 36).toInt())
        return true
    }

    override fun keyPressed(event: KeyEvent) = board.key(event) || super.keyPressed(event)
}
