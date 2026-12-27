package dev.omega24.geode.module.menu

import dev.omega24.geode.core.pairs
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.OwnSlots
import dev.omega24.geode.game.Stats
import dev.omega24.geode.game.Warps
import dev.omega24.geode.game.Worn
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Cards
import dev.omega24.geode.hud.Hud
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
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.network.chat.Component
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.item.ItemStack
import kotlin.math.roundToInt

/** What stands below the slots: a row of warps in the places of a row of slots, then the buttons. */
class Below(style: Style) {
    class Pin(val warp: Warps, val x: Int, val y: Int) {
        val picture = ItemPicture()
        val stack = ItemStack(warp.icon())
        val name: Component = Component.literal(warp.title)
    }

    class Link(val name: String, val command: String, val cell: Cell)

    private val game = Minecraft.getInstance()
    private val room = game.window.guiScaledHeight - Bag.SLOTS - 2 * Hud.STRIP_HEIGHT
    val pins = style
        .warps()
        .split(',')
        .mapNotNull { word -> Warps.entries.firstOrNull { it.word == word.trim() } }
        .take(if (room < PINS) 0 else COLUMNS)
        .mapIndexed { i, warp -> Pin(warp, 8 + i * 18, Bag.SLOTS + 1) }
    val top = Bag.SLOTS + if (pins.isEmpty()) 0 else PINS
    val links = pairs(style.buttons()).let { all ->
        val cells = flow(all.map { game.font.width(it.first) + 8 }, 162, GAP)
        val most = (room - (top - Bag.SLOTS)) / (HEIGHT + GAP)
        all.zip(cells) { (name, command), cell -> Link(name, command, cell) }.filter { it.cell.line < most }
    }
    val height = top + if (links.isEmpty()) 0 else (links.last().cell.line + 1) * (HEIGHT + GAP) + 5

    companion object {
        const val HEIGHT = 16
        const val GAP = 2
        private const val COLUMNS = 9
        private const val PINS = 23
    }
}

/**
 * The inventory of the game with every slot in its place. Your equipment stands at the other side of you, your stats
 * and your pet where the crafting grid was. [isLight] is the picture of the game.
 */
class Bag(
    private val style: Style,
    private val isLight: Boolean,
    private val player: LocalPlayer,
    private val clicks: Clicks = Clicks(),
    private val below: Below = Below(style),
) : AbstractContainerScreen<InventoryMenu>(
        player.inventoryMenu,
        player.inventory,
        Component.translatable("container.crafting"),
        176,
        below.height,
    ),
    Clickable by clicks,
    OwnSlots {
    private val places = menu.slots.map { it.x to it.y }
    private val side = Side(style)
    private val worn = List(4) { ItemPicture() }
    private val small = minecraft.window.guiScale.let { (it * SMALL).roundToInt().coerceAtLeast(1) / it.toFloat() }
    private val stats = if (style.hasCraft()) null else stats()
    private val pet = if (stats == null) {
        null
    } else {
        Cards.shortPet(Stats.tab).takeIf { it.isNotEmpty() }?.let { Rows(it, statWidth()) }
    }
    private val hidden = if (stats == null) setOf(OFF_HAND) else CRAFT + OFF_HAND

    /** The block "Stats" of the tab list, which you choose in Hypixel's `/widget`. */
    private fun stats(): Rows? {
        val lines = Stats.tab.section("Stats")?.lines ?: return null
        return Rows(lines.take(STAT_ROWS).map(Row::of), statWidth())
    }

    private fun statWidth() = ((STAT_WIDTH - 6) / small).toInt()

    override fun init() {
        super.init()
        for (i in hidden) move(i, AWAY, AWAY)
    }

    private fun move(index: Int, x: Int, y: Int) {
        val slot = menu.slots[index] as SlotAccessor
        slot.`geode$x`(x)
        slot.`geode$y`(y)
    }

    override fun removed() {
        for (i in hidden) move(i, places[i].first, places[i].second)
        super.removed()
    }

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        extractTransparentBackground(graphics)
        clicks.draw(mouseX, mouseY) {
            val canvas = Canvas(graphics, font, minecraft.window.guiScale, delta)
            canvas.at(leftPos.toFloat(), topPos.toFloat()) {
                if (isLight) canvas.light() else canvas.dark()
                canvas.equipment()
                canvas.stats()
                canvas.pins()
            }
            InventoryScreen.extractEntityInInventoryFollowsMouse(
                graphics,
                leftPos + 26,
                topPos + 8,
                leftPos + 75,
                topPos + 78,
                30,
                0.0625f,
                mouseX.toFloat(),
                mouseY.toFloat(),
                player,
            )
            canvas.buttons()
            with(side) { canvas.draw(leftPos, topPos, hoveredSlot?.item) }
        }
    }

    private fun Canvas.picture(x: Int, y: Int, fromX: Int, fromY: Int, width: Int, height: Int) = graphics.blit(
        RenderPipelines.GUI_TEXTURED,
        INVENTORY_LOCATION,
        x,
        y,
        fromX.toFloat(),
        fromY.toFloat(),
        width,
        height,
        256,
        256,
    )

    private fun Canvas.light() {
        picture(0, 0, 0, 0, imageWidth, SLOTS - 4)
        // An empty part of the same picture, as often as it takes, and then its lower edge.
        for (y in SLOTS - 4 until imageHeight - 4 step 4) picture(0, y, 0, 79, imageWidth, 4)
        picture(0, imageHeight - 4, 0, SLOTS - 4, imageWidth, 4)
        for (pin in below.pins) picture(pin.x - 1, pin.y - 1, 7, 83, 18, 18)
        for (i in 0 until 4) picture(EQUIPMENT - 1, 7 + i * 18, 7, 83, 18, 18)
        if (stats == null) return
        // An empty part of the same picture covers the grid, so it fits any resource pack.
        for (y in 0 until 4) for (x in 0 until 2) picture(97 + x * 36, 7 + y * 17, 98, 62, 36, 17)
    }

    private fun Canvas.dark() {
        tile(imageWidth, imageHeight, Theme.panel)
        at(25f, 7f) { tile(51, 72, Theme.meter, Theme.cardEdge, cut = 1) }
        for (slot in menu.slots) if (slot.x >= 0) spot(slot.x, slot.y, 16, 16, Theme.selected)
        for (i in 0 until 4) spot(EQUIPMENT, 8 + i * 18, 16, 16, Theme.selected)
        for (pin in below.pins) spot(pin.x, pin.y, 16, 16, Theme.slot)
    }

    private fun Canvas.equipment() {
        for (i in 0 until 4) {
            val y = 8 + i * 18
            val isOver = over(leftPos + EQUIPMENT, topPos + y, 16, 16)
            Worn.items.getOrNull(i)?.takeIf { !it.isEmpty }?.let { stack ->
                worn[i].draw(graphics, stack, EQUIPMENT, y)
                if (isOver) graphics.setTooltipForNextFrame(font, stack, mouseX, mouseY)
            }
            if (isOver) light(EQUIPMENT, y)
        }
    }

    /** Your stats, and below them your pet; each opens its own menu. */
    private fun Canvas.stats() {
        val stats = stats ?: return
        val split = if (pet == null) STAT_HEIGHT else (stats.height * small).toInt() + 4
        val isOver = over(leftPos + STATS, topPos + 7, STAT_WIDTH, STAT_HEIGHT)
        at(STATS.toFloat(), 7f) {
            // The colours of the text need the dark, also on the picture of the game.
            val edge = if (isOver) Theme.selectedTop else Theme.cardEdge
            tile(STAT_WIDTH, STAT_HEIGHT, if (isLight) BLACK else Theme.slot, edge, cut = 1)
            at(3f, 4f, small) { stats.draw(this, 0, 0) }
            pet?.let { rows ->
                fill(3, split, STAT_WIDTH - 6, 1, Theme.cardEdge)
                at(3f, split + 4f, small) { rows.draw(this, 0, 0) }
            }
        }
        spot(leftPos + STATS, topPos + 7, STAT_WIDTH, split) { Chats.send("/stats") }
        if (pet != null) {
            spot(leftPos + STATS, topPos + 7 + split, STAT_WIDTH, STAT_HEIGHT - split) { Chats.send("/pets") }
        }
    }

    private fun Canvas.pins() {
        for (pin in below.pins) {
            val isOver = over(leftPos + pin.x, topPos + pin.y, 16, 16)
            pin.picture.draw(graphics, pin.stack, pin.x, pin.y)
            if (isOver) {
                light(pin.x, pin.y)
                graphics.setTooltipForNextFrame(font, pin.name, mouseX, mouseY)
            }
            spot(leftPos + pin.x, topPos + pin.y, 16, 16) { Chats.send("/warp ${pin.warp.word}") }
        }
    }

    private fun Canvas.buttons() {
        for (i in 0 until 4) spot(leftPos + EQUIPMENT, topPos + 8 + i * 18, 16, 16) { Chats.send("/equipment") }
        for (link in below.links) {
            val y = topPos + below.top + link.cell.line * (Below.HEIGHT + Below.GAP)
            // The letters are light, so they need something dark behind them.
            if (isLight) fill(leftPos + 8 + link.cell.x, y + 1, link.cell.width - 2, Below.HEIGHT - 2, BLACK)
            button(link.name, leftPos + 7 + link.cell.x, y, link.cell.width, Below.HEIGHT) { Chats.send(link.command) }
        }
    }

    private fun Canvas.light(x: Int, y: Int) = if (isLight) {
        fill(x, y, 16, 16, LIGHT)
    } else {
        at(x - 1f, y - 1f) { tile(18, 18, Theme.selected, Theme.selectedTop, Theme.selectedBottom, cut = 1) }
    }

    override fun extractLabels(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        if (stats == null) graphics.text(font, title, 97, 8, if (isLight) LABEL else Theme.text, !isLight)
    }

    override fun extractSlots(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        for (slot in menu.slots) if (slot.x >= 0) extractSlot(graphics, slot, mouseX, mouseY)
        hoveredSlot?.let { Canvas(graphics, font, 1, 0f).light(it.x, it.y) }
    }

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean) =
        (event.button() == 1 && menu.carried.isEmpty && clicks.click(event.x().toInt(), event.y().toInt())) ||
            super.mouseClicked(event, isDouble)

    companion object {
        /** How far down the slots of the game go. */
        const val SLOTS = 166
        private const val AWAY = -1000
        private const val EQUIPMENT = 77
        private const val STATS = 97
        private const val SMALL = 0.67f
        private const val STAT_WIDTH = 73
        private const val STAT_HEIGHT = 72
        private const val STAT_ROWS = 6
        private const val OFF_HAND = 45
        private const val BLACK = 0xFF000000.toInt()
        private const val LIGHT = 0x80FFFFFF.toInt()
        private const val LABEL = 0xFF404040.toInt()
        private val CRAFT = (0..4).toSet()
    }
}
