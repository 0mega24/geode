package dev.omega24.geode.ui

import dev.omega24.geode.core.Setting
import dev.omega24.geode.game.Boards
import dev.omega24.geode.hud.Behind
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Layout
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone
import dev.omega24.geode.hud.short

/** What the Move HUD screen shows of the place of a part, and of when and on which islands it is there. */
class PlacePages(private val steps: EditorSteps, clicks: Clickable, private val width: Int) : Clickable by clicks {
    private class OneOf(val name: String, val isChosen: Boolean, val click: () -> Unit)

    private var y = 0

    fun Canvas.draw(page: EditorPage, part: HudPart, x: Int, top: Int, open: (EditorPage) -> Unit) = when (page) {
        EditorPage.SHOWS -> shows(part.layout, x, top, open)
        EditorPage.ISLANDS -> islands(part.layout, x, top)
        EditorPage.COPY -> copies(part.layout, x, top)
        EditorPage.PLACE -> choices(part, x, top, open)
        EditorPage.SETTINGS, EditorPage.STYLE, EditorPage.EXACT -> error("$page is no page of the place")
    }

    private fun Canvas.choices(part: HudPart, x: Int, top: Int, open: (EditorPage) -> Unit) {
        val layout = part.layout
        y = top
        if (part.zone == Zone.STRIP) {
            WHY_FIXED.forEachIndexed { i, line -> text(line, x, top + i * 11, Theme.quiet) }
            return
        }
        // In the strip it has the ground of that.
        val card = layout.card?.takeIf { layout.free != null || !part.inStrip }
        card?.let { row(x, "Look", pick(it, "Card", "on"), pick(it, "Text only", "off")) }
        layout.size.let {
            row(x, "Size", pick(it, "Small", "small"), pick(it, "Normal", "normal"), pick(it, "Large", "large"))
        }
        layout.way?.let { way ->
            val names = way.kind.choices.map { pick(way, it.replaceFirstChar(Char::uppercase), it) }
            row(x, "No room", *names.toTypedArray())
        }
        layout.least?.let { row(x, "Smallest", pick(it, "Three quarters", "small"), pick(it, "As its size", "size")) }
        val exact = opens(EditorPage.EXACT, open)
        val column = layout.column?.takeIf { layout.free == null }
        if (column != null) {
            val up = OneOf("Up", false) { step(part, -1) }
            val down = OneOf("Down", false) { step(part, 1) }
            row(x, "Column", pick(column, "Left", "left"), pick(column, "Right", "right"), up, down, exact)
        } else if (layout.free != null) {
            val name = if (layout.column != null) "To its column" else "Usual place"
            row(x, "Place", OneOf(name, false) { steps.change { layout.stand("") } }, exact)
        } else {
            row(x, "Place", exact)
        }
        here(layout, x, open)
    }

    /** Whether it has a place of its own where you are. */
    private fun Canvas.here(layout: Layout, x: Int, open: (EditorPage) -> Unit) {
        val island = Boards.place.island.ifEmpty { return }
        val isOwn = layout.hasOwnPlace

        fun own(isOn: Boolean) = { if (isOn != isOwn) steps.change { layout.copy(island, isOn) } }
        val copy = opens(EditorPage.COPY, open).takeIf { isOwn }
        val choices =
            listOfNotNull(OneOf("As always", !isOwn, own(false)), OneOf("Own place", isOwn, own(true)), copy)
        row(x, island, *choices.toTypedArray())
    }

    /** When it is there. */
    private fun Canvas.shows(layout: Layout, x: Int, top: Int, open: (EditorPage) -> Unit) {
        y = top
        val hidden = layout.hidden.value
        row(
            x,
            "Show in",
            OneOf("Everywhere", hidden.isEmpty()) { set(layout.hidden, "") },
            opens(EditorPage.ISLANDS, open, hidden.isNotEmpty() && hidden != Layout.NOWHERE),
        )
        layout.menus?.let { row(x, "In menus", pick(it, "Stays", "on"), pick(it, "Goes away", "off")) }
        val behind = Style.BEHIND.mapNotNull { (trait, name) ->
            val setting = layout.of(trait) ?: return@mapNotNull null
            val isOn = setting.now() == "on"
            OneOf(name, isOn) { set(setting, if (isOn) "off" else "on") }
        }
        if (behind.isNotEmpty()) row(x, "Hide behind", *behind.toTypedArray())
        layout.of(Style.HAND)?.let { setting ->
            val now = setting.now()
            val held = Behind.item.substringBefore(',')
            val items = listOf(now, held).filter { it.isNotEmpty() && it != Behind.ANY }.distinct()
            row(
                x,
                "In hand",
                pick(setting, "Any item", Behind.ANY),
                *items.map { pick(setting, it, it) }.toTypedArray(),
            )
        }
    }

    private fun Canvas.islands(layout: Layout, x: Int, top: Int) {
        val gone = layout.hiddenIn()
        islands(x, top, { layout.hidden.value != Layout.NOWHERE && it !in gone }) { island, isHere ->
            val new = if (layout.hidden.value == Layout.NOWHERE) {
                Layout.ISLANDS - island
            } else if (isHere) {
                gone + island
            } else {
                gone - island
            }
            set(layout.hidden, new.joinToString(", "))
        }
    }

    /** Each island that you click gets the place that the part has here, and the usual one when you click it again. */
    private fun Canvas.copies(layout: Layout, x: Int, top: Int) = islands(x, top, layout::isAlike) { island, isAlike ->
        if (island != Boards.place.island) steps.change { layout.copy(island, !isAlike) }
    }

    private fun Canvas.islands(x: Int, top: Int, isOn: (String) -> Boolean, click: (String, Boolean) -> Unit) {
        val wide = (width - 4) / 3
        val small = Layout.ISLANDS.minOf { fit(it, wide - 2) }
        Layout.ISLANDS.forEachIndexed { i, island ->
            val isLit = isOn(island)
            val (left, y) = x + i % 3 * (wide + 2) to top + i / 3 * (13 + Space.NEAR)
            button("", left, y, wide, 13, isLit) { click(island, isLit) }
            val scale = if (font.width(island) <= wide - 2) 1f else small
            val start = left + maxOf(1, (wide - (font.width(island) * scale).toInt() + 1) / 2)
            fitted(island, start, y + 2, scale, if (isLit || over(left, y, wide, 13)) Theme.text else Theme.quiet)
        }
    }

    /** How large [text] can be to have [room]: a pixel of the screen less for each of its own, until it fits. */
    private fun Canvas.fit(text: String, room: Int) =
        (guiScale downTo 1).map { it / guiScale.toFloat() }.firstOrNull { font.width(text) * it <= room } ?: 1f

    /** In the middle of its line also with smaller letters. */
    private fun Canvas.fitted(text: String, x: Int, y: Int, scale: Float, color: Int) =
        at(x.toFloat(), y + (1 - scale) * font.lineHeight / 2, scale) { text(text, 0, 0, color) }

    private fun Canvas.row(x: Int, name: String, vararg choices: OneOf) {
        fitted(name, x, y + 3, fit(name, NAMES - 2), Theme.quiet)
        val room = width - NAMES
        val wide = (room - (choices.size - 1) * 2) / choices.size
        choices.forEachIndexed { i, one ->
            button(font.short(one.name, wide - 4), x + NAMES + i * (wide + 2), y, wide, 14, one.isChosen, one.click)
        }
        y += STEP
    }

    private fun opens(page: EditorPage, open: (EditorPage) -> Unit, isChosen: Boolean = false) =
        OneOf(page.title, isChosen) { open(page) }

    private fun pick(setting: Setting<*>, name: String, value: String) =
        OneOf(name, setting.now() == value) { set(setting, value) }

    private fun set(setting: Setting<*>, value: String) {
        steps.change { setting.set(value) }
    }

    /** Changes places with the next part of its column that you see. */
    private fun step(part: HudPart, by: Int) = steps.change {
        val column = Hud.movable.filter { it.zone == part.zone && it.layout.free == null }
        val shown = column.filter { it === part || Hud.drawn[it] != null }
        val next = shown.getOrNull(shown.indexOf(part) + by) ?: return@change
        val order = (column - part).toMutableList()
        order.add(order.indexOf(next) + maxOf(by, 0), part)
        order.forEachIndexed { i, one -> one.layout.row.set("$i") }
    }

    private companion object {
        const val NAMES = 62

        /** Six of them have room above the buttons. */
        const val STEP = 14 + Space.NEAR
        val WHY_FIXED = listOf(
            "It is as wide as the screen. The chat,",
            "the menus and the item list stand on it,",
            "so it stays at the bottom.",
        )
    }
}
