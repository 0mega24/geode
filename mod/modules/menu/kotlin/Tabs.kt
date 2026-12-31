package dev.omega24.geode.module.menu

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.MenuTheme
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.key
import net.minecraft.locale.Language
import net.minecraft.network.chat.Component

/** A word in the headline that says what the menu shows. */
class Tab(val text: String, val isOn: Boolean, val click: () -> Unit)

/** The last one ends at [right]. */
fun Canvas.tabs(screen: GeodeMenu, right: Int, tabs: List<Tab>) = at(-screen.left.toFloat(), -screen.top.toFloat()) {
    var x = screen.left + right
    for (tab in tabs.asReversed()) {
        val width = font.width(tab.text) + 10
        x -= width
        with(screen) { button(tab.text, x, top + 3, width, 14, tab.isOn, tab.click) }
        x -= 2
    }
}

/** Smaller when it is too wide, and then without its last words. */
fun Canvas.fitted(text: String, x: Int, y: Int, room: Int, color: Int = Theme.text, isCentered: Boolean = false) {
    val scale = if (font.width(text) <= room) 1f else MenuTheme.small(guiScale)
    val shown = words(text, (room / scale).toInt())
    val left = if (isCentered) (room - font.width(shown) * scale) / 2 else 0f
    at(x + left, y + (1 - scale) * 4, scale) { text(shown, 0, 0, color) }
}

/** A name in its own colours; smaller when it is too wide, and what is still too much goes. */
fun Canvas.fitted(text: Component, x: Int, y: Int, room: Int) {
    val scale = if (font.width(text) <= room) 1f else MenuTheme.small(guiScale)
    val shown = Language.getInstance().getVisualOrder(font.substrByWidth(text, (room / scale).toInt()))
    at(x.toFloat(), y + (1 - scale) * 4, scale) { text(shown, 0, 0) }
}

/** The second size of text, for what you read second. It loses its last words when it is too long. */
fun Canvas.small(text: String, x: Int, y: Int, room: Int, color: Int = Theme.quiet, isCentered: Boolean = false) {
    val scale = MenuTheme.small(guiScale)
    val shown = words(text, (room / scale).toInt())
    val left = if (isCentered) (room - font.width(shown) * scale) / 2 else 0f
    at(x + left, y.toFloat(), scale) { text(shown, 0, 0, color) }
}

/** The same with its own colours. */
fun Canvas.small(text: Component, x: Int, y: Int, room: Int) {
    val scale = MenuTheme.small(guiScale)
    val shown = Language.getInstance().getVisualOrder(font.substrByWidth(text, (room / scale).toInt()))
    at(x.toFloat(), y.toFloat(), scale) { text(shown, 0, 0) }
}

private fun Canvas.words(text: String, room: Int): String {
    val cut = font.plainSubstrByWidth(text, room)
    return if (cut.length == text.length || text[cut.length] == ' ') cut else cut.substringBeforeLast(' ')
}

/** The dot of a pinned thing. It is there for others while the mouse is on them, and a click changes it. */
fun Canvas.pin(screen: GeodeMenu, x: Int, y: Int, isPinned: Boolean, isOver: Boolean, click: () -> Unit) {
    if (isPinned || isOver) spot(x + 3, y + 3, 5, 5, if (isPinned) Theme.pink else Theme.dark)
    screen.spot(screen.left + x, screen.top + y, PIN, PIN, click)
}

/** A small button with one sign. */
fun Canvas.sign(screen: GeodeMenu, text: String, x: Int, y: Int, click: () -> Unit) {
    val isOver = screen.over(screen.left + x, screen.top + y, PIN, PIN)
    at(x.toFloat(), y.toFloat()) {
        key(PIN, PIN, isOver)
        text(text, (PIN - font.width(text) + 1) / 2, 2, if (isOver) Theme.text else Theme.quiet)
    }
    screen.spot(screen.left + x, screen.top + y, PIN, PIN, click)
}

const val PIN = 11
