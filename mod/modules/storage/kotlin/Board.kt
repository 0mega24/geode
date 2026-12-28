package dev.omega24.geode.module.storage

import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.data.Sums
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Names
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.Shelf
import dev.omega24.geode.game.Stock
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Layers
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.light
import dev.omega24.geode.ui.Clickable
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import net.minecraft.util.ARGB
import net.minecraft.world.item.ItemStack
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** What stays while you go from page to page: each page of Hypixel is a new screen. */
class View(
    val readsLore: () -> Boolean,
    val showsIdeas: () -> Boolean,
    val pages: () -> String,
    val mark: (Shelf) -> Unit,
) {
    var scroll = 0
    var search = ""

    /** The menu that you want to see as Hypixel made it. */
    var plain = -1
}

/**
 * All pages of your storage at the left, as small as it takes to have them all in sight, and always at the same place.
 * At the right the page that is open in full size, your own items right below it, and what you look for.
 * [live] is the page that the server has open; its slots are left to the menu. Without one, the page under the mouse
 * is shown large.
 */
class Board(
    private val view: View,
    private val clicks: Clickable,
    private val screen: Screen,
    private val live: Pair<Shelf.Kind, Int>?,
    private val hasOwn: Boolean,
) : Clickable by clicks {
    /** How a page is drawn at [scale]. The title stays larger than the items, or nobody could read it. */
    private class Size(val scale: Float, val title: Float) {
        val pad = if (scale < 1) 3 else PAD
        val head = if (scale < 1) 11 else HEAD
        val width = ceil(9 * SLOT * scale).toInt() + 2 * pad

        fun height(shelf: Shelf) = head + ceil(rows(shelf) * SLOT * scale).toInt() + pad
    }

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
        val isLive = live == shelf.kind to shelf.number
        val name = Names.of(shelf)
        var x = 0
        var y = 0
        val height get() = size.height(shelf)
        val backs = backs(true)

        /** For the page that is open: the menu colours the slots itself. */
        val plain by lazy { backs(false) }

        private fun backs(isTinted: Boolean) =
            Shape(9 * SLOT, rows(shelf) * SLOT, 6 * shelf.items.size.coerceAtLeast(1)).apply {
                shelf.items.forEachIndexed { i, stack ->
                    val left = i % 9 * SLOT
                    val top = i / 9 * SLOT
                    spot(left, top, 17, 17, Theme.slot)
                    if (isTinted) Rarity.of(stack)?.let { spot(left, top, 17, 17, ARGB.color(TINT, it.color)) }
                }
            }

        val matches get() = shelf.items.count(finder::has)
    }

    private var panels = emptyList<Panel>()

    /** The pages of the chosen layout, or all. */
    private var shown = emptyList<Panel>()
    private var size = FULL

    /** While you put a layout together. The slots are out of the way then. */
    private var isArranging = false
    private var dragged: Panel? = null

    /** The page that stands large at the right. */
    private var large: Panel? = null
    private var places = emptyList<Finder.Place>()

    /** One stack for each kind, to show with an idea. */
    private val icons = HashMap<Any, ItemStack>()
    private var ideas = emptyList<Idea>()

    /** The idea that you clicked shows its items like a search does. */
    private var idea: Idea? = null
    private var finder = Finder("", false)
    private var sum: Double? = null
    private var isOld = true

    /** What gets the name that you are typing. */
    private class Naming(val title: String, val old: String, val set: (String) -> Unit)

    private var naming: Naming? = null
    private lateinit var box: EditBox

    /** Whether you type; then no key may do anything else. */
    val isTyping get() = box.isFocused

    private val side get() = screen.width - EDGE - PANEL
    private val bottom get() = screen.height - (if (Hud.hasStrip) Hud.STRIP_HEIGHT else 0) - GAP

    fun open(): EditBox {
        box = EditBox(Minecraft.getInstance().font, EDGE, EDGE, SEARCH, 18, Component.literal("Search"))
        box.setMaxLength(60)
        box.value = view.search
        box.setHint(Component.literal("Search or sum, Ctrl+F"))
        box.setResponder {
            if (naming != null) return@setResponder
            view.search = it
            idea = null
            isOld = true
        }
        renew()
        // The page that you opened should be in sight.
        shown.firstOrNull { it.isLive }?.let { page ->
            if (page.y < GRID) view.scroll += page.y - GRID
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
        panels = Stock.shelves.filter { it.at == null }.map { shelf ->
            old[shelf]?.takeIf { it.name == Names.of(shelf) } ?: Panel(shelf)
        }
        val layout = Layouts.chosen
        shown = if (layout == null) {
            panels
        } else {
            Layouts.pages(layout).mapNotNull { key -> panels.firstOrNull { it.shelf.key == key } }
        }
        large = panels.firstOrNull { it.isLive || it.shelf.key == large?.shelf?.key }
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

    private fun columns(size: Size) = max(1, (side - EDGE) / (size.width + BETWEEN))

    private fun bottomOf(pages: List<Panel>, size: Size) =
        GRID + pages.chunked(columns(size)).sumOf { row -> row.maxOf { size.height(it.shelf) } + BETWEEN } - BETWEEN

    /**
     * Rows of pages in the largest size that has them all in sight. An item is 16 pixels wide, so only sizes with
     * whole pixels look clean. While all are in sight each page keeps its place; else those with what you look for
     * come first.
     */
    private fun place() {
        val gui = Minecraft.getInstance().window.guiScale
        val title = max(1, (gui * 0.75f).roundToInt()) / gui.toFloat()
        val least = (gui + 1) / 2
        val sizes = (gui downTo least).map { if (it == gui) FULL else Size(it / gui.toFloat(), title) }
        size = when (view.pages()) {
            "full" -> sizes.first()
            "small" -> sizes.last()
            else -> sizes.firstOrNull { bottomOf(shown, it) <= bottom } ?: sizes.last()
        }
        val isAll = bottomOf(shown, size) <= bottom
        val order = if (finder.isEmpty || isAll) shown else shown.sortedByDescending { it.matches > 0 }
        var y = GRID
        for (row in order.chunked(columns(size))) {
            row.forEachIndexed { i, panel ->
                panel.x = EDGE + i * (size.width + BETWEEN)
                panel.y = y
            }
            y += row.maxOf { it.height } + BETWEEN
        }
        view.scroll = view.scroll.coerceIn(0, max(0, y - BETWEEN - bottom))
        shown.forEach { it.y -= view.scroll }
    }

    fun scroll(by: Int) {
        view.scroll -= by
        place()
    }

    /** Where slot [index] of the open page stands; null while that page is not known yet. */
    fun slot(index: Int) = large?.takeIf { !isArranging && it.isLive && index in it.shelf.items.indices }?.let {
        side + PAD + index % 9 * SLOT to TOP + HEAD + index / 9 * SLOT
    }

    /** The same for your own items; the hotbar is the lowest row. */
    fun ownSlot(
        index: Int,
    ) = if (isArranging) null else side + PAD + index % 9 * SLOT to OWN_TOP + PAD + index / 9 * SLOT

    /** Whether [x], [y] is on that same slot of the open page in the grid, so it works there too. */
    fun isInGrid(left: Int, top: Int, x: Int, y: Int): Boolean {
        if (isArranging || left < side + PAD || top !in TOP + HEAD until OWN_TOP ||
            y !in GRID until bottom
        ) {
            return false
        }
        val page = shown.firstOrNull { it.isLive } ?: return false
        return cell(page, x, y) == (top - TOP - HEAD) / SLOT * 9 + (left - side - PAD) / SLOT
    }

    /** The slot of [panel] in the grid that is at [x], [y]. */
    private fun cell(panel: Panel, x: Int, y: Int): Int? {
        val left = x - panel.x - size.pad
        val top = y - panel.y - size.head
        if (left < 0 || top < 0) return null
        val column = (left / (SLOT * size.scale)).toInt()
        val index = (top / (SLOT * size.scale)).toInt() * 9 + column
        return index.takeIf { column < 9 && it in panel.shelf.items.indices }
    }

    fun Canvas.draw() {
        if (isOld) renew()
        val sum = sum
        val total = when {
            naming != null -> {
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
        tabs()
        if (panels.isEmpty()) {
            text(
                "Open your storage once: /storage. Geode remembers each page that you open.",
                EDGE,
                GRID + 4,
                Theme.quiet,
            )
        } else if (shown.isEmpty()) {
            text(if (isArranging) "Click on the pages that you want here." else "Empty.", EDGE, GRID + 4, Theme.quiet)
        }
        graphics.enableScissor(EDGE, GRID, side - BETWEEN, bottom)
        val seen = shown.filter { it.y < bottom && it.y + it.height > GRID }
        pages(seen, size) { it.x to it.y }
        graphics.disableScissor()
        seen.forEach { if (isArranging) handle(it) else small(it) }
        dragged?.let { text(it.name, mouseX + 8, mouseY - 4, Theme.title) }
        if (isArranging) {
            choice()
        } else {
            large()
            side()
        }
    }

    private class Tab(val name: String?, val x: Int, val width: Int)

    private var tabs = emptyList<Tab>()

    // shortcut: one row of tabs, so about eight layouts; let it scroll when somebody has more.
    private fun Canvas.tabs() {
        val chosen = Layouts.chosen
        var x = EDGE
        tabs = (listOf(null) + Layouts.names).map { name ->
            val width = font.width(name ?: "All") + 12
            Tab(name, x, width).also { x += width + BETWEEN }
        }
        for (tab in tabs) {
            button(tab.name ?: "All", tab.x, TABS, tab.width, TAB, tab.name == chosen) { choose(tab.name) }
        }
        button("+", x, TABS, TAB, TAB) {
            name(
                Naming("the new layout", "") {
                    val name = it.take(LONGEST)
                    if (name.isEmpty()) return@Naming
                    if (name !in Layouts.names) Layouts.set(name, emptyList())
                    choose(name)
                    isArranging = true
                },
            )
        }
        if (chosen != null) {
            button(if (isArranging) "Done" else "Arrange", side - GAP - 54, TABS, 54, TAB, isArranging) {
                if (isArranging) choose(chosen) else isArranging = true
            }
        }
    }

    /** A layout that was left without pages goes. */
    private fun choose(name: String?) {
        val old = Layouts.chosen
        if (isArranging && old != null && Layouts.pages(old).isEmpty()) Layouts.remove(old)
        isArranging = false
        dragged = null
        view.scroll = 0
        Layouts.chosen = name
        isOld = true
    }

    private fun arrange(change: MutableList<String>.() -> Unit) {
        val name = Layouts.chosen ?: return
        Layouts.set(name, Layouts.pages(name).toMutableList().apply(change))
        isOld = true
    }

    /** All pages that are not in the layout yet. */
    private fun Canvas.choice() {
        val left = panels - shown.toSet()
        val most = (bottom - TOP - 2 * PAD) / LINE - 2
        at(side.toFloat(), TOP.toFloat()) { tile(PANEL, (minOf(left.size, most) + 2) * LINE + 2 * PAD) }
        text("Click to add", side + PAD + 1, TOP + PAD, Theme.title)
        left.take(most).forEachIndexed { i, page ->
            val y = TOP + PAD + (i + 1) * LINE
            val isOver = over(side + PAD, y, PANEL - 2 * PAD, LINE)
            text(page.name, side + PAD + 1, y, if (isOver) Theme.title else Theme.text)
            textRight("${page.shelf.items.size} slots", side + PANEL - PAD - 1, y, Theme.quiet)
            spot(side + PAD, y, PANEL - 2 * PAD, LINE) { arrange { add(page.shelf.key) } }
        }
        val end = TOP + PAD + (minOf(left.size, most) + 1) * LINE
        text("Drag to move, x takes it out.", side + PAD + 1, end + 1, Theme.quiet)
    }

    /** Where the page that you drag was let go. Returns whether there was one. */
    fun drop(x: Int, y: Int): Boolean {
        val page = dragged ?: return false
        dragged = null
        val target = shown.firstOrNull { x in it.x until it.x + size.width && y in it.y until it.y + it.height }
        if (target != null && target !== page) {
            arrange {
                val to = indexOf(target.shelf.key)
                remove(page.shelf.key)
                add(to, page.shelf.key)
            }
        }
        return true
    }

    /** One page while you arrange: it can be dragged, and taken out. */
    private fun Canvas.handle(panel: Panel) {
        val isOver = over(panel.x, panel.y, size.width, panel.height) && mouseY in GRID until bottom
        if (isOver || dragged === panel) {
            val isTarget = dragged != null && dragged !== panel
            at(panel.x.toFloat(), panel.y.toFloat()) {
                tile(size.width, panel.height, Theme.selected, if (isTarget) Theme.aqua else Theme.selectedTop)
            }
        }
        if (mouseY !in GRID until bottom) return
        spot(panel.x, panel.y, size.width, panel.height) { dragged = panel }
        if (isOver && dragged == null) {
            val x = panel.x + size.width - 11
            button("x", x, panel.y, 11, 11) { arrange { remove(panel.shelf.key) } }
        }
    }

    private fun number(value: Double) = if (value % 1 == 0.0) "%,.0f".format(value) else "%,.2f".format(value)

    private fun Canvas.small(panel: Panel) {
        val shelf = panel.shelf
        val isOver = mouseY in GRID until bottom && over(panel.x, panel.y, size.width, panel.height)
        if (mouseY in GRID until bottom && !panel.isLive) {
            // Hypixel opens only one page, so a click on another one asks for that.
            spot(panel.x, panel.y, size.width, panel.height) {
                Menus.keepCursor()
                shelf.command?.let(Chats::send)
            }
        }
        if (!isOver) return
        if (large?.isLive != true) large = panel
        val index = cell(panel, mouseX, mouseY) ?: return
        at(panel.x.toFloat() + size.pad, panel.y.toFloat() + size.head, size.scale) {
            light(index % 9 * SLOT, index / 9 * SLOT)
        }
        val stack = shelf.items[index]
        // The menu itself tells what is in the open page.
        if (panel.isLive || stack.isEmpty) return
        graphics.setTooltipForNextFrame(font, stack, mouseX, mouseY)
    }

    private fun Canvas.large() {
        val panel = large
        if (panel != null) return pages(listOf(panel), FULL, panel.isLive) { side to TOP }
        at(side.toFloat(), TOP.toFloat()) { tile(PANEL, LARGE) }
        text("Point at a page to see it large.", side + PAD + 1, TOP + 6, Theme.quiet)
        if (hasOwn) text("Click on it to open it.", side + PAD + 1, TOP + 6 + LINE, Theme.quiet)
    }

    /** One layer after the other, as nothing in a layer overlaps. With [isMenu] the menu draws what is in the slots. */
    private fun Canvas.pages(
        pages: List<Panel>,
        size: Size,
        isMenu: Boolean = false,
        place: (Panel) -> Pair<Int, Int>,
    ) {
        fun layer(draw: (Panel) -> Unit) = Layers.flat(graphics) {
            for (page in pages) {
                val (x, y) = place(page)
                at(x.toFloat(), y.toFloat()) { draw(page) }
            }
        }

        fun items(draw: (Panel, Int, ItemStack, Int, Int) -> Unit) = layer { page ->
            at(size.pad.toFloat(), size.head.toFloat(), size.scale) {
                page.shelf.items.forEachIndexed { i, stack ->
                    if (!stack.isEmpty) draw(page, i, stack, i % 9 * SLOT, i / 9 * SLOT)
                }
            }
        }
        layer {
            tile(size.width, size.height(it.shelf), Theme.card, if (it.isLive) Theme.selectedTop else Theme.cardEdge)
        }
        layer { page ->
            title(page, size)
            at(size.pad.toFloat(), size.head.toFloat(), size.scale) {
                (if (isMenu) page.plain else page.backs).draw(graphics)
            }
        }
        if (isMenu) return
        items { page, i, stack, x, y -> page.pictures[i].draw(graphics, stack, x, y) }
        items { page, i, _, x, y ->
            val count = page.counts[i]
            if (count.isNotEmpty()) text(count, x + 17 - font.width(count), y + 9)
        }
        if (isLooking) items { _, _, stack, x, y -> shade(x, y, stack) }
    }

    private fun Canvas.title(panel: Panel, size: Size) {
        val shelf = panel.shelf
        val color = when {
            panel.isLive -> Theme.title
            isLooking && shelf.items.any(::wants) -> Theme.aqua
            else -> Theme.text
        }
        val free = when {
            shelf.read > 0 -> if (size === FULL) "${shelf.free} free" else "${shelf.free}"
            size === FULL -> "not opened yet"
            else -> "?"
        }
        at(size.pad + 1f, if (size === FULL) 6f else 3f, size.title) {
            val width = ((size.width - 2 * size.pad - 2) / size.title).toInt()
            text(font.plainSubstrByWidth(panel.name, width - font.width(free) - 4), 0, 0, color)
            textRight(free, width, 0, Theme.quiet)
        }
    }

    /** While you look for something: a frame around it, and the rest goes dark. */
    fun Canvas.shade(x: Int, y: Int, stack: ItemStack) {
        if (!isLooking || stack.isEmpty) return
        if (wants(stack)) {
            light(x, y)
        } else {
            spot(x, y, 17, 17, SHADE)
        }
    }

    private fun Canvas.side() {
        val top = if (hasOwn) OWN_TOP + OWN_HEIGHT + GAP else OWN_TOP
        val lines = (bottom - top - 2 * PAD) / LINE - 1
        val found = if (places.size <= lines) places else places.take(max(0, lines - 1))
        val rows = if (places.isEmpty()) 0 else 1 + found.size + if (found.size < places.size) 1 else 0
        val room = bottom - top - 2 * PAD - rows * LINE - (if (rows > 0) 4 else 0)
        val shown = ideas.take(((room - 2 * LINE) / IDEA).coerceIn(0, MOST_IDEAS))
        if (rows == 0 && shown.isEmpty()) return
        val height = rows * LINE + if (shown.isEmpty()) 0 else (if (rows > 0) 4 else 0) + 2 * LINE + shown.size * IDEA
        at(side.toFloat(), top.toFloat()) { tile(PANEL, height + 2 * PAD) }
        var y = top + PAD
        if (rows > 0) {
            text("Where it is", side + PAD + 1, y, Theme.title)
            y += LINE
            for (place in found) y = place(place, y)
            if (found.size < places.size) {
                text("and ${places.size - found.size} more", side + PAD + 1, y, Theme.quiet)
                y += LINE
            }
            y += 4
        }
        if (shown.isNotEmpty()) {
            text("Sort ideas", side + PAD + 1, y, Theme.title)
            y += LINE
            for (one in shown) y = idea(one, y)
            text("Shows the move. You make it.", side + PAD + 1, y + 1, Theme.quiet)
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
    fun Canvas.own() = if (isArranging) {
        Unit
    } else {
        at(side.toFloat(), OWN_TOP.toFloat()) {
            tile(PANEL, OWN_HEIGHT)
            OWN.draw(graphics)
        }
    }

    /** A right click on the name of a page or a layout changes it. */
    fun rename(x: Int, y: Int): Boolean {
        tabs.firstOrNull { x in it.x until it.x + it.width && y in TABS until TABS + TAB }?.name?.let { tab ->
            name(Naming(tab, tab) { if (it.isNotEmpty()) Layouts.rename(tab, it) })
            return true
        }
        val panel = if (x in side until side + PANEL && y in TOP until TOP + HEAD) {
            large
        } else {
            shown.firstOrNull {
                y in GRID until bottom && x in it.x until it.x + size.width && y in it.y until it.y + size.head
            }
        }
        val shelf = panel?.shelf ?: return false
        name(Naming(shelf.title, Names.of(shelf).takeIf { it != shelf.title }.orEmpty()) { Names.set(shelf, it) })
        return true
    }

    private fun name(new: Naming) {
        naming = new
        box.value = new.old
        box.setHint(Component.literal("Name for ${new.title}"))
        screen.setFocused(box)
    }

    /** Returns whether the key is used up. Escape goes on, which closes the menu. */
    fun key(event: KeyEvent): Boolean {
        if (event.hasControlDown() && event.key() == com.mojang.blaze3d.platform.InputConstants.KEY_F) {
            screen.setFocused(box)
            return true
        }
        if (!isTyping || event.isEscape) return false
        if (event.isConfirmation) {
            naming?.let {
                it.set(box.value.trim())
                naming = null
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
        private const val BETWEEN = 3
        private const val LARGE = HEAD + 5 * SLOT + PAD
        private const val SEARCH = 160
        private const val TOP = EDGE + 18 + GAP
        private const val TABS = EDGE + 18 + 3
        private const val TAB = 13
        private const val GRID = TABS + TAB + 4
        private const val LONGEST = 16

        /** Always below a page of five rows, so your own items stay where they are. */
        private const val OWN_TOP = TOP + LARGE + GAP
        private const val OWN_HEIGHT = 4 * SLOT + 2 * PAD
        private const val LINE = 11
        private const val IDEA = 24
        private const val MOST_IDEAS = 4
        private const val TINT = 64
        private const val SHADE = 0xA0101014.toInt()

        private val FULL = Size(1f, 1f)

        private fun rows(shelf: Shelf) = (shelf.items.size + 8) / 9

        private val OWN by lazy {
            Shape(PANEL, OWN_HEIGHT, 36 * 3).apply {
                for (i in 0 until 36) spot(PAD + i % 9 * SLOT, PAD + i / 9 * SLOT, 17, 17, Theme.slot)
            }
        }
    }
}
