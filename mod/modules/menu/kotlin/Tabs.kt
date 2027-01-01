package dev.omega24.geode.module.menu

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.MenuTheme
import dev.omega24.geode.hud.Theme
import net.minecraft.locale.Language
import net.minecraft.network.chat.Component

/** A word in the headline that says what the menu shows. */
class Tab(val text: String, val isOn: Boolean, val click: () -> Unit)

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
