package dev.omega24.geode.module.storage

import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.Shelf
import dev.omega24.geode.game.Stock
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.Clickable
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import net.minecraft.util.ARGB
import net.minecraft.world.item.ItemStack
import kotlin.math.max

/** What stays while you go from page to page: each page of Hypixel is a new screen. */
class View(val readsLore: () -> Boolean, val showsIdeas: () -> Boolean, val mark: (Shelf) -> Unit) {
    var scroll = 0
    var search = ""

    /** The menu that you want to see as Hypixel made it. */
    var plain = -1
}

/**
 * All pages of your storage side by side, as on the look board: search at the top left, where it is and what could be
 * sorted at the right. [live] is the page that the server has open; its slots are left to the menu.
 */
class Board(
    private val view: View,
    private val clicks: Clickable,
    private val screen: Screen,
    private val live: Pair<Shelf.Kind, Int>?,
) : Clickable by clicks {
    /** Equal for two stacks that go into one slot. */
    private class Same(val stack: ItemStack) {
        private val hash = ItemStack.hashItemAndComponents(stack)

        override fun hashCode() = hash

        override fun equals(other: Any?) = other is Same && ItemStack.isSameItemSameComponents(stack, other.stack)
    }

    /** A page as it is drawn. The pictures and the backgrounds stay as long as nothing on it changes. */
    private inner class Panel(val shelf: Shelf) {
        val pictures = List(shelf.items.size) { ItemPicture() }
        val counts = shelf.items.map { if (it.count > 1) "${it.count}" else "" }
        val height = HEAD + rows(shelf) * SLOT + PAD
        val isLive = live == shelf.kind to shelf.number
        var x = 0
        var y = 0
        val backs = Shape(PANEL, height, 6 * shelf.items.size.coerceAtLeast(1)).apply {
            shelf.items.forEachIndexed { i, stack ->
                val left = PAD + i % 9 * SLOT
                val top = HEAD + i / 9 * SLOT
                spot(left, top, 17, 17, Theme.slot)
                // The menu draws it itself for the page that is open.
                if (!isLive) Rarity.of(stack)?.let { spot(left, top, 17, 17, ARGB.color(TINT, it.color)) }
            }
        }
        val matches get() = shelf.items.count(finder::has)
    }

    private var panels = emptyList<Panel>()
    private var places = emptyList<Finder.Place>()

    /** One stack for each kind, to show with an idea. */
    private val icons = HashMap<Any, ItemStack>()
    private var ideas = emptyList<Idea>()

    /** The idea that you clicked shows its items like a search does. */
    private var idea: Idea? = null
    private var finder = Finder("", false)
    private var sum: Double? = null
    private var isOld = true
    private var renamed: Shelf? = null
    private lateinit var box: EditBox

    /** Whether you type; then no key may do anything else. */
    val isTyping get() = box.isFocused

    private val side get() = screen.width - EDGE - PANEL
    val bottom get() = screen.height - (if (Hud.hasStrip) Hud.STRIP_HEIGHT else 0) - GAP

    fun open(): EditBox {
        box = EditBox(Minecraft.getInstance().font, EDGE, EDGE, SEARCH, 18, Component.literal("Search"))
        box.setMaxLength(60)
        box.value = view.search
        box.setHint(Component.literal("Search or sum, Ctrl+F"))
        box.setResponder {
            if (renamed != null) return@setResponder
            view.search = it
            idea = null
            isOld = true
        }
        renew()
        // The page that you opened should be in sight.
        panels.firstOrNull { it.isLive }?.let { page ->
            if (page.y < TOP) view.scroll += page.y - TOP
            if (page.y + page.height > bottom) view.scroll += page.y + page.height - bottom
            place()
        }
        return box
    }

    /** After a page has changed. */
    fun changed() {
        isOld = true
    }

    private fun renew() {
        isOld = false
        sum = Sums.of(view.search)
        finder = Finder(if (sum == null) view.search else "", view.readsLore())
        val old = panels.associateBy { it.shelf }
        panels = Stock.shelves.filter { it.at == null }.map { old[it] ?: Panel(it) }
        places = finder.places()
        ideas = if (!view.showsIdeas()) {
            emptyList()
        } else {
            icons.clear()
            Ideas.of(Stock.shelves.map(::page))
        }
        place()
    }

    private fun page(shelf: Shelf): Page {
        val things = shelf.items.filter { !it.isEmpty }.map { stack ->
            val kind = Same(stack)
            icons.putIfAbsent(kind, stack)
            Thing(kind, stack.plainName, stack.count, stack.maxStackSize, Sacks.count(SkyItems.id(stack)) != null)
        }
        return Page(Names.of(shelf), if (shelf.read == 0L) 0 else shelf.free, things)
    }

    private fun wants(stack: ItemStack) = idea?.let { Same(stack) in it.kinds } ?: finder.has(stack)

    private val isLooking get() = idea != null || !finder.isEmpty

    /** Rows of panels. Those with what you look for come first. */
    private fun place() {
        val columns = max(1, (side - EDGE) / (PANEL + GAP))
        val order = if (finder.isEmpty) panels else panels.sortedByDescending { it.matches > 0 }
        var y = TOP
        for (row in order.chunked(columns)) {
            row.forEachIndexed { i, panel ->
                panel.x = EDGE + i * (PANEL + GAP)
                panel.y = y
            }
            y += row.maxOf { it.height } + GAP
        }
        view.scroll = view.scroll.coerceIn(0, max(0, y - GAP - bottom))
        panels.forEach { it.y -= view.scroll }
    }

    fun scroll(by: Int) {
        view.scroll -= by
        place()
    }

    /** Where slot [index] of the open page stands; null while it is out of sight. */
    fun slot(index: Int): Pair<Int, Int>? {
        val panel = panels.firstOrNull { it.isLive } ?: return null
        if (index !in panel.shelf.items.indices) return null
        val y = panel.y + HEAD + index / 9 * SLOT
        return if (y > TOP - SLOT && y < bottom) panel.x + PAD + index % 9 * SLOT to y else null
    }

    /** The same for your own items; the hotbar is the lowest row. */
    fun ownSlot(index: Int) = side + PAD + index % 9 * SLOT to ownTop + PAD + index / 9 * SLOT

    private val ownTop get() = bottom - 4 * SLOT - 2 * PAD

    fun isInSight(x: Double, y: Double) = x >= side || (y >= TOP && y < bottom)

    fun Canvas.draw() {
        if (isOld) renew()
        val sum = sum
        val total = when {
            renamed != null -> {
                "Enter to keep the name"
            }

            sum != null -> {
                "= " + number(sum)
            }

            finder.isEmpty -> {
                ""
            }

            places.isEmpty() -> {
                "Nowhere that I know"
            }

            else -> {
                "%,d in %d %s".format(
                    places.sumOf { it.count },
                    places.size,
                    if (places.size == 1) "place" else "places",
                )
            }
        }
        text(total, EDGE + SEARCH + 6, EDGE + 5, if (sum == null) Theme.quiet else Theme.green)
        if (panels.isEmpty()) {
            text(
                "Open your storage once: /storage. Geode remembers each page that you open.",
                EDGE,
                TOP + 4,
                Theme.quiet,
            )
        }
        graphics.enableScissor(EDGE, TOP, side - GAP, bottom)
        panels.forEach { if (it.y < bottom && it.y + it.height > TOP) panel(it) }
        graphics.disableScissor()
        side()
    }

    private fun number(value: Double) = if (value % 1 == 0.0) "%,.0f".format(value) else "%,.2f".format(value)

    private fun Canvas.panel(panel: Panel) {
        val shelf = panel.shelf
        val isOver = mouseY in TOP until bottom && over(panel.x, panel.y, PANEL, panel.height)
        at(panel.x.toFloat(), panel.y.toFloat()) {
            tile(PANEL, panel.height, Theme.card, if (panel.isLive) Theme.selectedTop else Theme.cardEdge)
            panel.backs.draw(graphics)
            val color = when {
                panel.isLive -> Theme.title
                isLooking && shelf.items.any(::wants) -> Theme.aqua
                else -> Theme.text
            }
            text(font.plainSubstrByWidth(Names.of(shelf), PANEL - 60), PAD + 1, 6, color)
            textRight(if (shelf.read == 0L) "not opened yet" else "${shelf.free} free", PANEL - PAD - 1, 6, Theme.quiet)
        }
        if (mouseY in TOP until bottom) {
            // Hypixel opens only one page, so a click on another one asks for that.
            spot(panel.x, panel.y, PANEL, if (panel.isLive) HEAD else panel.height) {
                if (!panel.isLive) shelf.command?.let(Chats::send)
            }
        }
        if (panel.isLive) return
        shelf.items.forEachIndexed { i, stack ->
            if (stack.isEmpty) return@forEachIndexed
            val x = panel.x + PAD + i % 9 * SLOT
            val y = panel.y + HEAD + i / 9 * SLOT
            if (y >= bottom || y + SLOT <= TOP) return@forEachIndexed
            panel.pictures[i].draw(graphics, stack, x, y)
            val count = panel.counts[i]
            if (count.isNotEmpty()) text(count, x + 17 - font.width(count), y + 9)
            shade(x, y, stack)
            if (isOver && over(x, y, SLOT, SLOT)) graphics.setTooltipForNextFrame(font, stack, mouseX, mouseY)
        }
    }

    /** While you look for something: a frame around it, and the rest goes dark. */
    fun Canvas.shade(x: Int, y: Int, stack: ItemStack) {
        if (!isLooking || stack.isEmpty) return
        if (wants(stack)) {
            at(x - 1f, y - 1f) { tile(18, 18, Theme.selected, Theme.selectedTop, Theme.selectedBottom, cut = 1) }
        } else {
            spot(x, y, 17, 17, SHADE)
        }
    }

    private fun Canvas.side() {
        val end = ownTop - GAP
        val rows = places.size + if (places.isEmpty()) 0 else 1
        val room = end - TOP - 2 * PAD
        val most = (room - rows * LINE - (if (ideas.isEmpty()) 0 else LINE + LINE)) / IDEA
        val shown = ideas.take(most.coerceIn(0, MOST_IDEAS))
        val height = rows * LINE + if (shown.isEmpty()) 0 else (if (rows > 0) 4 else 0) + 2 * LINE + shown.size * IDEA
        if (height > 0) {
            at(side.toFloat(), TOP.toFloat()) { tile(PANEL, height + 2 * PAD) }
            var y = TOP + PAD
            if (rows > 0) {
                text("Where it is", side + PAD + 1, y, Theme.title)
                y += LINE
                graphics.enableScissor(side, y, side + PANEL, end)
                for (place in places) y = place(place, y)
                graphics.disableScissor()
                y += 4
            }
            if (shown.isNotEmpty()) {
                text("Sort ideas", side + PAD + 1, y, Theme.title)
                y += LINE
                for (one in shown) y = idea(one, y)
                text("Shows the move. You make it.", side + PAD + 1, y + 1, Theme.quiet)
            }
        }
    }

    private fun Canvas.place(place: Finder.Place, y: Int): Int {
        val at = place.shelf?.at
        val isOver = over(side + PAD, y, PANEL - 2 * PAD, LINE)
        at(side + PAD + 1f, y - 1f, 0.6f) { graphics.item(place.icon, 0, 0) }
        val name = if (at == null) place.name else "Chest ${at.x} ${at.y} ${at.z}"
        text(name, side + PAD + 14, y, if (isOver && place.shelf != null) Theme.title else Theme.text)
        textRight("%,d".format(place.count), side + PANEL - PAD - 1, y, Theme.aqua)
        place.shelf?.let { shelf ->
            spot(side + PAD, y, PANEL - 2 * PAD, LINE) { shelf.command?.let(Chats::send) ?: view.mark(shelf) }
        }
        return y + LINE
    }

    private fun Canvas.idea(one: Idea, y: Int): Int {
        val width = PANEL - 2 * PAD
        val isOver = over(side + PAD, y, width, IDEA - 2)
        spot(side + PAD, y, width, IDEA - 2, if (isOver || one === idea) Theme.cardEdge else Theme.slot)
        icons[one.kinds.first()]?.let { graphics.item(it, side + PAD + 2, y + 3) }
        text(font.plainSubstrByWidth(one.title, width - 24), side + PAD + 21, y + 2)
        text(one.text, side + PAD + 21, y + 12, Theme.quiet)
        spot(side + PAD, y, width, IDEA - 2) { idea = if (idea === one) null else one }
        return y + IDEA
    }

    /** The panel behind your own items, for a menu that has them. */
    fun Canvas.own() = at(side.toFloat(), ownTop.toFloat()) {
        tile(PANEL, 4 * SLOT + 2 * PAD)
        OWN.draw(graphics)
    }

    /** A right click on the name of a page changes it. */
    fun rename(x: Int, y: Int): Boolean {
        if (y !in TOP until bottom) return false
        val panel = panels.firstOrNull { x in it.x until it.x + PANEL && y in it.y until it.y + HEAD } ?: return false
        renamed = panel.shelf
        box.value = Names.of(panel.shelf).takeIf { it != panel.shelf.title }.orEmpty()
        box.setHint(Component.literal("Name for ${panel.shelf.title}"))
        screen.setFocused(box)
        return true
    }

    /** Returns whether the key is used up. Escape goes on, which closes the menu. */
    fun key(event: KeyEvent): Boolean {
        if (event.hasControlDown() && event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_F) {
            screen.setFocused(box)
            return true
        }
        if (!isTyping || event.isEscape) return false
        if (event.isConfirmation) {
            renamed?.let { Names.set(it, box.value) }
            if (renamed != null) {
                renamed = null
                box.setHint(Component.literal("Search or sum, Ctrl+F"))
                box.value = view.search
                isOld = true
            }
            screen.setFocused(null)
            return true
        }
        box.keyPressed(event)
        return true
    }

    companion object {
        const val SLOT = 18
        private const val PAD = 6
        private const val PANEL = 9 * SLOT + 2 * PAD
        private const val HEAD = 18
        private const val EDGE = 10
        private const val GAP = 5
        private const val SEARCH = 160
        const val TOP_OF_PAGES = EDGE + 18 + GAP
        private const val TOP = TOP_OF_PAGES
        private const val LINE = 11
        private const val IDEA = 24
        private const val MOST_IDEAS = 4
        private const val TINT = 64
        private const val SHADE = 0xA0101014.toInt()

        private fun rows(shelf: Shelf) = (shelf.items.size + 8) / 9

        private val OWN by lazy {
            Shape(PANEL, 4 * SLOT + 2 * PAD, 36 * 3).apply {
                for (i in 0 until 36) spot(PAD + i % 9 * SLOT, PAD + i / 9 * SLOT, 17, 17, Theme.slot)
            }
        }
    }
}
