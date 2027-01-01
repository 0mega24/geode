package dev.omega24.geode.ui

import dev.omega24.geode.core.Setting
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.HudPart
import dev.omega24.geode.hud.Layout
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.Zone

/** What the Move HUD screen shows of the place of a part, and the islands where it is. */
class PlacePages(private val steps: EditorSteps, clicks: Clickable, private val width: Int) : Clickable by clicks {
    fun Canvas.choices(part: HudPart, x: Int, top: Int, chooseIslands: () -> Unit) {
        val layout = part.layout
        var y = top
        if (part.zone == Zone.STRIP) {
            WHY_FIXED.forEachIndexed { i, line -> text(line, x, top + i * 11, Theme.quiet) }
            return
        }

        fun row(name: String, vararg choices: Triple<String, Boolean, () -> Unit>) {
            text(name, x, y + 3, Theme.quiet)
            val room = width - NAMES
            val wide = (room - (choices.size - 1) * 2) / choices.size
            choices.forEachIndexed { i, (text, isChosen, click) ->
                button(text, x + NAMES + i * (wide + 2), y, wide, 14, isChosen, click)
            }
            y += STEP
        }

        fun pick(setting: Setting<*>, text: String, value: String) =
            Triple(text, setting.now() == value, { set(setting, value) })
        // In the strip it has the ground of that.
        val card = layout.card?.takeIf { layout.free != null || !part.inStrip }
        card?.let { row("Look", pick(it, "Card", "on"), pick(it, "Text only", "off")) }
        layout.size.let {
            row("Size", pick(it, "Small", "small"), pick(it, "Normal", "normal"), pick(it, "Large", "large"))
        }
        layout.way?.let { way ->
            row(
                "No room",
                *way.kind.choices
                    .map { pick(way, it.replaceFirstChar(Char::uppercase), it) }
                    .toTypedArray(),
            )
        }
        layout.least?.let { row("Smallest", pick(it, "Three quarters", "small"), pick(it, "As its size", "size")) }
        if (layout.free != null) {
            val name = if (layout.column != null) "Back to its column" else "Back to its usual place"
            row("Place", Triple(name, false, { set(layout.place, "") }))
        } else {
            layout.column?.let {
                val up = Triple("Up", false, { step(part, -1) })
                val down = Triple("Down", false, { step(part, 1) })
                row("Column", pick(it, "Left", "left"), pick(it, "Right", "right"), up, down)
            }
        }
        layout.menus?.let { row("In menus", pick(it, "Stays", "on"), pick(it, "Goes away", "off")) }
        val hidden = layout.hidden.value
        row(
            "Show in",
            Triple("Everywhere", hidden.isEmpty(), { set(layout.hidden, "") }),
            Triple("Choose", hidden.isNotEmpty() && hidden != Layout.NOWHERE, chooseIslands),
        )
    }

    fun Canvas.islands(layout: Layout, x: Int, top: Int) {
        val gone = layout.hiddenIn()
        val wide = (width - 4) / 3
        Layout.ISLANDS.forEachIndexed { i, island ->
            val isHere = layout.hidden.value != Layout.NOWHERE && island !in gone
            button(island, x + i % 3 * (wide + 2), top + i / 3 * 14, wide, 13, isHere) {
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
    }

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
        const val NAMES = 56

        /** Seven of them have room above the buttons. */
        const val STEP = 15
        val WHY_FIXED = listOf(
            "It is as wide as the screen. The chat,",
            "the menus and the item list stand on it,",
            "so it stays at the bottom.",
        )
    }
}
