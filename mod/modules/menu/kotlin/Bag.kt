package dev.omega24.geode.module.menu

import dev.omega24.geode.core.Dates
import dev.omega24.geode.core.pairs
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Icons
import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.OwnSlots
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.SidebarLine
import dev.omega24.geode.game.TabList
import dev.omega24.geode.game.Times
import dev.omega24.geode.game.WornEquipment
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.CardRows
import dev.omega24.geode.hud.Cards
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.MenuTheme
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.around
import dev.omega24.geode.hud.back
import dev.omega24.geode.hud.cell
import dev.omega24.geode.hud.light
import dev.omega24.geode.hud.row
import dev.omega24.geode.hud.window
import dev.omega24.geode.mixin.SlotAccessor
import dev.omega24.geode.ui.Clickable
import dev.omega24.geode.ui.Clicks
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.player.LocalPlayer
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.network.chat.Component
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.item.ItemStack

/** A menu that you open from the inventory. [tree] is the slot in it that you want, on which the mouse then stands. */
private class Jump(val name: String, val command: String, val picture: String = command, val tree: Int? = null)

/** Jumps or loadouts where the crafting grid was, and your buttons in a strip of their own below the slots. */
class Extras(style: Style) {
    /** A button with a picture. [x] and [y] count from the corner of the slots of the game. */
    class Link(
        val name: String,
        val stack: ItemStack,
        val x: Int,
        val y: Int,
        val isWorn: Boolean = false,
        val high: Int = 16,
        val run: () -> Unit,
    ) {
        val picture = ItemPicture()
        val title: Component = Component.literal(name)
    }

    private val free = Minecraft.getInstance().window.guiScaledHeight - Bag.SLOTS - Bag.HEAD - 2 * Hud.STRIP_HEIGHT
    private val hasSide = style.hasQuick() && !style.hasCraft()
    private val jumps = if (hasSide && style.beside() == "jumps") jumps(style.jumps()) else emptyList()

    // What stands at the right already is not here a second time.
    private val buttons = if (!style.hasQuick()) {
        emptyList()
    } else {
        pairs(style.buttons()).filter { (_, command) -> jumps.none { it.tree == null && it.command == command } }
    }
    private val hasNames = style.hasNames()
    private val perLine = if (hasNames) NAMED else LINE
    private val lines = buttons.chunked(perLine).take((free - STRIP + 18) / 18)

    /** How wide a button is. */
    val wide = if (hasNames) NAMED_WIDTH else 16
    val links = lines.flatMapIndexed { line, all ->
        if (hasNames) {
            return@flatMapIndexed all.mapIndexed { i, (name, command) ->
                val x = 7 + i * (NAMED_WIDTH + 1)
                Link(name, Icons.of(command), x, TOP + 4 + line * 18) { Chats.send(command) }
            }
        }
        // A few stand further apart, so the strip is always full.
        val step = if (all.size == LINE) 18f else 144f / maxOf(1, all.size - 1)
        all.mapIndexed { i, (name, command) ->
            val x = 8 + if (all.size > LINE / 2) (i * step).toInt() else i * 20
            Link(name, Icons.of(command), x, TOP + 4 + line * 18) { Chats.send(command) }
        }
    }
    val hasStrip = lines.isNotEmpty()
    private val whole = if (hasStrip) STRIP + (lines.size - 1) * 18 else 0
    val strip = if (style.strip.value) whole else 0

    /** With the strip, also while it is folded, so the slots do not jump when you fold it. */
    val room = Bag.SLOTS + if (hasStrip) TOP - Bag.SLOTS + whole else 0
    val height = Bag.SLOTS + if (strip == 0) 0 else TOP - Bag.SLOTS + strip
    val beside = when {
        jumps.isNotEmpty() -> links(style)
        hasSide && style.beside() == "loadouts" -> sets(style)
        else -> emptyList()
    }

    /** The jumps in your order. More than four are lines of small text, as high as the player beside them. */
    private fun jumps(names: String) = names
        .split(',')
        .mapNotNull { name -> JUMPS.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) } }
        .distinct()

    private fun links(style: Style): List<Link> {
        val isSmall = jumps.size > SETS
        return jumps.mapIndexed { i, jump ->
            val y = if (isSmall) 7 + PAD + i * LOW else 7 + i * PITCH
            Link(jump.name, Icons.of(jump.picture), Bag.FREE, y, high = if (isSmall) LOW else PITCH - 1) {
                if (Chats.send(jump.command) && jump.tree != null) style.outfits.wanted = -jump.tree
            }
        }
    }

    private fun sets(style: Style): List<Link> {
        val all = style.outfits.cards
            .sortedBy { !style.pins.isPinned(Outfits.LOADOUTS, it.number) }
            .take(SETS)
            .map { card ->
                val name = style.pins.name(Outfits.LOADOUTS, card.number) ?: card.stack.plainName
                Triple(name, card.stack, card)
            }
        // Their names are known once you had the menu open.
        if (all.isEmpty()) return listOf(set("Loadouts", Icons.of(OPEN), 0, false) { Chats.send(OPEN) })
        return all.mapIndexed { i, (name, stack, card) ->
            // One press is one command; the click in the menu is yours, and the menu shows where.
            set(name, stack, i, card.isWorn) { if (Chats.send(OPEN)) style.outfits.wanted = card.number }
        }
    }

    private fun set(name: String, stack: ItemStack, line: Int, isWorn: Boolean, run: () -> Unit) =
        Link(name, stack, Bag.FREE, 7 + line * PITCH, isWorn, PITCH - 1, run)

    companion object {
        const val TOP = Bag.SLOTS + 4
        private const val STRIP = 24
        private const val LINE = 9
        private const val SETS = 4

        /** With names there is room for so many. */
        private const val NAMED = 3
        private const val NAMED_WIDTH = 53
        private const val OPEN = "/loadout"

        /** From one line at the right to the next. */
        private const val PITCH = 18
        const val LOW = 8

        /** Above the first and below the last small line. Eight of them and this are as high as the player. */
        const val PAD = 4

        // Each was seen to open its menu in a recording. The trees have no command of their own there.
        private val JUMPS = listOf(
            Jump("Stats", "/stats"),
            Jump("Pets", "/pets"),
            Jump("Wardrobe", "/wd", "/wardrobe"),
            Jump("Equipment", "/equipment"),
            Jump("HotM loadout", OPEN, "/hotm", Loadouts.HOTM),
            Jump("HotF loadout", OPEN, "/hotf", Loadouts.HOTF),
            Jump("Loadouts", OPEN),
            Jump("Storage", "/storage"),
        )

        /** All of them, as the setting has them. */
        val NAMES = JUMPS.map { it.name }
        val ALL = NAMES.joinToString()
    }
}

/** Your stats as you saw them last, in the tab list of another island or in the menu of slot 9. */
object SeenStats {
    var rows = emptyList<CardRow>()
        private set
    var at = 0L
        private set

    fun read(tab: TabList) = tab
        .section("Stats")
        ?.lines
        .orEmpty()
        .map(CardRow::of)
        .let(::keep)

    fun read(menu: List<ItemStack>) {
        val lore = menu.firstOrNull { it.plainName == "Stats & Equipment" }?.lore ?: return
        keep(Notes.stats(lore).map { (name, value) -> CardRow("§f$name", "§b$value") })
    }

    private fun keep(new: List<CardRow>) {
        if (new.isEmpty()) return
        rows = new
        at = Dates.now()
    }
}

/** Your stats and your pet beside the slots. It is as wide as its longest line, so no text can lie on another one. */
class Column private constructor(rows: List<CardRow>, private val petRows: List<CardRow>, val command: String) {
    val width = CardRows.wish(rows + petRows).coerceIn(LEAST, MOST)
    val pet = petRows.takeIf { it.isNotEmpty() }?.let { CardRows(it, width) }

    /** As many as there is room for. */
    val stats = CardRows(rows.take((ROOM - (pet?.let { it.height + 8 } ?: 0)) / CardRow.LINE), width)

    companion object {
        private const val LEAST = 84
        private const val MOST = 140
        private const val ROOM = Bag.SLOTS - 16

        /** The menu of slot 9 has them too, so nobody has to change the tab list. */
        private val HINT =
            listOf("§fStats", "§7Open the SkyBlock", "§7menu once, then", "§7they stand here").map { CardRow(it) }

        /** The block "Stats" of the tab list, which you choose in Hypixel's `/widget`. */
        fun read(): Column {
            val stats = ScreenTextReader.tab
                .section("Stats")
                ?.lines
                .orEmpty()
                .map(CardRow::of)
            val pet = Cards.shortPet(ScreenTextReader.tab)
            if (stats.isNotEmpty()) return Column(stats, pet, "/stats")
            // Hypixel has one tab list for each island, and a full one leaves the stats out even when they are on.
            val seen = SeenStats.rows
            if (seen.isEmpty()) return Column(HINT, pet, "/sbmenu")
            val age = Times.write((Dates.now() - SeenStats.at) / 60_000 * 60_000)
            return Column(seen + CardRow("§8seen", if (age == "0s") "§8just now" else "§8$age ago"), pet, "/stats")
        }
    }
}

/**
 * The inventory of the game with every slot in its place. Your equipment stands at the other side of you, your stats
 * and your pet in a side bar that folds away; then it is as wide as in the game. [isLight] is the picture of the game.
 */
class Bag(
    private val style: Style,
    private val isLight: Boolean,
    private val player: LocalPlayer,
    private val clicks: Clicks = Clicks(),
    all: Column = Column.read(),
    private val column: Column? = all.takeIf { style.bagSide.value },
    private val extras: Extras = Extras(style),
) : AbstractContainerScreen<InventoryMenu>(
        player.inventoryMenu,
        player.inventory,
        Component.translatable("container.crafting"),
        when {
            column != null -> SIDE + column.width + 7
            isLight -> 176 + 2 + FOLD
            else -> 176
        },
        extras.height + if (isLight) 0 else HEAD,
    ),
    Clickable by clicks,
    OwnSlots {
    private val places = Menus.places(menu, player.inventory)
    private val side = Side(style)
    private val worn = List(4) { ItemPicture() }
    private val head = if (isLight) 0 else HEAD
    private val top get() = topPos + head
    private val hasGrid = style.hasCraft()
    private val purse = ScreenTextReader.sidebar
        .firstOrNull { it.kind == SidebarLine.SidebarLineKind.PURSE }
        ?.let { "§6${it.value} coins" }
        .orEmpty()
    private val headline =
        CardRows(listOf(CardRow("§fInventory", purse)), imageWidth - 19 - FOLD * if (extras.hasStrip) 2 else 1)
    private val hidden = if (hasGrid) setOf(OFF_HAND) else CRAFT + OFF_HAND

    override fun init() {
        super.init()
        topPos = (height - extras.room - head) / 2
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
        graphics.around(HOLE, leftPos, top) { extractTransparentBackground(graphics) }
        clicks.draw(mouseX, mouseY) {
            val canvas = Canvas(graphics, font, minecraft.window.guiScale, delta)
            if (!isLight) canvas.at(leftPos.toFloat(), topPos.toFloat()) { canvas.head() }
            canvas.at(leftPos.toFloat(), top.toFloat()) {
                if (isLight) canvas.vanilla() else canvas.dark()
                canvas.equipment()
                canvas.beside()
                canvas.strip()
                column?.let { canvas.stats(it) }
            }
            InventoryScreen.extractEntityInInventoryFollowsMouse(
                graphics,
                leftPos + HOLE.left(),
                top + HOLE.top(),
                leftPos + HOLE.right(),
                top + HOLE.bottom(),
                30,
                0.0625f,
                mouseX.toFloat(),
                mouseY.toFloat(),
                player,
            )
            for (i in 0 until 4) spot(leftPos + EQUIPMENT, top + 8 + i * 18, 16, 16) { Chats.send("/equipment") }
            canvas.fold()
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
        graphics.around(HOLE) { picture(0, 0, 0, 0, 176, SLOTS) }
        column?.let { at(SIDE - 5f, 0f) { tile(it.width + 12, SLOTS, MenuTheme.panel) } }
        for (i in 0 until 4) picture(EQUIPMENT - 1, 7 + i * 18, 7, 83, 18, 18)
        if (hasGrid) return
        // An empty part of the same picture covers the grid, so it fits any resource pack.
        for (y in 0 until 4) for (x in 0 until 2) picture(97 + x * 36, 7 + y * 17, 98, 62, 36, 17)
    }

    private fun Canvas.head() {
        graphics.around(HOLE, y = HEAD) { back(imageWidth, HEAD + SLOTS) }
        headline.draw(this, 8, 7)
        if (column != null) fill(SIDE - 6, HEAD + 7, 1, SLOTS - 14, Theme.cardEdge)
    }

    private fun Canvas.dark() {
        window(HOLE)
        // What you hold in a fight stands out from what you only carry.
        at(5f, HOTBAR - 3f) { tile(166, 22, Theme.selected, Theme.cardEdge) }
        for (slot in menu.slots) if (slot.x >= 0 && slot.y - head != HOTBAR) cell(slot.x, slot.y - head)
        for (i in 0 until 4) cell(EQUIPMENT, 8 + i * 18)
    }

    private fun Canvas.equipment() {
        for (i in 0 until 4) {
            val y = 8 + i * 18
            val isOver = over(leftPos + EQUIPMENT, top + y, 16, 16)
            WornEquipment.items.getOrNull(i)?.takeIf { !it.isEmpty }?.let { stack ->
                worn[i].draw(graphics, stack, EQUIPMENT, y)
                if (isOver) graphics.setTooltipForNextFrame(font, stack, mouseX, mouseY)
            }
            if (isOver) shine(EQUIPMENT, y)
        }
    }

    /** Your stats, and below them your pet; each opens its own menu. */
    private fun Canvas.stats(column: Column) {
        val stats = column.stats
        // Without a headline the button to fold it stands above them.
        val from = if (isLight) FOLD + 5 else 9
        block(stats, from, column.width, column.command)
        val pet = column.pet ?: return
        val y = SLOTS - 6 - pet.height
        fill(SIDE, y - 5, column.width, 1, Theme.cardEdge)
        block(pet, y, column.width, "/pets")
    }

    private fun Canvas.block(rows: CardRows, y: Int, width: Int, command: String) {
        if (rows.height == 0) return
        if (over(leftPos + SIDE, top + y, width, rows.height)) {
            spot(SIDE - 3, y - 3, width + 6, rows.height + 3, Theme.selected)
        }
        rows.draw(this, SIDE, y)
        spot(leftPos + SIDE, top + y, width, rows.height) { Chats.send(command) }
    }

    /** Only with empty hands: the game would throw the item on the mouse away when the screen changes. */
    private fun Canvas.fold() {
        val (x, y) = leftPos + imageWidth - FOLD - 5 to topPos + 4
        val at = if (isLight && column == null) x + 5 else x
        button(if (column == null) ">" else "<", at, y, FOLD, FOLD) {
            if (!menu.carried.isEmpty) return@button
            style.bagSide.value = column == null
            minecraft.gui.setScreen(Bag(style, isLight, player))
        }
        if (!extras.hasStrip) return
        val isOpen = extras.strip > 0
        // Beside the other one, or below it where nothing is beside the slots.
        val (left, down) = if (isLight && column == null) at to y + FOLD + 1 else at - FOLD - 1 to y
        button(if (isOpen) "-" else "+", left, down, FOLD, FOLD) {
            if (!menu.carried.isEmpty) return@button
            style.strip.value = !isOpen
            minecraft.gui.setScreen(Bag(style, isLight, player))
        }
    }

    private fun Canvas.beside() {
        val isSmall = extras.beside.firstOrNull()?.high == Extras.LOW
        if (isSmall) {
            val high = extras.beside.size * Extras.LOW + 2 * Extras.PAD
            at(FREE.toFloat(), 7f) {
                if (isLight) fill(1, 1, FREE_WIDTH - 2, high - 2, Theme.panel or BLACK)
                row(FREE_WIDTH, high, false)
            }
        }
        for (link in extras.beside) {
            val isOver = over(leftPos + link.x, top + link.y, FREE_WIDTH, link.high)
            at(link.x.toFloat(), link.y.toFloat()) { if (isSmall) low(link, isOver) else line(link, isOver) }
            // The name says it all, unless there was no room for it.
            if (isOver && !isSmall && font.width(link.name) > FREE_WIDTH - 19) {
                graphics.setTooltipForNextFrame(font, link.title, mouseX, mouseY)
            }
            spot(leftPos + link.x, top + link.y, FREE_WIDTH, link.high, link.run)
        }
    }

    private fun Canvas.line(link: Extras.Link, isOver: Boolean) {
        // The letters are light, so they need something dark behind them.
        if (isLight) fill(1, 1, FREE_WIDTH - 2, 15, Theme.panel or BLACK)
        row(FREE_WIDTH, link.high, isOver, MenuItemState.CHOSEN.takeIf { link.isWorn })
        at(2f, 2.5f, 0.75f) { link.picture.draw(graphics, link.stack, 0, 0) }
        fitted(link.name, 17, 5, FREE_WIDTH - 19, if (isOver || link.isWorn) Theme.text else Theme.quiet)
    }

    private fun Canvas.low(link: Extras.Link, isOver: Boolean) {
        if (isOver) spot(1, 0, FREE_WIDTH - 2, link.high, Theme.selected)
        at(3f, 0f, 0.5f) { link.picture.draw(graphics, link.stack, 0, 0) }
        small(link.name, 14, 1, FREE_WIDTH - 16, if (isOver) Theme.text else Theme.quiet)
    }

    private fun Canvas.strip() {
        if (extras.strip == 0) return
        at(0f, Extras.TOP.toFloat()) { tile(176, extras.strip, MenuTheme.panel) }
        for (link in extras.links) {
            val isOver = over(leftPos + link.x, top + link.y, extras.wide, 16)
            if (isOver) light(link.x, link.y, extras.wide)
            if (extras.wide > 16) {
                at(link.x + 1f, link.y + 3f, 0.625f) { link.picture.draw(graphics, link.stack, 0, 0) }
                small(link.name, link.x + 13, link.y + 5, extras.wide - 13, if (isOver) Theme.text else Theme.quiet)
            } else {
                link.picture.draw(graphics, link.stack, link.x, link.y)
                if (isOver) graphics.setTooltipForNextFrame(font, link.title, mouseX, mouseY)
            }
            spot(leftPos + link.x, top + link.y, extras.wide, 16, link.run)
        }
    }

    private fun Canvas.shine(x: Int, y: Int) = if (isLight) {
        fill(x, y, 16, 16, LIGHT)
    } else {
        light(x, y)
    }

    override fun extractLabels(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        if (hasGrid) graphics.text(font, title, 97, 8 + head, if (isLight) LABEL else Theme.text, !isLight)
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

        /** Where you stand, from the corner of the slots. */
        private val HOLE = ScreenRectangle(26, 8, 49, 70)

        /** The room where the crafting grid was. */
        const val FREE = 98
        const val FREE_WIDTH = 72

        /** The column beside the slots. */
        const val SIDE = 183
        private const val FOLD = 11
        private const val HOTBAR = 142
        private const val AWAY = -1000
        private const val EQUIPMENT = 77
        private const val OFF_HAND = 45
        private const val BLACK = 0xFF000000.toInt()
        private const val LIGHT = 0x80FFFFFF.toInt()
        private const val LABEL = 0xFF404040.toInt()
        private val CRAFT = (0..4).toSet()
    }
}
