package dev.omega24.geode.module.storage

import dev.omega24.geode.data.Calculator
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.KeepMenuUntilLoaded
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Names
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.Shelf
import dev.omega24.geode.game.StorageContents
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Layers
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.key
import dev.omega24.geode.hud.light
import dev.omega24.geode.module.storage.Packing.BETWEEN
import dev.omega24.geode.module.storage.Packing.MARGIN
import dev.omega24.geode.module.storage.Size.Companion.PAD
import dev.omega24.geode.module.storage.Size.Companion.SLOT
import dev.omega24.geode.ui.Clickable
import dev.omega24.geode.ui.Clicks
import dev.omega24.geode.ui.OriginalButton
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import net.minecraft.util.ARGB
import net.minecraft.util.Util
import net.minecraft.world.item.ItemStack
import java.util.WeakHashMap
import kotlin.math.max

/** What stays while you go from page to page: each page of Hypixel is a new screen. */
class View(
    val readsLore: () -> Boolean,
    val showsIdeas: () -> Boolean,
    val pages: () -> String,
    val hasAll: () -> Boolean,
    val mark: (Shelf) -> Unit,
) {
    var scroll = 0
    var search = ""

    /** The page that you asked for, until it is open or the server lets you wait too long. */
    var asked: Asked? = null
}

/** [key] is that of the page, and [from] the tab that you see again when it does not come. */
class Asked(val key: String, val from: Tab) {
    val at = Util.getMillis()
}

/** A screen that is the board. */
interface HasBoard {
    val board: Board
}

/** The line at the bottom. It is a part of the HUD, because the HUD lies over a screen and it has to cover the bars. */
class Bar : HudPart("bar", Zone.OVER, 0) {
    override val kind get() = PartKind.PICTURE
    private val board get() = (Minecraft.getInstance().gui.screen() as? HasBoard)?.board
    override val width get() = 0
    override val height get() = 0
    override val visible get() = board != null
    override val isAlone get() = false
    override val hasCard get() = true
    override val hidesStrip get() = !card

    override fun Canvas.draw() {
        board?.run { bar(card) }
    }
}

/**
 * All pages of one tab at once, as large as it takes to have them all in sight. Your own items stand below them in the
 * middle, and the search is on the line at the bottom.
 * [live] is the page that the server has open; its slots are left to the menu, right where the page stands. When you ask
 * for another one, that one has the frame at once, and no page has slots until the server has opened it.
 * With [hasMenu] a menu of Hypixel is open. [held] is the item on the mouse.
 */
class Board(
    private val view: View,
    private val clicks: Clicks,
    private val screen: Screen,
    private val live: Pair<Shelf.StorageKind, Int>?,
    private val hasMenu: Boolean,
    private val held: () -> ItemStack,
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
        val isServed = live == shelf.kind to shelf.number
        val isLive get() = isServed && view.asked == null

        /** What is in a page that you have not opened yet is not known. */
        val isKnown = shelf.read > 0 || isServed
        val name = Names.of(shelf)
        var x = 0
        var y = 0
        val height get() = size.height(rows(shelf))
        val backs = backs(true)

        /** For the page that is open: the menu colours the slots itself. */
        val plain by lazy { backs(false) }
        val matches get() = shelf.items.count(::wants)

        private var cutFor: Size? = null
        var head = ""
            private set
        var free = ""
            private set

        /** Fits the name into the headline, beside the free slots and the place for what the page is worth. */
        fun fit(width: Int) {
            if (cutFor === size) return
            cutFor = size
            free = when {
                shelf.read == 0L -> "?"
                size.scale == 1f -> "${shelf.free} free"
                else -> "${shelf.free}"
            }
            val font = Minecraft.getInstance().font
            val room = width - font.width(free) - WORTH
            // The number is what tells two pages apart, so it is never what is cut off.
            val short = SHORT[shelf.kind].orEmpty()
            val names = if (name != shelf.title) {
                listOf(name)
            } else {
                listOf(name, "$short ${shelf.number}", "${short.take(1)}${shelf.number}")
            }
            head = names.firstOrNull { font.width(it) <= room } ?: font.plainSubstrByWidth(names.last(), room)
        }

        private fun backs(isTinted: Boolean) =
            Shape(9 * SLOT, rows(shelf) * SLOT, 6 * shelf.items.size.coerceAtLeast(1)).apply {
                if (!isKnown) return@apply
                shelf.items.forEachIndexed { i, stack ->
                    val left = i % 9 * SLOT
                    val top = i / 9 * SLOT
                    spot(left, top, 17, 17, Theme.slot)
                    if (isTinted) Rarity.of(stack)?.let { spot(left, top, 17, 17, ARGB.color(TINT, it.color)) }
                }
            }
    }

    private var panels = emptyList<Panel>()

    /** The button to the menu of Hypixel: at the left of the first page, or before the tabs where that has no room. */
    var spare = CORNER
        private set

    private val tabsAt get() = if (spare == CORNER) MARGIN + TAB + BETWEEN else MARGIN

    private var tab = Tab()

    /** The pages of the tab. While you arrange, those that you can add come after them. */
    private var shown = emptyList<Panel>()

    /** The page that the server has open, while it is on this tab. */
    private var open: Panel? = null

    /** The one with the frame: the page that you asked for, else the open one. */
    private var framed: Panel? = null

    /** Whether you see the slots of the open page. */
    val hasOpen get() = used != null
    private var isOpened = false
    private var size = Size(1, 1)
    private var room = Room.of(screen.width, screen.height)

    /** Where the pages end; above your items when they scroll. */
    private var clip = 0

    /** Whether the buttons are beside the tabs, as there is no room beside the search. */
    private var isOnTop = false

    /** While you put a layout together. The slots are out of the way then. */
    private var isArranging = false
    private var chosen = emptySet<String>()
    private var dragged: Panel? = null
    private var places = emptyList<Finder.Place>()

    /** One stack for each kind, to show with an idea. */
    private val icons = HashMap<Any, ItemStack>()
    private var ideas = emptyList<Idea>()

    /** The idea that you clicked shows its items like a search does. */
    private var idea: Idea? = null
    private val wanted = WeakHashMap<ItemStack, Boolean>()
    private var finder = Finder("", false)
    private var sum: Double? = null
    private var isOld = true

    /** Why a click did nothing, and until when it says so. */
    private var says = ""
    private var saysUntil = 0L

    /** What gets the name that you are typing. */
    private class Naming(val title: String, val old: String, val set: (String) -> Unit)

    private var naming: Naming? = null
    private lateinit var box: EditBox

    /** Your own items, where no menu draws them. */
    private val own by lazy { List(OWN_SLOTS) { ItemPicture() } }

    /** Whether you type; then no key may do anything else. */
    val isTyping get() = box.isFocused

    private val gui get() = Minecraft.getInstance().window.guiScale
    private val font get() = Minecraft.getInstance().font
    private val line get() = screen.height - Room.STRIP
    private val fieldX get() = (screen.width - FIELD) / 2

    fun open(): EditBox {
        box = EditBox(font, fieldX + 5, line + 5, FIELD - 10, 9, Component.literal("Search"))
        box.setBordered(false)
        box.setMaxLength(60)
        box.value = view.search
        box.setHint(Component.literal(HINT))
        box.setResponder {
            if (naming != null) return@setResponder
            view.search = it
            idea = null
            isOld = true
        }
        // A new size of the window makes it again, and then you may be on another tab.
        if (!isOpened) arrive()
        renew()
        show()
        return box
    }

    private fun arrive() {
        isOpened = true
        giveUp()
        val (kind, number) = live ?: return
        val key = Shelf(kind, number, emptyList(), 0).key
        if (view.asked?.key == key) view.asked = null
        if (view.asked == null) follow(kind, key)
    }

    /** You sent [command]: when it opens a page, you see that page at once, as it was. */
    fun asked(command: String) {
        val shelf = StorageContents.shelves.firstOrNull { it.command == command } ?: return
        view.asked = Asked(shelf.key, view.asked?.from ?: Layouts.tab(view.hasAll()))
        follow(shelf.kind, shelf.key)
        renew()
        show()
    }

    /** The page that you asked for does not come any more. */
    private fun giveUp() {
        val asked = view.asked ?: return
        if (KeepMenuUntilLoaded.isComing || Util.getMillis() - asked.at <= KeepMenuUntilLoaded.ANSWER_MS) return
        view.asked = null
        if (Layouts.tab(view.hasAll()) != asked.from) Layouts.open(asked.from)
        isOld = true
    }

    /** The page with the frame should be in sight. */
    private fun show() {
        val page = framed ?: return
        if (page.y < room.start) view.scroll += page.y - room.start
        if (page.y + page.height > clip) view.scroll += page.y + page.height - clip
        place()
    }

    /** To the tab of the page that you open. */
    private fun follow(kind: Shelf.StorageKind, key: String) {
        val now = Layouts.tab(view.hasAll())
        val next = now.after(kind, now.layout != null && key in Layouts.pages(now.layout))
        if (next == now) return
        Layouts.open(next)
        view.scroll = 0
    }

    fun say(why: String) {
        says = why
        saysUntil = Util.getMillis() + SAYS_MS
    }

    /** After a page has changed. */
    fun changed() {
        isOld = true
    }

    private fun renew() {
        isOld = false
        sum = Calculator.of(view.search)
        finder = Finder(if (sum == null) view.search else "", view.readsLore())
        wanted.clear()
        val old = panels.associateBy { it.shelf }
        panels = StorageContents.shelves.filter { it.at == null }.map { shelf ->
            old[shelf]?.takeIf { it.name == Names.of(shelf) } ?: Panel(shelf)
        }
        tab = Layouts.tab(view.hasAll())
        chosen = tab.layout
            ?.let(Layouts::pages)
            .orEmpty()
            .toSet()
        shown = pages(tab)
        if (isArranging) shown = shown + (panels - shown.toSet())
        open = shown.firstOrNull { it.isServed }
        framed =
            view.asked?.let { asked -> shown.firstOrNull { it.shelf.key == asked.key } } ?: open?.takeIf { it.isLive }
        count()
        places = finder.places()
        ideas = if (!view.showsIdeas()) {
            emptyList()
        } else {
            icons.clear()
            Ideas.of(StorageContents.shelves.map(::page))
        }
        place()
    }

    private fun pages(tab: Tab) = when {
        tab.layout != null -> Layouts.pages(tab.layout).mapNotNull { key -> panels.firstOrNull { it.shelf.key == key } }
        tab.kind != null -> panels.filter { it.shelf.kind == tab.kind }
        else -> panels
    }

    /** How many slots of each tab have what you look for; empty while you look for nothing. */
    private var finds = emptyMap<Tab, Int>()

    private fun count() {
        finds = if (isLooking) allTabs().associateWith { tab -> pages(tab).sumOf { it.matches } } else emptyMap()
    }

    /** Those of Geode first, then yours. */
    private fun allTabs() = listOfNotNull(Tab().takeIf { view.hasAll() }) +
        TITLES.keys.map { Tab(it) } + Layouts.names.map { Tab(layout = it) }

    private fun page(shelf: Shelf): Page {
        val things = shelf.items.filter { !it.isEmpty }.map { stack ->
            val kind = Same(stack)
            icons.putIfAbsent(kind, stack)
            Thing(kind, stack.plainName, stack.count, stack.maxStackSize, Sacks.count(SkyItems.id(stack)) != null)
        }
        return Page(Names.of(shelf), if (shelf.read == 0L) 0 else shelf.free, things)
    }

    private fun wants(stack: ItemStack): Boolean {
        val idea = idea ?: return finder.has(stack)
        return !stack.isEmpty && wanted.getOrPut(stack) { Same(stack) in idea.kinds }
    }

    private val isLooking get() = idea != null || !finder.isEmpty

    /** The largest size that has all pages in sight. In a window that is too small for that they scroll. */
    private fun place() {
        isOnTop = buttonsWidth() > fieldX - MARGIN
        room =
            Room.of(screen.width, screen.height, TAB + BETWEEN, if (view.showsIdeas()) BETWEEN + Room.OWN_WIDTH else 0)
        val sizes = when (view.pages()) {
            "full" -> gui..gui
            "small" -> (gui + 1) / 2 downTo 1
            else -> gui downTo 1
        }
        val all = Packing.largest(shown.map { rows(it.shelf) }, sizes, gui, room)
        clip = if (all == null) room.top - BETWEEN else room.bottom
        // Not all are in sight: those with what you look for come first.
        val order = if (all != null || finder.isEmpty) shown else shown.sortedByDescending { it.matches > 0 }
        val packed = all ?: Packing.endless(order.map { rows(it.shelf) }, Size(sizes.last, gui), room)
        size = packed.size
        val left = packed.places.minOfOrNull { it.first } ?: room.from
        val top = packed.places.minOfOrNull { it.second } ?: room.top
        spare = if (left < Packing.LEFT) CORNER else OriginalButton.beside(left, top)
        view.scroll = view.scroll.coerceIn(0, max(0, packed.end - clip))
        for ((panel, at) in order.zip(packed.places)) {
            panel.x = at.first
            panel.y = at.second - view.scroll
        }
    }

    fun scroll(by: Int) {
        view.scroll -= by
        place()
    }

    private val used get() = open?.takeIf { it.isLive && !isArranging }

    private fun left(page: Panel, index: Int) = page.x + PAD + index % 9 * SLOT * size.scale

    private fun top(page: Panel, index: Int) = page.y + size.head + index / 9 * SLOT * size.scale

    /** Where slot [index] of the open page stands; null while that page is not known yet. */
    fun slot(index: Int) = used?.takeIf { index in it.shelf.items.indices }?.let {
        left(it, index).toInt() to top(it, index).toInt()
    }

    /** The same for your own items; the hotbar is the lowest row. */
    fun ownSlot(index: Int) =
        room.from + Room.OWN_PAD + index % 9 * SLOT to room.top + Room.OWN_PAD + index / 9 * SLOT

    fun isOwn(x: Int, y: Int) = x in room.from until room.from + Room.OWN_WIDTH && y >= room.top

    /** Whether the slot of the open page that stands at [left], [top] is the one under [x], [y]. */
    fun isSlot(left: Int, top: Int, x: Int, y: Int): Boolean {
        val page = used ?: return false
        if (y !in room.start until clip) return false
        val index = cell(page, x, y) ?: return false
        return left == left(page, index).toInt() && top == top(page, index).toInt()
    }

    /** Draws what the menu has for slot [index], which it puts at [x], [y], in the size of the page. */
    fun Canvas.inPage(index: Int, x: Int, y: Int, draw: () -> Unit) {
        val page = used ?: return
        at(left(page, index), top(page, index), size.scale) { at(-x.toFloat(), -y.toFloat()) { draw() } }
    }

    fun Canvas.clipped(draw: () -> Unit) {
        graphics.enableScissor(0, room.start, screen.width, clip)
        draw()
        graphics.disableScissor()
    }

    /** The slot of [panel] that is at [x], [y]. In whole numbers, so what is lit is what is clicked. */
    private fun cell(panel: Panel, x: Int, y: Int): Int? {
        val left = x - panel.x - PAD
        val top = y - panel.y - size.head
        if (left < 0 || top < 0) return null
        val column = left * gui / (SLOT * size.dots)
        val index = top * gui / (SLOT * size.dots) * 9 + column
        return index.takeIf { column < 9 && it in panel.shelf.items.indices }
    }

    fun Canvas.draw() {
        giveUp()
        if (isOld) renew()
        if (shown.isEmpty()) {
            text(
                "Open your storage once: /storage. Geode remembers each page that you open.",
                MARGIN + 1,
                room.start + 4,
                Theme.quiet,
            )
        }
        val seen = shown.filter { it.y < clip && it.y + it.height > room.start }
        clipped { pages(seen) }
        seen.forEach { if (isArranging) handle(it) else hover(it) }
        own()
        if (view.showsIdeas()) ideas()
        dragged?.let { graphics.setTooltipForNextFrame(font, Component.literal(it.name), mouseX, mouseY) }
        // Without the HUD there is nobody else to draw it.
        if (!Boards.place.inSkyBlock) bar(hasGround = true)
        if (Util.getMillis() < saysUntil) {
            graphics.setTooltipForNextFrame(font, Component.literal(says), mouseX, mouseY)
        }
    }

    /**
     * The line at the bottom: sacks and chests that the search found, the search, buttons. The tabs are at the top, but
     * whatever can be clicked is drawn in one go.
     */
    fun Canvas.bar(hasGround: Boolean) {
        // The bars below must not shine through the words.
        if (hasGround) fill(0, line, screen.width, Room.STRIP, ARGB.opaque(Theme.strip))
        field()
        val away = places.filter { it.isAway() }
        if (away.isNotEmpty()) away(away)
        tabs()
        buttons()
        // The game draws it below both lines, and it would look as if it were gone.
        val held = held()
        if (mouseY in MARGIN + TAB + 8 until line - 8 || held.isEmpty) return
        graphics.item(held, mouseX - 8, mouseY - 8)
        graphics.itemDecorations(font, held, mouseX - 8, mouseY - 8)
    }

    private fun Canvas.field() {
        at(fieldX.toFloat(), line + 1f) {
            tile(FIELD, 16, Theme.slot, if (isTyping) Theme.selectedTop else Theme.cardEdge, cut = 1)
        }
        val sum = sum
        val total = when {
            naming != null -> "Enter keeps it"
            isArranging -> "Click adds, drag moves"
            sum != null -> "= " + number(sum)
            finder.isEmpty -> ""
            places.isEmpty() -> "Nowhere"
            places.size == 1 -> "%,d in 1 place".format(places[0].count)
            else -> "%,d in %d places".format(places.sumOf { it.count }, places.size)
        }
        val width = font.width(total)
        textRight(total, fieldX + FIELD - 5, line + 5, if (total.startsWith("=")) Theme.green else Theme.quiet)
        box.width = FIELD - 10 - if (width == 0) 0 else width + 6
        box.setHint(Component.literal(if (width == 0) HINT else ""))
        box.extractRenderState(graphics, mouseX, mouseY, 0f)
    }

    /** The tabs tell of the pages, and your own items are in sight. */
    private fun Finder.Place.isAway() = name != Finder.INVENTORY && (shelf == null || shelf.at != null)

    /** How many of [away] were passed over to see the others. */
    private var passed = 0

    /** What the search found where no page shows it: in sacks and chests. */
    private fun Canvas.away(away: List<Finder.Place>) {
        val end = fieldX - BETWEEN - MORE - BETWEEN
        if (passed >= away.size) passed = 0
        var x = MARGIN
        var count = 0
        for (place in away.drop(passed)) {
            val shelf = place.shelf
            val name = if (shelf?.at != null) "Chest" else place.name
            val words = font.plainSubstrByWidth("$name %,d".format(place.count), end - MARGIN - 10)
            val width = font.width(words) + 10
            if (x + width > end) break
            if (shelf == null) {
                text(words, x + 5, line + 5, Theme.aqua)
            } else {
                button(words, x, line + 2, width, TAB) { view.mark(shelf) }
                shelf.at?.takeIf { over(x, line + 2, width, TAB) }?.let {
                    val at = Component.literal("Mark the chest at ${it.x} ${it.y} ${it.z}")
                    graphics.setTooltipForNextFrame(font, at, mouseX, mouseY)
                }
            }
            x += width + BETWEEN
            count++
        }
        if (count < away.size) button("+${away.size - count}", x, line + 2, MORE, TAB) { passed += max(1, count) }
    }

    private class TabPlace(val tab: Tab, val x: Int, val width: Int)

    private var tabs = emptyList<TabPlace>()

    private fun tabAt(x: Int, y: Int) =
        tabs.firstOrNull { x in it.x until it.x + it.width && y in MARGIN until MARGIN + TAB }?.tab

    private fun wide(words: String) = font.width(words) + 10

    private fun buttonsWidth() = if (Layouts.names.isEmpty()) 0 else wide(ARRANGE) + BETWEEN

    // shortcut: one line, so about eight layouts of your own; let it scroll when somebody has more.
    private fun Canvas.tabs() {
        val all = allTabs()
        // Three digits, so the tabs do not move with each letter that you type.
        val count = if (isLooking) font.width(" 000") else 0
        val space = screen.width - MARGIN - tabsAt - TAB - if (isOnTop) buttonsWidth() else 0

        fun title(tab: Tab, titles: Map<Shelf.StorageKind, String>) =
            tab.layout ?: tab.kind?.let(titles::getValue) ?: ALL

        fun length(titles: Map<Shelf.StorageKind, String>, tabs: List<Tab> = all) =
            tabs.sumOf { wide(title(it, titles)) + count + BETWEEN }
        val titles = if (length(TITLES) <= space) TITLES else SHORT_TITLES
        // Only names of your own are cut, each to the same share of what is left.
        val (own, fixed) = all.partition { it.layout != null }
        val share = if (length(titles) <= space) Int.MAX_VALUE else (space - length(titles, fixed)) / own.size - BETWEEN
        var x = tabsAt
        tabs = all.map { one ->
            val width = wide(title(one, titles)) + count
            val place = TabPlace(one, x, if (one.layout == null) width else minOf(width, share))
            place.also { x += it.width + BETWEEN }
        }
        for (place in tabs) {
            val words = font.plainSubstrByWidth(title(place.tab, titles), place.width - count - 4)
            tab(place, words)
        }
        button("+", x, MARGIN, TAB, TAB) {
            name(
                Naming("the new layout", "") {
                    val name = it.take(LONGEST)
                    if (name.isEmpty()) return@Naming
                    if (name !in Layouts.names) Layouts.set(name, emptyList())
                    choose(Tab(layout = name))
                    isArranging = true
                },
            )
        }
    }

    private fun Canvas.tab(place: TabPlace, words: String) {
        val isLit = place.tab == tab || over(place.x, MARGIN, place.width, TAB)
        at(place.x.toFloat(), MARGIN.toFloat()) {
            key(place.width, TAB, isLit)
            text(words, 5, 3, if (isLit) Theme.text else Theme.quiet)
            finds[place.tab]?.let { textRight("$it", place.width - 5, 3, if (it > 0) Theme.aqua else Theme.quiet) }
        }
        spot(place.x, MARGIN, place.width, TAB) { choose(place.tab) }
    }

    private fun Canvas.buttons() {
        if (tab.layout == null) return
        val x = screen.width - MARGIN - wide(ARRANGE)
        val y = if (isOnTop) MARGIN else line + 2
        button(if (isArranging) "Done" else ARRANGE, x, y, wide(ARRANGE), TAB, isArranging) {
            if (isArranging) {
                choose(tab)
            } else {
                isArranging = true
                isOld = true
            }
        }
    }

    /** Only what you see changes; the menu stays open. A layout that was left without pages goes. */
    private fun choose(new: Tab) {
        val old = tab.layout
        if (isArranging && old != null && Layouts.pages(old).isEmpty()) Layouts.remove(old)
        isArranging = false
        dragged = null
        view.scroll = 0
        Layouts.open(new)
        isOld = true
    }

    private fun arrange(change: MutableList<String>.() -> Unit) {
        val name = tab.layout ?: return
        Layouts.set(name, Layouts.pages(name).toMutableList().apply(change))
        isOld = true
    }

    /** Where the page that you drag was let go. Returns whether there was one. */
    fun drop(x: Int, y: Int): Boolean {
        val page = dragged ?: return false
        dragged = null
        val target = shown.firstOrNull { x in it.x until it.x + size.width && y in it.y until it.y + it.height }
        if (target != null && target !== page && target.shelf.key in chosen) {
            arrange {
                val to = indexOf(target.shelf.key)
                remove(page.shelf.key)
                add(to, page.shelf.key)
            }
        }
        return true
    }

    /** One page while you arrange: a dark one can be added; the others can be dragged, and taken out. */
    private fun Canvas.handle(panel: Panel) {
        val key = panel.shelf.key
        val isIn = key in chosen
        val isOver = over(panel.x, panel.y, size.width, panel.height) && mouseY in room.start until clip
        if (!isIn && !isOver) spot(panel.x, panel.y, size.width, panel.height, Theme.hide)
        if (isOver || dragged === panel) {
            val isTarget = isIn && dragged != null && dragged !== panel
            at(panel.x.toFloat(), panel.y.toFloat()) {
                tile(size.width, panel.height, Theme.selected, if (isTarget) Theme.aqua else Theme.selectedTop)
            }
        }
        if (mouseY !in room.start until clip) return
        if (!isIn) return spot(panel.x, panel.y, size.width, panel.height) { arrange { add(key) } }
        spot(panel.x, panel.y, size.width, panel.height) { dragged = panel }
        if (isOver && dragged == null) {
            button("x", panel.x + size.width - 11, panel.y, 11, 11) { arrange { remove(key) } }
        }
    }

    private fun number(value: Double) = if (value % 1 == 0.0) "%,.0f".format(value) else "%,.2f".format(value)

    private fun Canvas.hover(panel: Panel) {
        if (mouseY !in room.start until clip) return
        if (!panel.isLive && panel.shelf.key != view.asked?.key) {
            // Hypixel opens only one page, so a click on another one asks for that.
            spot(panel.x, panel.y, size.width, panel.height) {
                Menus.keepCursor()
                panel.shelf.command?.let(Chats::send)
            }
        }
        if (!over(panel.x, panel.y, size.width, panel.height)) return
        if (mouseY < panel.y + size.head && panel.head != panel.name) {
            graphics.setTooltipForNextFrame(font, Component.literal(panel.name), mouseX, mouseY)
        }
        // The menu itself lights the slots of the open page and tells what is in them.
        if (panel.isLive || !panel.isKnown) return
        val index = cell(panel, mouseX, mouseY) ?: return
        at(left(panel, index), top(panel, index), size.scale) { light(0, 0) }
        val stack = panel.shelf.items[index]
        if (!stack.isEmpty) graphics.setTooltipForNextFrame(font, stack, mouseX, mouseY)
    }

    /** One layer after the other, as nothing in a layer overlaps. The slots of the open page are left to the menu. */
    private fun Canvas.pages(pages: List<Panel>) {
        fun layer(pages: List<Panel>, draw: (Panel) -> Unit) = Layers.flat(graphics) {
            for (page in pages) at(page.x.toFloat(), page.y.toFloat()) { draw(page) }
        }

        val closed = if (isArranging) pages else pages.filter { !it.isLive }

        fun items(pages: List<Panel>, draw: (Panel, Int, ItemStack, Int, Int) -> Unit) = layer(pages) { page ->
            at(PAD.toFloat(), size.head.toFloat(), size.scale) {
                page.shelf.items.forEachIndexed { i, stack ->
                    if (!stack.isEmpty) draw(page, i, stack, i % 9 * SLOT, i / 9 * SLOT)
                }
            }
        }
        val found = if (isLooking) pages.filter { it.matches > 0 } else emptyList()
        layer(pages) {
            val edge = when (it) {
                in found -> Theme.aqua
                framed -> Theme.selectedTop
                else -> Theme.cardEdge
            }
            tile(size.width, it.height, Theme.card, edge)
        }
        layer(pages) { page ->
            title(page, page in found)
            at(PAD.toFloat(), size.head.toFloat(), size.scale) {
                (if (page in closed) page.backs else page.plain).draw(graphics)
            }
            if (!page.isKnown) unknown(page)
        }
        items(closed) { page, i, stack, x, y -> page.pictures[i].draw(graphics, stack, x, y) }
        items(closed) { page, i, _, x, y ->
            val count = page.counts[i]
            if (count.isNotEmpty()) text(count, x + 17 - font.width(count), y + 9)
        }
        if (!isLooking) return
        items(closed.filter { it in found }) { _, _, stack, x, y -> shade(x, y, stack) }
        layer(closed.filter { it !in found }) { spot(0, 0, size.width, it.height, Theme.hide) }
    }

    private fun Canvas.title(panel: Panel, isFound: Boolean) {
        val color = when {
            isFound -> Theme.aqua
            panel === framed -> Theme.title
            else -> Theme.text
        }
        at(PAD + 1f, 2f, size.title) {
            val width = ((size.width - 2 * PAD - 2) / size.title).toInt()
            panel.fit(width)
            text(panel.head, 0, 0, color)
            // The button that takes it out of the layout is there.
            if (!isArranging) textRight(panel.free, width, 0, Theme.quiet)
        }
    }

    private fun Canvas.unknown(panel: Panel) {
        val middle = size.head + (panel.height - size.head - PAD - 8 * size.title) / 2
        at(size.width / 2f, middle, size.title) {
            text(UNKNOWN, -font.width(UNKNOWN) / 2, 0, Theme.quiet)
        }
    }

    /** While you look for something: a frame around it, and the rest goes dark. */
    fun Canvas.shade(x: Int, y: Int, stack: ItemStack) {
        if (!isLooking || stack.isEmpty) return
        if (wants(stack)) {
            light(x, y)
        } else {
            spot(x, y, 17, 17, Theme.hide)
        }
    }

    /** The panel for your own items. A menu has them itself; without one they are only to look at. */
    private fun Canvas.own() {
        at(room.from.toFloat(), room.top.toFloat()) {
            tile(Room.OWN_WIDTH, Room.OWN_HEIGHT)
            OWN.draw(graphics)
        }
        if (hasMenu) return
        val inventory = Minecraft.getInstance().player?.inventory ?: return
        for (i in 0 until OWN_SLOTS) {
            val stack = inventory.getItem(if (i < OWN_SLOTS - 9) i + 9 else i - (OWN_SLOTS - 9))
            if (stack.isEmpty) continue
            val (x, y) = ownSlot(i)
            own[i].draw(graphics, stack, x, y)
            graphics.itemDecorations(font, stack, x, y)
            shade(x, y, stack)
            if (over(x, y, 17, 17)) {
                light(x, y)
                graphics.setTooltipForNextFrame(font, stack, mouseX, mouseY)
            }
        }
    }

    private fun Canvas.ideas() {
        val x = room.from + Room.OWN_WIDTH + BETWEEN
        val width = minOf(Room.OWN_WIDTH, screen.width - MARGIN - x)
        at(x.toFloat(), room.top.toFloat()) { tile(width, Room.OWN_HEIGHT) }
        val title = if (ideas.isEmpty()) "Nothing to sort" else "Sort ideas"
        text(font.plainSubstrByWidth(title, width - 8), x + 4, room.top + 3, Theme.title)
        ideas.take((Room.OWN_HEIGHT - LINE - 3) / IDEA).forEachIndexed { i, one ->
            idea(one, x + 3, room.top + 2 + LINE + i * IDEA, width - 6)
        }
    }

    private fun Canvas.idea(one: Idea, x: Int, y: Int, width: Int) {
        val isLit = one === idea || over(x, y, width, IDEA - 1)
        spot(x, y, width, IDEA - 1, if (isLit) Theme.cardEdge else Theme.slot)
        icons[one.kinds.first()]?.let { graphics.item(it, x + 2, y + 2) }
        text(font.plainSubstrByWidth(one.title, width - 24), x + 21, y + 1)
        text(font.plainSubstrByWidth(one.text, width - 24), x + 21, y + 11, Theme.quiet)
        if (over(x, y, width, IDEA - 1)) {
            graphics.setTooltipForNextFrame(font, Component.literal(one.text), mouseX, mouseY)
        }
        spot(x, y, width, IDEA - 1) {
            idea = if (idea === one) null else one
            wanted.clear()
            count()
        }
    }

    /**
     * A press on something of the board. With an item on the mouse only another tab is fine, as the menu stays open:
     * another page or another view would lose it.
     */
    fun click(x: Int, y: Int, button: Int): Boolean {
        if (button == RIGHT) return rename(x, y)
        if (button != LEFT) return false
        if (x in fieldX until fieldX + FIELD && y >= line && !box.isMouseOver(x.toDouble(), y.toDouble())) {
            screen.setFocused(box)
            return true
        }
        if (!clicks.has(x, y)) return false
        if (held().isEmpty || tabAt(x, y) != null) return clicks.click(x, y)
        say("Put the item down first")
        return true
    }

    /** A right click on the name of a page or a layout changes it. */
    private fun rename(x: Int, y: Int): Boolean {
        tabAt(x, y)?.let { tab ->
            // Those of Geode keep their names.
            val old = tab.layout ?: return true
            name(Naming(old, old) { if (it.isNotEmpty()) Layouts.rename(old, it) })
            return true
        }
        val panel = shown.firstOrNull {
            y in room.start until clip && x in it.x until it.x + size.width && y in it.y until it.y + size.head
        }
        val shelf = panel?.shelf ?: return false
        name(Naming(shelf.title, Names.of(shelf).takeIf { it != shelf.title }.orEmpty()) { Names.set(shelf, it) })
        return true
    }

    private fun name(new: Naming) {
        naming = new
        box.value = new.old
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
        private const val LEFT = 1
        private const val RIGHT = 3
        private const val FIELD = Room.OWN_WIDTH
        private const val HINT = "Search or sum, Ctrl+F"
        private const val ALL = "All"
        private const val ARRANGE = "Arrange"
        private const val UNKNOWN = "not opened"
        private const val TAB = 14

        private val CORNER = ScreenRectangle(MARGIN, MARGIN, TAB, TAB)
        private const val MORE = 24
        private const val LONGEST = 16
        private const val OWN_SLOTS = 36
        private const val LINE = 11
        private const val IDEA = 21
        private const val TINT = 64
        private const val SAYS_MS = 2000

        /** Kept free in the headline for what a page is worth, such as `1.2M`. */
        private const val WORTH = 26
        private val TITLES = mapOf(Shelf.StorageKind.ENDER to "Ender chest", Shelf.StorageKind.BACKPACK to "Backpacks")

        /** For a line that is too short for the others. */
        private val SHORT_TITLES = mapOf(Shelf.StorageKind.ENDER to "Ender", Shelf.StorageKind.BACKPACK to "Packs")
        private val SHORT = mapOf(Shelf.StorageKind.ENDER to "Ender", Shelf.StorageKind.BACKPACK to "Pack")

        private fun rows(shelf: Shelf) = (shelf.items.size + 8) / 9

        private val OWN by lazy {
            Shape(Room.OWN_WIDTH, Room.OWN_HEIGHT, OWN_SLOTS * 3).apply {
                for (i in 0 until OWN_SLOTS) {
                    spot(Room.OWN_PAD + i % 9 * SLOT, Room.OWN_PAD + i / 9 * SLOT, 17, 17, Theme.slot)
                }
            }
        }
    }
}
