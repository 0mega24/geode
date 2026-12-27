package dev.omega24.geode.module.menu

import dev.omega24.geode.core.pairs
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Icons
import dev.omega24.geode.game.OwnSlots
import dev.omega24.geode.game.SidebarLine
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
import dev.omega24.geode.hud.back
import dev.omega24.geode.hud.cell
import dev.omega24.geode.hud.light
import dev.omega24.geode.hud.row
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

/**
 * The warps and your buttons. Below the slots stand a row of warps and then the buttons with their names. With a [side]
 * the buttons are lines there, and everything else is a picture in the free room beside you.
 */
class Extras(style: Style, val side: Boolean, private val hasRoom: Boolean, stats: Int) {
    /** A picture that sends a command. [x] and [y] count from the corner of the slots of the game. */
    class Pin(val stack: ItemStack, title: String, val command: String, val x: Int, val y: Int) {
        val picture = ItemPicture()
        val name: Component = Component.literal(title)
    }

    /** A button with a name. [y] counts as for a [Pin]. */
    class Link(val name: String, val command: String, val x: Int, val y: Int, val width: Int) {
        val picture = ItemPicture()
        val stack = Icons.of(command)
    }

    private val game = Minecraft.getInstance()
    private val warps = style
        .warps()
        .split(',')
        .mapNotNull { word -> Warps.entries.firstOrNull { it.word == word.trim() } }
    private val room = game.window.guiScaledHeight - Bag.SLOTS - Bag.HEAD - 2 * Hud.STRIP_HEIGHT
    private val buttons = pairs(style.buttons())
    val pins: List<Pin>
    val links: List<Link>
    val height: Int

    init {
        val row = if (room < ROW) emptyList() else warps.take(9)
        if (side) {
            val y = 7 + stats
            val lines = buttons.take((Bag.SLOTS - 7 - y + GAP) / (HEIGHT + GAP))
            links = lines.mapIndexed { i, (name, command) ->
                Link(name, command, Bag.SIDE, y + i * (HEIGHT + GAP), Bag.SIDE_WIDTH)
            }
            val rest = buttons.drop(lines.size)
            pins = if (hasRoom) {
                free(warps.map(::pin) + rest.map(::pin), 8)
            } else {
                row.mapIndexed { i, warp -> pin(warp)(8 + i * 18, Bag.SLOTS + 1) }
            }
            height = Bag.SLOTS + if (hasRoom || row.isEmpty()) 0 else ROW
        } else {
            val small = if (hasRoom) free(buttons.map(::pin), Bag.FREE_Y) else emptyList()
            pins = row.mapIndexed { i, warp -> pin(warp)(8 + i * 18, Bag.SLOTS + 1) } + small
            val top = Bag.SLOTS + if (row.isEmpty()) 0 else ROW
            val rest = buttons.drop(small.size)
            val cells = flow(rest.map { game.font.width(it.first) + 8 }, 162, GAP)
            val most = (room - (top - Bag.SLOTS)) / (HEIGHT + GAP)
            links = rest
                .zip(cells) { (name, command), cell ->
                    Link(name, command, 7 + cell.x, top + cell.line * (HEIGHT + GAP), cell.width)
                }.filter { (it.y - top) / (HEIGHT + GAP) < most }
            height = links.lastOrNull()?.let { it.y + HEIGHT + GAP + 5 } ?: top
        }
    }

    private fun pin(warp: Warps) = { x: Int, y: Int ->
        Pin(ItemStack(warp.icon()), "Warp to ${warp.title}", "/warp ${warp.word}", x, y)
    }

    private fun pin(button: Pair<String, String>) = { x: Int, y: Int ->
        Pin(Icons.of(button.second), button.first, button.second, x, y)
    }

    /** As many as fit where the crafting grid was. */
    private fun free(all: List<(Int, Int) -> Pin>, top: Int) =
        all.take((80 - top) / 18 * 4).mapIndexed { i, pin -> pin(Bag.FREE + i % 4 * 18, top + i / 4 * 18) }

    private companion object {
        const val HEIGHT = 16
        const val GAP = 2
        const val ROW = 23
    }
}

/** What stands beside your items: your stats, your pet and the [Extras]. */
class Column private constructor(style: Style, val isBeside: Boolean) {
    private val game = Minecraft.getInstance()
    val small = game.window.guiScale.let { (it * SMALL).roundToInt().coerceAtLeast(1) / it.toFloat() }
    val stats = if (!isBeside && style.hasCraft()) null else stats(if (isBeside) MOST else FEW)
    val pet = if (isBeside) Cards.shortPet(Stats.tab).takeIf { it.isNotEmpty() }?.let(::rows) else null
    val hasGrid = style.hasCraft() || (!isBeside && stats == null)
    val purse = Stats.sidebar
        .firstOrNull { it.kind == SidebarLine.Kind.PURSE }
        ?.let { "§6${it.value} coins" }
        .orEmpty()
    val extras = Extras(style, isBeside, !hasGrid, listOfNotNull(stats, pet).sumOf { high(it) + 3 })

    /** The block "Stats" of the tab list, which you choose in Hypixel's `/widget`. */
    private fun stats(most: Int) = Stats.tab
        .section("Stats")
        ?.lines
        ?.take(most)
        ?.map(Row::of)
        ?.let(::rows)

    private fun rows(rows: List<Row>) =
        Rows(rows, ((if (isBeside) Bag.SIDE_WIDTH else Bag.FREE_WIDTH) / small).toInt())

    fun high(rows: Rows) = (rows.height * small).roundToInt()

    companion object {
        private const val SMALL = 0.67f
        private const val MOST = 7
        private const val FEW = 4

        /** The picture of the game has no room beside it. */
        fun of(style: Style, isLight: Boolean) = Column(style, !isLight && style.bagStats() == "beside")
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
    private val column: Column = Column.of(style, isLight),
) : AbstractContainerScreen<InventoryMenu>(
        player.inventoryMenu,
        player.inventory,
        Component.translatable("container.crafting"),
        if (column.isBeside) SIDE + SIDE_WIDTH + 7 else 176,
        column.extras.height + if (isLight) 0 else HEAD,
    ),
    Clickable by clicks,
    OwnSlots {
    private val places = menu.slots.map { it.x to it.y }
    private val side = Side(style)
    private val worn = List(4) { ItemPicture() }
    private val head = if (isLight) 0 else HEAD
    private val top get() = topPos + head
    private val extras = column.extras
    private val hidden = if (column.hasGrid) setOf(OFF_HAND) else CRAFT + OFF_HAND

    override fun init() {
        super.init()
        places.forEachIndexed { i, (x, y) -> if (i in hidden) move(i, AWAY, AWAY) else move(i, x, y + head) }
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
            if (!isLight) canvas.at(leftPos.toFloat(), topPos.toFloat()) { canvas.head() }
            canvas.at(leftPos.toFloat(), top.toFloat()) {
                if (isLight) canvas.vanilla() else canvas.dark()
                canvas.equipment()
                canvas.stats()
                canvas.pins()
            }
            InventoryScreen.extractEntityInInventoryFollowsMouse(
                graphics,
                leftPos + 26,
                top + 8,
                leftPos + 75,
                top + 78,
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

    private fun Canvas.vanilla() {
        picture(0, 0, 0, 0, imageWidth, SLOTS - 4)
        // An empty part of the same picture, as often as it takes, and then its lower edge.
        for (y in SLOTS - 4 until imageHeight - 4 step 4) picture(0, y, 0, 79, imageWidth, 4)
        picture(0, imageHeight - 4, 0, SLOTS - 4, imageWidth, 4)
        for (pin in extras.pins) picture(pin.x - 1, pin.y - 1, 7, 83, 18, 18)
        for (i in 0 until 4) picture(EQUIPMENT - 1, 7 + i * 18, 7, 83, 18, 18)
        if (column.hasGrid) return
        // An empty part of the same picture covers the grid, so it fits any resource pack.
        for (y in 0 until 4) for (x in 0 until 2) picture(97 + x * 36, 7 + y * 17, 98, 62, 36, 17)
    }

    private fun Canvas.head() {
        back(imageWidth, imageHeight)
        text("Inventory", 8, 7)
        textRight(Theme.paint(column.purse), imageWidth - 8, 7)
        if (column.isBeside) fill(SIDE - 5, HEAD + 7, 1, imageHeight - HEAD - 14, Theme.cardEdge)
    }

    private fun Canvas.dark() {
        at(25f, 7f) { tile(51, 72, Theme.meter, Theme.cardEdge, cut = 1) }
        for (slot in menu.slots) if (slot.x >= 0) cell(slot.x, slot.y - head)
        for (i in 0 until 4) cell(EQUIPMENT, 8 + i * 18)
        for (pin in extras.pins) cell(pin.x, pin.y)
    }

    private fun Canvas.equipment() {
        for (i in 0 until 4) {
            val y = 8 + i * 18
            val isOver = over(leftPos + EQUIPMENT, top + y, 16, 16)
            Worn.items.getOrNull(i)?.takeIf { !it.isEmpty }?.let { stack ->
                worn[i].draw(graphics, stack, EQUIPMENT, y)
                if (isOver) graphics.setTooltipForNextFrame(font, stack, mouseX, mouseY)
            }
            if (isOver) shine(EQUIPMENT, y)
        }
    }

    /** Your stats, and below them your pet; each opens its own menu. */
    private fun Canvas.stats() {
        val (x, width) = if (column.isBeside) SIDE to SIDE_WIDTH else FREE to FREE_WIDTH
        val stats = column.stats ?: return
        val height = column.high(stats)
        // The colours of the text need the dark, also on the picture of the game.
        if (isLight) at(x - 2f, 7f) { tile(width + 2, height + 2, BLACK, cut = 1) }
        if (over(leftPos + x, top + 7, width, height)) spot(x - 2, 6, width + 4, height + 2, Theme.selected)
        at(x.toFloat(), 8f, column.small) { stats.draw(this, 0, 0) }
        spot(leftPos + x, top + 7, width, height) { Chats.send("/stats") }
        val pet = column.pet ?: return
        val y = 8 + height + 2
        if (over(leftPos + x, top + y, width, column.high(pet))) {
            spot(x - 2, y - 2, width + 4, column.high(pet) + 2, Theme.selected)
        }
        at(x.toFloat(), y.toFloat(), column.small) { pet.draw(this, 0, 0) }
        spot(leftPos + x, top + y, width, column.high(pet)) { Chats.send("/pets") }
    }

    private fun Canvas.pins() {
        for (pin in extras.pins) {
            val isOver = over(leftPos + pin.x, top + pin.y, 16, 16)
            pin.picture.draw(graphics, pin.stack, pin.x, pin.y)
            if (isOver) {
                shine(pin.x, pin.y)
                graphics.setTooltipForNextFrame(font, pin.name, mouseX, mouseY)
            }
            spot(leftPos + pin.x, top + pin.y, 16, 16) { Chats.send(pin.command) }
        }
    }

    private fun Canvas.buttons() {
        for (i in 0 until 4) spot(leftPos + EQUIPMENT, top + 8 + i * 18, 16, 16) { Chats.send("/equipment") }
        for (link in extras.links) {
            val (x, y) = leftPos + link.x to top + link.y
            if (column.isBeside) {
                at(x.toFloat(), y.toFloat()) {
                    row(link.width, 16, over(x, y, link.width, 16))
                    at(2f, 2f, 0.75f) { link.picture.draw(graphics, link.stack, 0, 0) }
                    text(link.name, 18, 4)
                }
                spot(x, y, link.width, 16) { Chats.send(link.command) }
            } else {
                // The letters are light, so they need something dark behind them.
                if (isLight) fill(x + 1, y + 1, link.width - 2, 14, BLACK)
                button(link.name, x, y, link.width, 16) { Chats.send(link.command) }
            }
        }
    }

    private fun Canvas.shine(x: Int, y: Int) = if (isLight) {
        fill(x, y, 16, 16, LIGHT)
    } else {
        light(x, y)
    }

    override fun extractLabels(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        if (column.hasGrid) graphics.text(font, title, 97, 8 + head, if (isLight) LABEL else Theme.text, !isLight)
    }

    override fun extractSlots(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        for (slot in menu.slots) if (slot.x >= 0) extractSlot(graphics, slot, mouseX, mouseY)
        hoveredSlot?.let { Canvas(graphics, font, 1, 0f).shine(it.x, it.y) }
    }

    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean) =
        (event.button() == 1 && menu.carried.isEmpty && clicks.click(event.x().toInt(), event.y().toInt())) ||
            super.mouseClicked(event, isDouble)

    companion object {
        /** How far down the slots of the game go. */
        const val SLOTS = 166

        /** The headline above them. */
        const val HEAD = 14

        /** The room where the crafting grid was, and below the four stats that stand there. */
        const val FREE = 98
        const val FREE_Y = 44
        const val FREE_WIDTH = 72

        /** The column beside the slots. */
        const val SIDE = 184
        const val SIDE_WIDTH = 86
        private const val AWAY = -1000
        private const val EQUIPMENT = 77
        private const val OFF_HAND = 45
        private const val BLACK = 0xFF000000.toInt()
        private const val LIGHT = 0x80FFFFFF.toInt()
        private const val LABEL = 0xFF404040.toInt()
        private val CRAFT = (0..4).toSet()
    }
}
