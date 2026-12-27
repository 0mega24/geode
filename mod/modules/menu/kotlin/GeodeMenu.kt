package dev.omega24.geode.module.menu

import dev.omega24.geode.game.OwnSlots
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plain
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.mixin.MenuSizeAccessor
import dev.omega24.geode.mixin.SlotAccessor
import dev.omega24.geode.ui.Clickable
import dev.omega24.geode.ui.Clicks
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** A slot that takes more room than its picture. All numbers count from the corner of the menu. */
class Tile(val iconX: Int, val iconY: Int, val x: Int, val y: Int, val width: Int, val height: Int)

/** How a menu is laid out. It is chosen again each time the server changes what is in the menu. */
abstract class Plan(protected val screen: GeodeMenu) {
    abstract val width: Int
    abstract val height: Int
    val tiles = mutableListOf<Tile>()

    /** Slots that [move] is not called for are out of sight. */
    abstract fun place(move: (slot: Int, x: Int, y: Int) -> Unit)

    abstract fun Canvas.draw()

    /** Whether it draws its slots by itself. */
    open val isWhole get() = false

    /** The item whose tooltip shows, empty for none; null leaves it to the slot under the mouse. */
    open val tip: ItemStack? get() = null
}

/** Every slot where it was. */
private class Plain(screen: GeodeMenu) : Plan(screen) {
    override val width = 176
    override val height = 114 + screen.menu.rowCount * 18

    override fun place(move: (Int, Int, Int) -> Unit) =
        screen.places.forEachIndexed { i, (x, y) -> if (!screen.isHidden(i)) move(i, x, y) }

    override fun Canvas.draw() {
        tile(width, height, Theme.panel)
        text(screen.name, 8, 6)
        if (screen.isEditing) {
            at(-screen.left.toFloat(), -screen.top.toFloat()) {
                val wide = font.width(CARDS) + 10
                with(screen) { button(CARDS, left + 169 - wide, top + 3, wide, 13) { edit(false) } }
            }
        }
        for (slot in screen.menu.slots) if (slot.x >= 0) spot(slot.x, slot.y, 16, 16, Theme.selected)
    }
}

private const val CARDS = "Cards"

/** A chest menu of the server as a card. Clicks are the game's own and go to the real slots. */
class GeodeMenu(
    val style: Style,
    menu: ChestMenu,
    inventory: Inventory,
    title: Component,
    private val clicks: Clicks = Clicks(),
) : ContainerScreen(menu, inventory, title),
    Clickable by clicks,
    OwnSlots {
    val name = title.plain
    val places = menu.slots.map { it.x to it.y }

    /** How many slots are the server's; yours come behind them. */
    val size = menu.container.containerSize
    private val side = Side(style, this)
    private var plan: Plan = Plain(this)

    /** The server takes most clicks back; until then the item hangs on the mouse and the menu has a hole. */
    private var isWaiting = false

    override val isWide get() = plan is SkyMenu || plan is Shop
    val text get() = font

    /** Sets and loadouts as the chest has them, to change what is in them. */
    val isEditing get() = isEdited && OUTFITS.containsMatchIn(name)

    fun edit(isOn: Boolean) {
        isEdited = isOn
        changed()
    }

    val left get() = leftPos
    val top get() = topPos
    val hovered: Slot? get() = hoveredSlot

    fun stack(slot: Int): ItemStack = menu.slots[slot].item

    /** The black panes with no name, which only fill the room. */
    fun isHidden(slot: Int) = slot < size && style.hidesPanes() && isFiller(stack(slot))

    fun changed() {
        isWaiting = !menu.carried.isEmpty
        if (isWaiting) return
        plan = listOfNotNull(
            if (style.hasSky() && name == "SkyBlock Menu") SkyMenu.of(this) else null,
            if (style.hasShops()) Shop.of(this) else null,
            if (style.hasLists()) Lines.of(this) else null,
            if (style.hasTrees() && !isEditing) Tree.of(this, style.outfits) else null,
            if (style.hasOutfits() && !isEditing) {
                Sets.of(this, style.outfits) ?: Loadouts.of(this, style.outfits)
            } else {
                null
            },
        ).firstOrNull { it.width <= width - 2 * EDGE && it.height <= height - 2 * EDGE } ?: Plain(this)
        side.changed()
        arrange()
    }

    override fun init() {
        super.init()
        changed()
    }

    override fun containerTick() {
        super.containerTick()
        if (isWaiting && menu.carried.isEmpty) changed()
    }

    private fun arrange() {
        plan.tiles.clear()
        menu.slots.indices.forEach { move(it, AWAY, AWAY) }
        plan.place(::move)
        val sizes = (this as AbstractContainerScreen<*>) as MenuSizeAccessor
        sizes.`geode$width`(plan.width)
        sizes.`geode$height`(plan.height)
        leftPos = (width - plan.width) / 2
        topPos = (height - plan.height) / 2
    }

    override fun removed() {
        // The next screen may show the same menu in the usual way.
        places.forEachIndexed { i, (x, y) -> move(i, x, y) }
        super.removed()
    }

    private fun move(index: Int, x: Int, y: Int) {
        val slot = menu.slots[index] as SlotAccessor
        slot.`geode$x`(x)
        slot.`geode$y`(y)
    }

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        extractTransparentBackground(graphics)
        clicks.draw(mouseX, mouseY) {
            val canvas = Canvas(graphics, font, minecraft.window.guiScale, delta)
            canvas.at(leftPos.toFloat(), topPos.toFloat()) { with(plan) { canvas.draw() } }
            with(side) { canvas.draw(leftPos, topPos, hoveredSlot?.item) }
        }
    }

    override fun extractLabels(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) = Unit

    override fun extractTooltip(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val tip = plan.tip
        if (tip == null) {
            // Beside a list, so that it does not lie on the next rows.
            val x = if (plan is Lines) leftPos + plan.width - 6 else mouseX
            return super.extractTooltip(graphics, x, mouseY)
        }
        if (!tip.isEmpty) graphics.setTooltipForNextFrame(font, tip, mouseX, mouseY)
    }

    fun drawSlots(graphics: GuiGraphicsExtractor, slots: List<Int>) {
        for (slot in slots.map(menu.slots::get)) {
            if (slot === hoveredSlot) Canvas(graphics, font, 1, 0f).chosen(slot, 0)
            extractSlot(graphics, slot, mouseX, mouseY)
        }
    }

    override fun extractSlots(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        if (plan.isWhole) return
        for (slot in menu.slots) if (slot.x >= 0) extractSlot(graphics, slot, mouseX, mouseY)
        val slot = hoveredSlot ?: return
        if (tile(slot.x, slot.y) == null) Canvas(graphics, font, 1, 0f).chosen(slot, 0)
    }

    private fun tile(x: Int, y: Int) = plan.tiles.firstOrNull { it.iconX == x && it.iconY == y }

    fun isOver(tile: Tile) = over(leftPos + tile.x, topPos + tile.y, tile.width, tile.height)

    override fun isHovering(left: Int, top: Int, width: Int, height: Int, x: Double, y: Double): Boolean {
        val tile = tile(left, top) ?: return super.isHovering(left, top, width, height, x, y)
        return x >= leftPos + tile.x &&
            x < leftPos + tile.x + tile.width &&
            y >= topPos + tile.y &&
            y < topPos + tile.y + tile.height
    }

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean) =
        (event.button() == 1 && clicks.click(event.x().toInt(), event.y().toInt())) ||
            super.mouseClicked(event, isDouble)

    companion object {
        private const val AWAY = -1000
        private const val EDGE = 4
        private val OUTFITS =
            Regex("""^\(\d+/\d+\) (?:Loadouts|Armor Sets|Equipment Sets)$|^Heart of the (?:Mountain|Forest)$""")

        /** Stays while you turn the pages. */
        private var isEdited = false
        private val PANES by lazy { setOf(Items.STAINED_GLASS_PANE.black(), Items.STAINED_GLASS_PANE.gray()) }

        fun isFiller(stack: ItemStack) = stack.item in PANES && stack.plainName.isBlank() && stack.lore.isEmpty()
    }
}

/** The light on the slot under the mouse, as in the grid on the HUD. */
fun Canvas.chosen(slot: Slot, pad: Int) = at(slot.x - pad - 1f, slot.y - pad - 1f) {
    val size = 18 + 2 * pad
    tile(size, size, Theme.selected, Theme.selectedTop, Theme.selectedBottom, cut = 1)
}
