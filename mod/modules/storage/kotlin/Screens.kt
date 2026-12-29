package dev.omega24.geode.module.storage

import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.OwnSlots
import dev.omega24.geode.game.Shelf
import dev.omega24.geode.game.SlotUse
import dev.omega24.geode.game.Stock
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CoversHud
import dev.omega24.geode.hud.hide
import dev.omega24.geode.hud.light
import dev.omega24.geode.mixin.SlotAccessor
import dev.omega24.geode.ui.CanvasScreen
import dev.omega24.geode.ui.Clickable
import dev.omega24.geode.ui.Clicks
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack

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
    OwnSlots,
    HasBoard,
    CoversHud {
    override val board = Board(view, clicks, this, live, ::usual) { menu.carried }
    private val places = Menus.places(menu, inventory)
    private val pageSize = menu.container.containerSize

    /** The press was for the board, so letting go is not for a slot. */
    private var isTaken = false
    private var quiet: Scope? = null

    override fun init() {
        super.init()
        leftPos = 0
        topPos = 0
        // The board draws it, on the line that lies over this screen.
        addWidget(board.open())
    }

    override fun added() {
        super.added()
        quiet = quiet()
    }

    override fun removed() {
        quiet?.stop()
        putBack()
        super.removed()
    }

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
            with(board) { Canvas(graphics, font, minecraft.window.guiScale, delta).draw() }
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
        if (board.isOwn(left, top)) {
            super.isHovering(left, top, width, height, x, y)
        } else {
            board.isSlot(left, top, x.toInt(), y.toInt())
        }

    /** Stops what would reach into the open page while you do not see it: shift and click, and a double click. */
    fun guard(use: SlotUse) {
        val isWide = use.input == ContainerInput.QUICK_MOVE || use.input == ContainerInput.PICKUP_ALL
        if (!isWide || live == null || board.hasOpen) return
        use.isStopped = true
        board.say("The open page is not on this tab")
    }

    override fun extractLabels(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) = Unit

    override fun extractSlots(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val canvas = Canvas(graphics, font, minecraft.window.guiScale, 0f)

        fun draw(slot: Slot) {
            extractSlot(graphics, slot, mouseX, mouseY)
            with(board) { canvas.shade(slot.x, slot.y, slot.item) }
            if (slot === hoveredSlot) canvas.light(slot.x, slot.y)
        }
        val (page, own) = menu.slots.filter { it.x >= 0 }.partition { it.index < pageSize }
        with(board) {
            canvas.clipped {
                for (slot in page) canvas.inPage(slot.index - Stock.ROW, slot.x, slot.y) { draw(slot) }
            }
        }
        own.forEach(::draw)
    }

    /** Beside the panels is not outside: a wrong click there would throw the item away. */
    override fun hasClickedOutside(x: Double, y: Double, left: Int, top: Int) = false

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean): Boolean {
        isTaken = board.click(event.x().toInt(), event.y().toInt(), event.button())
        return isTaken || super.mouseClicked(event, isDouble)
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        val isDone = isTaken
        isTaken = false
        return board.drop(event.x().toInt(), event.y().toInt()) || isDone || super.mouseReleased(event)
    }

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double): Boolean {
        if (!super.mouseScrolled(x, y, sideways, amount)) board.scroll((amount * STEP).toInt())
        return true
    }

    override fun keyPressed(event: KeyEvent) = board.key(event) || super.keyPressed(event)

    private companion object {
        val AWAY = -1000 to -1000
    }
}

private const val STEP = 36

/** What the game writes at the bottom would shine through the pages. Until it stops, the lines are kept, not drawn. */
private fun quiet() = Scope("storage").apply {
    hide(VanillaHudElements.CHAT, VanillaHudElements.HELD_ITEM_TOOLTIP)
}

/** The same board without a menu, to look things up anywhere. */
class StorageScreen(private val view: View) :
    CanvasScreen("Storage"),
    HasBoard,
    CoversHud {
    override val board = Board(view, clicks, this, null, null) { ItemStack.EMPTY }
    private var quiet: Scope? = null

    override fun added() {
        super.added()
        quiet = quiet()
    }

    override fun removed() {
        quiet?.stop()
        super.removed()
    }

    override fun init() {
        val box = addWidget(board.open())
        setInitialFocus(box)
    }

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        extractTransparentBackground(graphics)
        super.extractBackground(graphics, mouseX, mouseY, delta)
    }

    override fun Canvas.draw() = with(board) { draw() }

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean) =
        board.click(event.x().toInt(), event.y().toInt(), event.button()) || super.mouseClicked(event, isDouble)

    override fun mouseReleased(event: MouseButtonEvent) =
        board.drop(event.x().toInt(), event.y().toInt()) || super.mouseReleased(event)

    override fun mouseScrolled(x: Double, y: Double, sideways: Double, amount: Double): Boolean {
        board.scroll((amount * STEP).toInt())
        return true
    }

    override fun keyPressed(event: KeyEvent) = board.key(event) || super.keyPressed(event)
}
