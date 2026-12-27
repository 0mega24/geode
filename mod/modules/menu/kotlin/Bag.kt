package dev.omega24.geode.module.menu

import dev.omega24.geode.core.pairs
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.OwnSlots
import dev.omega24.geode.game.Stats
import dev.omega24.geode.game.Worn
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Cards
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Row
import dev.omega24.geode.hud.Rows
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.mixin.SlotAccessor
import dev.omega24.geode.ui.Clickable
import dev.omega24.geode.ui.Clicks
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.chat.Component
import net.minecraft.world.inventory.InventoryMenu

/** Your inventory: armor and equipment beside you, stats, the items, and buttons for what you open most. */
class Bag(
    private val style: Style,
    private val player: LocalPlayer,
    private val clicks: Clicks = Clicks(),
) : AbstractContainerScreen<InventoryMenu>(
        player.inventoryMenu,
        player.inventory,
        Component.translatable("container.crafting"),
        WIDTH,
        HEIGHT + if (style.hasCraft()) CRAFT else 0,
    ),
    Clickable by clicks,
    OwnSlots {
    override val pad = 3
    private val places = menu.slots.map { it.x to it.y }
    private val side = Side(style)
    private val worn = List(4) { ItemPicture() }
    private val links = pairs(style.buttons()).take(MOST)
    private val gridTop = if (style.hasCraft()) GRID + CRAFT else GRID
    private var stats: Rows? = null
    private var readFrom: Any? = null

    override fun init() {
        super.init()
        for (i in menu.slots.indices) {
            val place = place(i)
            move(i, place.first, place.second)
        }
    }

    private fun place(slot: Int): Pair<Int, Int> = when (slot) {
        in ARMOR -> LEFT + pad to TOP + pad + (slot - ARMOR.first) * CELL
        in ITEMS -> cell(slot - ITEMS.first, gridTop)
        in HOTBAR -> cell(slot - HOTBAR.first, gridTop + 3 * CELL + 4)
        else -> if (style.hasCraft()) craft(slot) else AWAY to AWAY
    }

    private fun cell(index: Int, top: Int) = LEFT + pad + 15 + index % 9 * CELL to top + pad + index / 9 * CELL

    private fun craft(slot: Int) = when (slot) {
        0 -> LEFT + 90 to GRID + 14
        OFF_HAND -> LEFT + 150 to GRID + 14
        else -> LEFT + pad + 15 + (slot - 1) % 2 * CELL to GRID + pad + (slot - 1) / 2 * CELL
    }

    private fun move(index: Int, x: Int, y: Int) {
        val slot = menu.slots[index] as SlotAccessor
        slot.`geode$x`(x)
        slot.`geode$y`(y)
    }

    override fun removed() {
        places.forEachIndexed { i, (x, y) -> move(i, x, y) }
        super.removed()
    }

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        extractTransparentBackground(graphics)
        clicks.draw(mouseX, mouseY) {
            val canvas = Canvas(graphics, font, minecraft.window.guiScale, delta)
            canvas.at(leftPos.toFloat(), topPos.toFloat()) { canvas.panel() }
            InventoryScreen.extractEntityInInventoryFollowsMouse(
                graphics,
                leftPos + LEFT + CELL,
                topPos + TOP,
                leftPos + LEFT + CELL + MODEL,
                topPos + TOP + 4 * CELL - 2,
                MODEL_SIZE,
                0.0625f,
                mouseX.toFloat(),
                mouseY.toFloat(),
                player,
            )
            canvas.buttons()
            with(side) { canvas.draw(leftPos, topPos, hoveredSlot?.item) }
        }
    }

    private fun Canvas.panel() {
        tile(imageWidth, imageHeight, Theme.panel)
        for (slot in menu.slots) if (slot.x >= 0) spot(slot.x - pad, slot.y - pad, BOX, BOX, Theme.selected)
        Worn.items.let { items ->
            for (i in 0 until 4) {
                val y = TOP + i * CELL
                spot(EQUIPMENT, y, BOX, BOX, Theme.selected)
                val stack = items.getOrNull(i) ?: continue
                worn[i].draw(graphics, stack, EQUIPMENT + pad, y + pad)
                if (over(leftPos + EQUIPMENT, topPos + y, BOX, BOX) && !stack.isEmpty) {
                    graphics.setTooltipForNextFrame(font, stack, mouseX, mouseY)
                }
            }
        }
        stats().draw(this, STATS, TOP + 1)
    }

    private fun Canvas.buttons() {
        for (i in 0 until 4) {
            spot(leftPos + EQUIPMENT, topPos + TOP + i * CELL, BOX, BOX) { Chats.send("/equipment") }
        }
        val half = (WIDTH - STATS - LEFT - 4) / 2
        val y = topPos + TOP + 4 * CELL - 18
        button("All stats", leftPos + STATS, y, half, 16) { Chats.send("/stats") }
        button("Loadouts", leftPos + STATS + half + 4, y, half, 16) { Chats.send("/loadout") }
        if (links.isEmpty()) return
        val width = (WIDTH - 2 * LEFT + 4) / links.size - 4
        links.forEachIndexed { i, (name, command) ->
            button(name, leftPos + LEFT + i * (width + 4), topPos + imageHeight - LEFT - 16, width, 16) {
                Chats.send(command)
            }
        }
    }

    /** The blocks "Stats" and "Pet" of the tab list, which you choose in Hypixel's `/widget`. */
    private fun stats(): Rows {
        val tab = Stats.tab
        stats?.let { if (readFrom === tab) return it }
        readFrom = tab
        val numbers = tab.section("Stats")?.let { Cards.of(tab, it) }
            ?: listOf(Cards.head("Stats"), Row("§7Turn on Stats in"), Row("§7/widget to see them"))
        val pet = tab.section("Pet")?.let { Cards.of(tab, it).drop(1).take(1) }.orEmpty()
        return Rows(numbers.take(LINES - pet.size) + pet, WIDTH - STATS - LEFT).also { stats = it }
    }

    override fun extractLabels(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) = Unit

    override fun extractSlots(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        for (slot in menu.slots) if (slot.x >= 0) extractSlot(graphics, slot, mouseX, mouseY)
        hoveredSlot?.let { Canvas(graphics, font, 1, 0f).chosen(it, pad) }
    }

    /** The whole box of a slot takes the click, not only its picture. */
    override fun isHovering(left: Int, top: Int, width: Int, height: Int, x: Double, y: Double) =
        super.isHovering(left - pad + 1, top - pad + 1, width + 2 * pad - 2, height + 2 * pad - 2, x, y)

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean) =
        (event.button() == 1 && menu.carried.isEmpty && clicks.click(event.x().toInt(), event.y().toInt())) ||
            super.mouseClicked(event, isDouble)

    companion object {
        private const val WIDTH = 262
        private const val LEFT = 8
        private const val TOP = 8
        private const val CELL = 24
        private const val BOX = 22
        private const val MODEL = 66
        private const val MODEL_SIZE = 42
        private const val EQUIPMENT = LEFT + CELL + MODEL + 2
        private const val STATS = EQUIPMENT + BOX + 8
        private const val GRID = TOP + 4 * CELL + 6
        private const val HEIGHT = GRID + 4 * CELL + 4 + 4 + 16 + LEFT
        private const val CRAFT = 2 * CELL + 6
        private const val LINES = 7
        private const val MOST = 6
        private const val AWAY = -1000
        private const val OFF_HAND = 45
        private val ARMOR = 5..8
        private val ITEMS = 9..35
        private val HOTBAR = 36..44

        /** On a small screen the game's own inventory is the better one. */
        fun fits(bag: Bag): Boolean {
            val window = Minecraft.getInstance().window
            return window.guiScaledWidth >= bag.imageWidth + 8 && window.guiScaledHeight >= bag.imageHeight + 8
        }
    }
}
