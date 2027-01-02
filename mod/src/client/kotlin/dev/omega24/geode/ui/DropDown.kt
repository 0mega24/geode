package dev.omega24.geode.ui

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.short
import dev.omega24.geode.loader.SwappableListener
import dev.omega24.geode.ui.components.field
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import net.minecraft.util.ARGB
import net.minecraft.world.item.ItemStack
import kotlin.math.sign

/** One thing to pick, with a picture of [stack] where the look of it matters. */
class Pick(val name: Component, stack: ItemStack?) {
    constructor(name: Component) : this(name, null)

    private val picture = ItemPicture()

    /** Null without a picture. */
    internal val art: (Canvas.() -> Unit)? = stack?.let { { picture.draw(graphics, it, 0, 0) } }
}

/**
 * What you can pick from: [all] of it, which one is on [now], if any, and what a click on one does; a right click does
 * [other], or the same without it.
 */
class Picks(val all: List<Pick>, val now: Int, val other: ((Int) -> Unit)? = null, val pick: (Int) -> Unit)

/**
 * The open list of a control that shows one of many. It hangs on the control, above it where there is no room below, and
 * scrolls when it is longer than the screen. While it is open the screen below gets no click, no key and no letter.
 */
object DropDown {
    private class Opened(val at: ScreenRectangle, val picks: Picks) {
        val hasSearch = picks.all.size >= SEARCHED

        /** What fits the search, each with its place in the whole list. */
        var found = picks.all.withIndex().toList()
        private val rows = picks.all.map { MenuRow(it.name, picture = it.art) {} }
        val high = SmallMenu.high(rows)
        val width = SmallMenu.width(rows)
        var lit = picks.now.coerceAtLeast(0)

        /** The first that is seen, and how many are. */
        var from = maxOf(0, lit - 2)
        var seen = 1
        var box = ScreenRectangle.empty()
        var mouse = -1 to -1

        fun find(text: String) {
            val words = text.trim().split(' ')
            found = picks.all.withIndex().filter { (_, one) ->
                words.all { one.name.string.contains(it, ignoreCase = true) }
            }
            lit = 0
            from = 0
        }
    }

    private var opened: Opened? = null
    private var isOther = false
    val isOpen get() = opened != null
    internal val clicks = Clicks()

    private val search by lazy {
        EditBox(Minecraft.getInstance().font, 0, 0, 10, 9, Component.literal("Search the list")).apply {
            setBordered(false)
            setResponder {
                opened?.find(it)
            }
        }
    }

    /** Hangs the list of [picks] on the control that is [at] this place of the screen. */
    fun open(at: ScreenRectangle, picks: Picks) {
        if (picks.all.isEmpty()) return
        val list = Opened(at, picks)
        opened = null
        search.value = ""
        opened = list
        search.isFocused = list.hasSearch
    }

    /** The field that you wrote in before has the keyboard again. */
    fun close() {
        if (opened == null) return
        opened = null
        search.isFocused = false
        (
            Minecraft
                .getInstance()
                .gui
                .screen()
                ?.focused as? EditBox
        )?.isFocused = true
    }

    internal fun start() = SwappableListener.of(ScreenEvents.AFTER_INIT).register { _, screen, _, _ ->
        close()
        ScreenMouseEvents.allowMouseClick(screen).register { _, click ->
            val list = opened ?: return@register true
            val (x, y) = click.x().toInt() to click.y().toInt()
            isOther = click.button() == InputConstants.MOUSE_BUTTON_RIGHT
            if (!list.box.containsPoint(x, y)) close() else clicks.click(x, y)
            isOther = false
            false
        }
        ScreenMouseEvents.allowMouseScroll(screen).register { _, _, _, _, by ->
            opened?.let { it.from -= by.sign.toInt() * NOTCH } == null
        }
        ScreenKeyboardEvents.allowKeyPress(screen).register { _, event -> opened?.let { press(it, event) } == null }
        ScreenKeyboardEvents.allowCharType(screen).register { _, event ->
            opened?.let { if (it.hasSearch) search.charTyped(event) } == null
        }
        ScreenEvents.afterExtract(screen).register { _, graphics, mouseX, mouseY, _ ->
            val list = opened ?: return@register
            val game = Minecraft.getInstance()
            clicks.draw(mouseX, mouseY) {
                graphics.nextStratum()
                Canvas(graphics, game.font, game.window.guiScale, 0f).draw(screen, list)
            }
        }
        ScreenEvents.remove(screen).register { close() }
    }

    private fun press(list: Opened, event: KeyEvent) {
        val found = list.found
        when (event.key()) {
            InputConstants.KEY_ESCAPE -> {
                close()
            }

            InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                found.getOrNull(list.lit)?.let {
                    pick(list, it.index)
                }
            }

            InputConstants.KEY_UP -> {
                move(list, list.lit - 1, found.size)
            }

            InputConstants.KEY_DOWN -> {
                move(list, list.lit + 1, found.size)
            }

            else -> {
                if (list.hasSearch) search.keyPressed(event) else jump(list, event.shortcutKey())
            }
        }
    }

    /** From the last one it goes on with the first. */
    private fun move(list: Opened, to: Int, count: Int) {
        if (count == 0) return
        list.lit = to.mod(count)
        list.from = list.from.coerceIn(list.lit - list.seen + 1, list.lit)
    }

    /** To the next one that begins with the letter. */
    private fun jump(list: Opened, letter: Int) {
        val all = list.picks.all
        val next = (1..all.size).map { (list.lit + it) % all.size }.firstOrNull { i ->
            all[i]
                .name.string
                .trim()
                .firstOrNull()
                ?.lowercaseChar()
                ?.code == letter
        }
        move(list, next ?: return, all.size)
    }

    private fun pick(list: Opened, index: Int) {
        close()
        (list.picks.other?.takeIf { isOther } ?: list.picks.pick)(index)
    }

    private fun Canvas.draw(screen: Screen, list: Opened) {
        val (high, count) = list.high to list.picks.all.size
        val head = if (list.hasSearch) SEARCH else 0
        val (above, below) = list.at.top() - AWAY to screen.height - list.at.bottom() - AWAY
        val isBelow = below >= count * high + head + 2 * Space.NEAR || below >= above
        val most = ((if (isBelow) below else above) - head - 2 * Space.NEAR) / high
        list.seen = minOf(count, most).coerceAtLeast(1)
        val width = minOf(maxOf(list.at.width() - 2 * Space.NEAR, list.width + BAR), screen.width - 2 * AWAY)
        val tall = rowCount(list, isBelow) * high + head + 2 * Space.NEAR
        val x = minOf(list.at.left(), screen.width - width - 2 * Space.NEAR - AWAY).coerceAtLeast(AWAY)
        val y = if (isBelow) list.at.bottom() + 1 else list.at.top() - 1 - tall
        list.box = ScreenRectangle(x, y, width + 2 * Space.NEAR, tall)
        at(x.toFloat(), y.toFloat()) {
            tile(list.box.width(), tall, ARGB.opaque(Theme.panel), ARGB.opaque(Theme.cardEdge))
        }
        if (list.hasSearch) search(x + Space.NEAR, y + Space.NEAR, width)
        rows(list, x + Space.NEAR, y + Space.NEAR + head, width)
        if (list.found.size > list.seen && list.box.containsPoint(clicks.mouseX, clicks.mouseY)) TallTooltip.giveWay()
    }

    /** It ends with what is found. Above the control it keeps its height, or the search would move away. */
    private fun rowCount(list: Opened, isBelow: Boolean) =
        if (isBelow) list.found.size.coerceIn(1, list.seen) else list.seen

    private fun Canvas.search(x: Int, y: Int, width: Int) {
        fill(x, y, width, SEARCH - 2, Theme.meter)
        if (search.value.isEmpty()) text("Search", x + 6, y + 2, Theme.dark)
        field(search, x + 2, y + 2, width - 4, clicks)
    }

    private fun Canvas.rows(list: Opened, x: Int, y: Int, width: Int) {
        val found = list.found
        list.from = list.from.coerceIn(0, maxOf(0, found.size - list.seen))
        if (found.isEmpty()) return text("Nothing found", x + 4, y + 2, Theme.quiet)
        val isLong = found.size > list.seen
        val room = if (isLong) width - BAR else width
        val shown = found.drop(list.from).take(list.seen)
        val rows = shown.map { (i, one) ->
            MenuRow(one.name, i == list.picks.now, one.art) { pick(list, i) }
        }
        val high = list.high
        val mouse = clicks.mouseX to clicks.mouseY
        if (mouse != list.mouse) {
            rows.indices.firstOrNull { clicks.over(x, y + it * high, room, high) }?.let { list.lit = list.from + it }
        }
        list.mouse = mouse
        with(SmallMenu(x, y, rows, room)) { rows(clicks, list.lit - list.from) }
        if (!isLong) return
        val tall = list.seen * high
        val long = maxOf(tall * list.seen / found.size, 4)
        fill(x + width - 2, y, 2, tall, Theme.meter)
        fill(x + width - 2, y + (tall - long) * list.from / (found.size - list.seen), 2, long, Theme.quiet)
    }

    /** So many need a search. */
    private const val SEARCHED = 12
    private const val SEARCH = 14
    private const val NOTCH = 2

    /** From the edge of the screen. */
    private const val AWAY = 3

    /** How wide the scroll bar is with the gap before it. */
    private const val BAR = 4
}

/** How wide the closed control has to be for the longest of [names]. */
fun dropDownWidth(names: List<Component>) =
    Minecraft.getInstance().font.run { names.maxOfOrNull { width(it) } ?: 0 } + 2 * SIDE + ARROW + 2

/** The closed control at [place]: what is on now, and a sign that a click shows more. */
fun Canvas.dropDown(clicks: Clickable, place: ScreenRectangle, now: Component, picks: () -> Picks) {
    val (x, y) = place.left() to place.top()
    val isLit = clicks.over(x, y, place.width(), place.height())
    at(x.toFloat(), y.toFloat()) { closed(place.width(), place.height(), now, isLit) }
    clicks.spot(x, y, place.width(), place.height()) {
        DropDown.open(clicks.place(x, y, place.width(), place.height()), picks())
    }
}

/** The same without its click, from the corner. */
internal fun Canvas.closed(width: Int, height: Int, now: Component, isLit: Boolean) {
    tile(width, height, if (isLit) Theme.selected else Theme.slot, Theme.cardEdge, cut = 1)
    val shown = if (font.width(now) <=
        width - 2 * SIDE - ARROW
    ) {
        now
    } else {
        Component.literal(font.short(now.string, width - 2 * SIDE - ARROW))
    }
    text(shown, SIDE, (height - 8) / 2, Theme.text)
    arrow(width - SIDE - ARROW + 2, height / 2, if (isLit) Theme.text else Theme.quiet)
}

/** The sign that a click shows more, from its left end and around [middle]. */
internal fun Canvas.arrow(x: Int, middle: Int, color: Int) {
    for (i in 0..2) fill(x + i, middle - 1 + i, ARROW - 2 - 2 * i, 1, color)
}

private const val SIDE = 5
private const val ARROW = 7
