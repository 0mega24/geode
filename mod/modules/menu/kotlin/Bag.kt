package dev.omega24.geode.module.menu

import dev.omega24.geode.core.Setting
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.OwnSlots
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.WornEquipment
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.around
import dev.omega24.geode.mixin.MenuSizeAccessor
import dev.omega24.geode.mixin.SlotAccessor
import dev.omega24.geode.ui.Clickable
import dev.omega24.geode.ui.Clicks
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.MenuPage
import dev.omega24.geode.ui.components.PageButton
import dev.omega24.geode.ui.components.PageFit
import dev.omega24.geode.ui.components.Placed
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.Rail
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.Tag
import dev.omega24.geode.ui.components.Window
import dev.omega24.geode.ui.components.controls
import dev.omega24.geode.ui.components.hole
import dev.omega24.geode.ui.components.itemTip
import dev.omega24.geode.ui.components.placed
import dev.omega24.geode.ui.components.slot
import dev.omega24.geode.ui.components.slots
import dev.omega24.geode.ui.components.tag
import dev.omega24.geode.ui.components.tags
import dev.omega24.geode.ui.components.wordTip
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.player.LocalPlayer
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.network.chat.Component
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/**
 * The inventory with every slot where the game has it, so it is never drawn smaller. Your equipment stands at the other
 * side of you. Your stats at the side and your buttons below fold away. [isLight] is the picture of the game.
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
    private val places = Menus.places(menu, player.inventory)
    private val hasGrid = style.hasCraft()
    private val hidden = if (hasGrid) setOf(OFF_HAND) else CRAFT + OFF_HAND
    private val quicks = Quicks(style)
    private val vitals = Vitals()
    private val where = Side(style)
    private val purse = ScreenTextReader.purse?.let { "§6$it coins" }.orEmpty()
    private var lines = emptyList<List<Tag>>()
    private var page = page()

    override val spare get() = page.spare
    override val isWide get() = width - page.right < LIST

    private fun page() = MenuPage(
        Rail(buttons = folds(), hasSpare = true),
        if (isLight) WIDE..WIDE else CARD..CARD,
        if (style.bagSide.value) ({ with(vitals) { content() } }) else null,
        fit = PageFit(fixed = HIGH + lines.size * PITCH, hasGround = !isLight),
    ) { if (isLight) field() else groups(headline("Inventory", purse), field()) }

    private fun folds() = listOfNotNull(
        fold(Items.WRITABLE_BOOK, "Stats at the side", style.bagSide),
        fold(Items.STONE_BUTTON, "Buttons below", style.strip).takeIf { lines.isNotEmpty() },
    )

    private fun fold(item: Item, title: String, isOpen: Setting<Boolean>) =
        PageButton(ItemStack(item), title, isOpen.value, {
            isOpen.value = !isOpen.value
            arrange()
        })

    override fun init() {
        super.init()
        val room = Hud.limit(width, height).height() - HIGH - MARGIN
        lines = quicks.buttons.chunked(if (style.hasNames()) NAMED else ROW).take(maxOf(0, room / PITCH))
        arrange()
    }

    private fun arrange() {
        page = page()
        page.arrange(font, width, height, minecraft.window.guiScale)
        fit()
    }

    /** The corner of the game's own picture, from which its slots count. */
    private fun fit() {
        val first = page.slots.getValue(FIRST)
        leftPos = first.left() - places[FIRST].first
        topPos = first.top() - places[FIRST].second
        val sizes = (this as AbstractContainerScreen<*>) as MenuSizeAccessor
        sizes.`geode$width`(page.right - leftPos)
        sizes.`geode$height`(page.card.bottom() - topPos)
        for (slot in hidden) move(slot, AWAY to AWAY)
    }

    private fun move(index: Int, to: Pair<Int, Int>) {
        val slot = menu.slots[index] as SlotAccessor
        slot.`geode$x`(to.first)
        slot.`geode$y`(to.second)
    }

    override fun removed() {
        for (slot in hidden) move(slot, places[slot])
        super.removed()
    }

    /** All that has to do with the slots, in the places of the game. In the dark look the hotbar begins it at the left. */
    private fun StyledComponents.field(): Box {
        val (left, top) = if (isLight) 0 to 0 else BAR_X to TOP
        val own =
            places.indices.filter { it !in hidden }.map { i -> part(places[i].first, places[i].second, slot(i) {}) }
        val gear = (0 until GEAR).map { i -> part(GEAR_X, TOP + i * PITCH, equipment(i)) }
        val you = part(YOU_X, TOP, hole(YOU, TALL, Window(::you)), YOU)
        val all = own + gear + listOfNotNull(you, links(), buttons())
        return placed(
            if (isLight) WIDE else BAR,
            (listOf(ground()) + all).map { Placed(it.x - left, it.y - top, it.wide, it.box) },
        )
    }

    private fun part(x: Int, y: Int, box: Box, wide: Int = SIDE) = Placed(x, y, wide, box)

    /** The picture of the game, or what lets the things in your hands stand out from what you only carry. */
    private fun StyledComponents.ground() = if (isLight) {
        part(0, 0, controls({ GAME }) { _, _ -> vanilla() }, WIDE)
    } else {
        part(
            BAR_X,
            BAR_Y,
            controls({ BAR_HIGH }) { _, wide -> tile(wide, BAR_HIGH, Theme.selected, Theme.cardEdge) },
            BAR,
        )
    }

    private fun StyledComponents.equipment(index: Int): Box {
        val stack = WornEquipment.items.getOrNull(index) ?: ItemStack.EMPTY
        return slot(stack, press = Press(itemTip(stack), click = { Chats.send("/equipment") }))
    }

    private fun StyledComponents.links() =
        quicks.beside.takeIf { it.isNotEmpty() }?.let { part(FREE_X, TOP, tags(it, Quicks.MOST), FREE) }

    private fun StyledComponents.buttons(): Placed? {
        if (lines.isEmpty() || !style.strip.value) return null
        val all = lines.flatten()
        val buttons = if (style.hasNames()) {
            grid(all.map { tag(it) }, NAMED)
        } else {
            slots(all.map { slot(it.stack, press = Press(wordTip(it.name), click = it.click)) }, ROW)
        }
        if (isLight) return part(0, GAME + GAP, card(buttons), WIDE)
        return if (style.hasNames()) {
            part(BAR_X, BELOW, buttons, BAR)
        } else {
            part(
                places[FIRST].first,
                BELOW,
                buttons,
                ROOM,
            )
        }
    }

    private fun you(graphics: GuiGraphicsExtractor, at: ScreenRectangle, mouseX: Int, mouseY: Int) =
        InventoryScreen.extractEntityInInventoryFollowsMouse(
            graphics,
            at.left(),
            at.top(),
            at.right(),
            at.bottom(),
            SIZE,
            LOW,
            mouseX.toFloat(),
            mouseY.toFloat(),
            player,
        )

    private fun Canvas.vanilla() {
        picture(ScreenRectangle(0, 0, WIDE, GAME), 0, 0)
        for (i in 0 until GEAR) picture(ScreenRectangle(GEAR_X - 1, TOP - 1 + i * PITCH, PITCH, PITCH), 7, 83)
        if (hasGrid) return
        // An empty part of the same picture covers the grid, so it fits any resource pack.
        for (y in 0 until 4) for (x in 0 until 2) picture(ScreenRectangle(97 + x * 36, 7 + y * 17, 36, 17), 98, 62)
        // The letters there are light.
        if (quicks.beside.isNotEmpty()) fill(FREE_X, TOP, FREE, TALL, Theme.panel or BLACK)
    }

    private fun Canvas.picture(at: ScreenRectangle, fromX: Int, fromY: Int) = graphics.blit(
        RenderPipelines.GUI_TEXTURED,
        INVENTORY_LOCATION,
        at.left(),
        at.top(),
        fromX.toFloat(),
        fromY.toFloat(),
        at.width(),
        at.height(),
        256,
        256,
    )

    override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        if (page.arrange(font, width, height, minecraft.window.guiScale)) fit()
        graphics.around(page.hole) { extractTransparentBackground(graphics) }
        clicks.draw(mouseX, mouseY) {
            val canvas = Canvas(graphics, font, minecraft.window.guiScale, delta)
            page.draw(canvas, this)
            with(where) { canvas.draw(page.left, page.card.top(), hoveredSlot?.item) }
        }
    }

    override fun extractLabels(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        if (hasGrid) graphics.text(font, title, FREE_X, TOP, if (isLight) LABEL else Theme.text, !isLight)
    }

    override fun extractSlots(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        for (slot in menu.slots) if (slot.x >= 0) extractSlot(graphics, slot, mouseX, mouseY)
    }

    /** With an item on the mouse a button does nothing: the game would throw it away when the screen changes. */
    override fun mouseClicked(event: MouseButtonEvent, isDouble: Boolean): Boolean {
        val (x, y) = event.x().toInt() to event.y().toInt()
        if (event.button() != 1 || !clicks.has(x, y)) return super.mouseClicked(event, isDouble)
        return !menu.carried.isEmpty || clicks.click(x, y)
    }

    /** A click beside it drops what you hold, but not one on the card or on a button. */
    override fun hasClickedOutside(x: Double, y: Double, left: Int, top: Int) =
        !page.card.containsPoint(x.toInt(), y.toInt()) && !clicks.has(x.toInt(), y.toInt()) &&
            super.hasClickedOutside(x, y, left, top)

    private companion object {
        /** The picture of the game, and a card around what is in it. */
        const val WIDE = 176
        const val GAME = 166
        const val CARD = 178

        /** All but the buttons, and the page's margin at the top and the bottom. */
        const val HIGH = 183
        const val MARGIN = 8

        const val SIDE = 16
        const val PITCH = 18
        const val GAP = 4
        const val TOP = 8
        const val TALL = 70

        /** What the hotbar stands on, with the slots 2 pixels inside. */
        const val BAR_X = 6
        const val BAR_Y = 140
        const val BAR = 164
        const val BAR_HIGH = 20
        const val BELOW = BAR_Y + BAR_HIGH + GAP

        const val YOU_X = 26
        const val YOU = 49
        const val SIZE = 30
        const val LOW = 0.0625f
        const val GEAR = 4
        const val GEAR_X = 77

        /** Where the crafting grid was. */
        const val FREE_X = 97
        const val FREE = 73

        /** Buttons in a row: as many as slots, or fewer with their names. */
        const val ROW = 9
        const val NAMED = 3
        const val ROOM = 160

        /** With less beside it the item list goes. */
        const val LIST = 72
        const val AWAY = -1000

        /** The first slot of what you carry. */
        const val FIRST = 9
        const val OFF_HAND = 45
        const val BLACK = 0xFF000000.toInt()
        const val LABEL = 0xFF404040.toInt()
        val CRAFT = (0..4).toSet()
    }
}
