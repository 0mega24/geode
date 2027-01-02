package dev.omega24.geode.module.storage

import dev.omega24.geode.core.grouped
import dev.omega24.geode.game.BesidePage
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.module.storage.Packing.BETWEEN
import dev.omega24.geode.module.storage.Packing.MARGIN
import dev.omega24.geode.ui.Clicks
import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.math.max

/** What the search found where no page shows it, in sacks and chests: at the left of the line at the bottom. */
class Away(private val view: View, clicks: Clicks) : Clickable by clicks {
    /** How many were passed over to see the others. */
    private var passed = 0

    /** Those of [places] that have room up to [until], at [y]. */
    fun Canvas.away(places: List<Finder.Place>, until: Int, y: Int) {
        val away = places.filter { it.isAway() }
        if (away.isEmpty()) return
        val end = until - BETWEEN - MORE - BETWEEN
        if (passed >= away.size) passed = 0
        var x = MARGIN
        var count = 0
        for (place in away.drop(passed)) {
            val name = if (place.shelf?.at != null) "Chest" else place.name
            val words = font.plainSubstrByWidth("$name ${grouped(place.count)}", end - MARGIN - 10)
            val width = wide(words)
            if (x + width > end) break
            place(place, words, x, y)
            x += width + BETWEEN
            count++
        }
        if (count < away.size) button("+${away.size - count}", x, y, MORE, Tabs.HIGH) { passed += max(1, count) }
    }

    private fun Canvas.place(place: Finder.Place, words: String, x: Int, y: Int) {
        val shelf = place.shelf ?: return text(words, x + 5, y + 3, Theme.aqua)
        val width = wide(words)
        button(words, x, y, width, Tabs.HIGH) { view.mark(shelf) }
        val at = shelf.at?.takeIf { over(x, y, width, Tabs.HIGH) } ?: return
        BesidePage
            .ofLine(ScreenRectangle(x, y, width, Tabs.HIGH))
            .show(graphics, "Mark the chest at ${at.x} ${at.y} ${at.z}")
    }

    /** The tabs tell of the pages, and your own items are in sight. */
    private fun Finder.Place.isAway() = name != Finder.INVENTORY && (shelf == null || shelf.at != null)

    private companion object {
        const val MORE = 24
    }
}
