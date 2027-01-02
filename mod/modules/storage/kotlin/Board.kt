package dev.omega24.geode.module.storage

import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.KeepMenuUntilLoaded
import dev.omega24.geode.game.Names
import dev.omega24.geode.game.Shelf
import dev.omega24.geode.game.StorageContents
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.module.storage.Packing.BETWEEN
import dev.omega24.geode.module.storage.Packing.MARGIN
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
import kotlin.math.max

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
    private val search = Search(view)
    private val field = SearchField(screen, view) {
        search.turn(null)
        isOld = true
    }
    private val arranging = Arranging(clicks) { isOld = true }
    private val tabs = Tabs(clicks)
    private val away = Away(view, clicks)
    private val pages = Pages(view, search, clicks)
    private val own = Own(search, clicks)
    private var panels = emptyList<Panel>()

    /** The button to the menu of Hypixel: at the left of the first page, or before the tabs where that has no room. */
    var spare = CORNER
        private set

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
    private var room = Room.of(screen.width, screen.height)

    /** Where the pages end; above your items when they scroll. */
    private var clip = 0

    /** How far they can scroll. */
    private var most = 0

    /** Whether the buttons are beside the tabs, as there is no room beside the search. */
    private var isOnTop = false
    private var isOld = true

    /** How many slots of each tab have what you look for; empty while you look for nothing. */
    private var finds = emptyMap<Tab, Int>()

    /** Why a click did nothing, and until when it says so. */
    private var says = ""
    private var saysUntil = 0L

    private val font get() = Minecraft.getInstance().font
    private val line get() = screen.height - Room.STRIP

    fun open(): EditBox {
        val box = field.open()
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
        search.renew()
        val old = panels.associateBy { it.shelf }
        panels = StorageContents.shelves.filter { it.at == null }.map { shelf ->
            old[shelf]?.takeIf { it.name == Names.of(shelf) }
                ?: Panel(shelf, live == shelf.kind to shelf.number, view, search)
        }
        tab = Layouts.tab(view.hasAll())
        arranging.renew(tab.layout)
        shown = pages(tab)
        if (arranging.isOn) shown = shown + (panels - shown.toSet())
        open = shown.firstOrNull { it.isServed }
        framed =
            view.asked?.let { asked -> shown.firstOrNull { it.shelf.key == asked.key } } ?: open?.takeIf { it.isLive }
        count()
        place()
    }

    private fun pages(tab: Tab) = when {
        tab.layout != null -> Layouts.pages(tab.layout).mapNotNull { key -> panels.firstOrNull { it.shelf.key == key } }
        tab.kind != null -> panels.filter { it.shelf.kind == tab.kind }
        else -> panels
    }

    private fun count() {
        finds = if (search.isLooking) allTabs().associateWith { tab -> pages(tab).sumOf { it.matches } } else emptyMap()
    }

    /** Those of Geode first, then yours. */
    private fun allTabs() = listOfNotNull(Tab().takeIf { view.hasAll() }) +
        Tabs.TITLES.keys.map { Tab(it) } + Layouts.names.map { Tab(layout = it) }

    /** The largest size that has all pages in sight. In a window that is too small for that they scroll. */
    private fun place() {
        isOnTop = buttonsWidth() > field.x - MARGIN
        val beside = if (view.showsIdeas()) BETWEEN + Room.OWN_WIDTH else 0
        room = Room.of(screen.width, screen.height, Tabs.HIGH + BETWEEN, beside)
        val gui = Minecraft.getInstance().window.guiScale
        val sizes = when (view.pages()) {
            "full" -> gui..gui
            "small" -> (gui + 1) / 2 downTo 1
            else -> gui downTo 1
        }
        val all = Packing.largest(shown.map { it.rows }, sizes, gui, room)
        clip = if (all == null) room.top - BETWEEN else room.bottom
        // Not all are in sight: those with what you look for come first.
        val order = if (all != null || !search.hasWords) shown else shown.sortedByDescending { it.matches > 0 }
        val packed = all ?: Packing.endless(order.map { it.rows }, Size(sizes.last, gui), room)
        val left = packed.places.minOfOrNull { it.first } ?: room.from
        val top = packed.places.minOfOrNull { it.second } ?: room.top
        spare = if (left < Packing.LEFT) CORNER else OriginalButton.beside(left, top)
        most = max(0, packed.end - clip)
        view.scroll = view.scroll.coerceIn(0, most)
        for ((panel, at) in order.zip(packed.places)) panel.move(at.first, at.second - view.scroll, packed.size)
    }

    fun scroll(by: Int) {
        view.scroll -= by
        place()
    }

    private val used get() = open?.takeIf { it.isLive && !arranging.isOn }

    /** Where slot [index] of the open page stands; null while that page is not known yet. */
    fun slot(index: Int) = used?.takeIf { index in it.shelf.items.indices }?.let {
        it.left(index).toInt() to it.top(index).toInt()
    }

    /** The same for your own items; the hotbar is the lowest row. */
    fun ownSlot(index: Int) = room.own(index)

    fun isOwn(x: Int, y: Int) = x in room.from until room.from + Room.OWN_WIDTH && y >= room.top

    /** Whether the slot of the open page that stands at [left], [top] is the one under [x], [y]. */
    fun isSlot(left: Int, top: Int, x: Int, y: Int): Boolean {
        val page = used ?: return false
        if (!isInSight(y)) return false
        val index = page.cell(x, y) ?: return false
        return left == page.left(index).toInt() && top == page.top(index).toInt()
    }

    private fun isInSight(y: Int) = y in room.start until clip

    /** Draws what the menu has for slot [index], which it puts at [x], [y], in the size of the page. */
    fun Canvas.inPage(index: Int, x: Int, y: Int, draw: () -> Unit) {
        val page = used ?: return
        at(page.left(index), page.top(index), page.size.scale) { at(-x.toFloat(), -y.toFloat()) { draw() } }
    }

    fun Canvas.shade(x: Int, y: Int, stack: ItemStack) = shade(search, x, y, stack)

    fun Canvas.clipped(draw: () -> Unit) {
        graphics.enableScissor(0, room.start, screen.width, clip)
        draw()
        graphics.disableScissor()
    }

    fun Canvas.draw() {
        giveUp()
        if (isOld) renew()
        if (shown.isEmpty()) text(EMPTY, MARGIN + 1, room.start + 4, Theme.quiet)
        val seen = shown.filter { it.y < clip && it.y + it.height > room.start }
        clipped { with(pages) { pages(seen, framed, arranging.isOn) } }
        if (most > 0 && isInSight(mouseY)) TallTooltip.giveWay()
        hover(seen)
        with(own) {
            own(room, hasMenu)
            if (view.showsIdeas()) ideas(room, screen.width, ::count)
        }
        arranging.dragged?.let { tell(it.name) }
        // Without the HUD there is nobody else to draw it.
        if (!Boards.place.inSkyBlock) bar(hasGround = true)
        if (Util.getMillis() < saysUntil) tell(says)
    }

    private fun Canvas.hover(seen: List<Panel>) {
        if (arranging.isOn) {
            with(arranging) { seen.forEach { handle(it, isInSight(mouseY)) } }
        } else if (isInSight(mouseY)) {
            with(pages) { seen.forEach { hover(it) } }
        }
    }

    private fun Canvas.tell(words: String) =
        graphics.setTooltipForNextFrame(font, Component.literal(words), mouseX, mouseY)

    /**
     * The line at the bottom: sacks and chests that the search found, the search, buttons. The tabs are at the top, but
     * whatever can be clicked is drawn in one go.
     */
    fun Canvas.bar(hasGround: Boolean) {
        // The bars below must not shine through the words.
        if (hasGround) fill(0, line, screen.width, Room.STRIP, ARGB.opaque(Theme.strip))
        val total = when {
            field.isNaming -> "Enter saves"
            arranging.isOn -> "Click adds, drag moves"
            else -> search.total
        }
        with(field) { field(total, this@Board) }
        with(away) { away(search.places, field.x, line + 2) }
        tabs()
        buttons()
        // The game draws it below both lines, and it would look as if it were gone.
        val held = held()
        if (mouseY in MARGIN + Tabs.HIGH + 8 until line - 8 || held.isEmpty) return
        graphics.item(held, mouseX - 8, mouseY - 8)
        graphics.itemDecorations(font, held, mouseX - 8, mouseY - 8)
    }

    private fun Canvas.tabs() {
        val start = if (spare == CORNER) MARGIN + Tabs.HIGH + BETWEEN else MARGIN
        val end = screen.width - MARGIN - if (isOnTop) buttonsWidth() else 0
        val next = with(tabs) { tabs(allTabs(), tab, finds, start until end, ::choose) }
        button("+", next, MARGIN, Tabs.HIGH, Tabs.HIGH) { field.name(Naming("", ::layout)) }
    }

    /** A new one, which is empty: you say at once what is in it. */
    private fun layout(typed: String) {
        val name = typed.take(LONGEST)
        if (name.isEmpty()) return
        if (name !in Layouts.names) Layouts.set(name, emptyList())
        choose(Tab(layout = name))
        arranging.start()
    }

    private fun buttonsWidth() = if (Layouts.names.isEmpty()) 0 else font.width(ARRANGE) + 10 + BETWEEN

    private fun Canvas.buttons() {
        if (tab.layout == null) return
        val x = screen.width - MARGIN - wide(ARRANGE)
        val y = if (isOnTop) MARGIN else line + 2
        button(if (arranging.isOn) "Done" else ARRANGE, x, y, wide(ARRANGE), Tabs.HIGH, arranging.isOn) {
            if (arranging.isOn) choose(tab) else arranging.start()
        }
    }

    /** Only what you see changes; the menu stays open. */
    private fun choose(new: Tab) {
        arranging.stop()
        view.scroll = 0
        Layouts.open(new)
        isOld = true
    }

    /** Where the page that you drag was let go. Returns whether there was one. */
    fun drop(x: Int, y: Int) = arranging.drop(shown.firstOrNull { it.has(x, y) })

    /**
     * A press on something of the board. With an item on the mouse only another tab is fine, as the menu stays open:
     * another page or another view would lose it.
     */
    fun click(x: Int, y: Int, button: Int): Boolean {
        if (button == RIGHT) return rename(x, y)
        if (button != LEFT) return false
        if (field.click(x, y)) return true
        if (!clicks.has(x, y)) return false
        if (held().isEmpty || tabs.at(x, y) != null) return clicks.click(x, y)
        say("Put the item down first")
        return true
    }

    /** A right click on the name of a page or a layout changes it. */
    private fun rename(x: Int, y: Int): Boolean {
        tabs.at(x, y)?.let { tab ->
            // Those of Geode keep their names.
            val old = tab.layout ?: return true
            field.name(Naming(old) { if (it.isNotEmpty()) Layouts.rename(old, it) })
            return true
        }
        val panel = shown.firstOrNull { isInSight(y) && it.has(x, y) && y < it.y + it.size.head }
        val shelf = panel?.shelf ?: return false
        field.name(Naming(Names.of(shelf).takeIf { it != shelf.title }.orEmpty()) { Names.set(shelf, it) })
        return true
    }

    fun key(event: KeyEvent) = field.key(event)

    private companion object {
        const val LEFT = 1
        const val RIGHT = 3
        const val ARRANGE = "Arrange"
        const val EMPTY = "Open /storage once; Geode saves each page you open."
        const val LONGEST = 16
        const val SAYS_MS = 2000
        val CORNER = ScreenRectangle(MARGIN, MARGIN, Tabs.HIGH, Tabs.HIGH)
    }
}
