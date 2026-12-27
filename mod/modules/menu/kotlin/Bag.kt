package dev.omega24.geode.module.menu

import dev.omega24.geode.core.pairs
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.OwnSlots
import dev.omega24.geode.game.Stats
import dev.omega24.geode.game.Worn
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Row
import dev.omega24.geode.hud.Rows
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.mixin.SlotAccessor
import dev.omega24.geode.ui.Clickable
import dev.omega24.geode.ui.Clicks
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.player.LocalPlayer
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.network.chat.Component
import net.minecraft.world.inventory.InventoryMenu
import kotlin.math.roundToInt

/**
 * The inventory of the game with every slot in its place. Your equipment stands at the other side of you, your stats
 * where the crafting grid was, and a few buttons hang below. [isLight] is the picture of the game.
 */
class Bag(
    private val style: Style,
    private val isLight: Boolean,
    private val player: LocalPlayer,
    private val clicks: Clicks = Clicks(),
) : AbstractContainerScreen<InventoryMenu>(
        player.inventoryMenu,
        player.inventory,
        Component.translatable("container.crafting"),
    ),
    Clickable by clicks,
    OwnSlots {
    private val places = menu.slots.map { it.x to it.y }
    private val side = Side(style)
    private val worn = List(4) { ItemPicture() }
    private val links = pairs(style.buttons()).take(MOST)
    private val small = minecraft.window.guiScale.let { (it * SMALL).roundToInt().coerceAtLeast(1) / it.toFloat() }
    private val stats = if (style.hasCraft()) null else stats()
    private val hidden = if (stats == null) setOf(OFF_HAND) else CRAFT + OFF_HAND

    /** The block "Stats" of the tab list, which you choose in Hypixel's `/widget`. */
    private fun stats(): Rows? {
        val lines = Stats.tab.section("Stats")?.lines ?: return null
        return Rows(lines.take(STAT_ROWS).map(Row::of), (STAT_WIDTH / small).toInt())
    }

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
        picture(0, 0, 0, 0, imageWidth, imageHeight)
        for (i in 0 until 4) picture(EQUIPMENT - 1, 7 + i * 18, 7, 83, 18, 18)
        if (stats == null) return
        // An empty part of the same picture covers the grid, so it fits any resource pack.
        for (y in 0 until 4) for (x in 0 until 2) picture(97 + x * 36, 7 + y * 17, 98, 62, 36, 17)
        // A dark field like the one behind you, so that the colours can be read.
        fill(97, 7, 73, 72, BLACK)
    }

    private fun Canvas.dark() {
        tile(imageWidth, imageHeight, Theme.panel)
        spot(26, 8, 49, 70, Theme.meter)
        for (slot in menu.slots) if (slot.x >= 0) spot(slot.x, slot.y, 16, 16, Theme.selected)
        for (i in 0 until 4) spot(EQUIPMENT, 8 + i * 18, 16, 16, Theme.selected)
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

    private fun Canvas.stats() = at(STATS.toFloat(), 11f, small) { stats?.draw(this, 0, 0) }

    private fun Canvas.buttons() {
        for (i in 0 until 4) spot(leftPos + EQUIPMENT, topPos + 8 + i * 18, 16, 16) { Chats.send("/equipment") }
        if (stats != null) spot(leftPos + STATS, topPos + 8, STAT_WIDTH, 70) { Chats.send("/stats") }
        if (links.isEmpty()) return
        val spare = (imageWidth + 2 - links.sumOf { font.width(it.first) + 2 }) / links.size
        var x = leftPos
        for ((name, command) in links) {
            val width = font.width(name) + spare
            button(name, x, topPos + imageHeight + 2, width, 16) { Chats.send(command) }
            x += width + 2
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

    private companion object {
        const val MOST = 4
        const val AWAY = -1000
        const val EQUIPMENT = 77
        const val STATS = 100
        const val SMALL = 0.67f
        const val STAT_WIDTH = 68
        const val STAT_ROWS = 8
        const val OFF_HAND = 45
        const val BLACK = 0xFF000000.toInt()
        const val LIGHT = 0x80FFFFFF.toInt()
        const val LABEL = 0xFF404040.toInt()
        val CRAFT = (0..4).toSet()
    }
}
