package dev.omega24.geode.module.storage

import dev.omega24.geode.game.Shelf
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.key
import dev.omega24.geode.module.storage.Packing.BETWEEN
import dev.omega24.geode.module.storage.Packing.MARGIN
import dev.omega24.geode.ui.Clicks

/** How wide a button with these [words] is. */
fun Canvas.wide(words: String) = font.width(words) + 10

/** The tabs at the top: those of Geode, then your layouts. */
class Tabs(clicks: Clicks) : Clickable by clicks {
    private class TabPlace(val tab: Tab, val x: Int, val width: Int)

    private var places = emptyList<TabPlace>()

    fun at(x: Int, y: Int) =
        places.firstOrNull { x in it.x until it.x + it.width && y in MARGIN until MARGIN + HIGH }?.tab

    // shortcut: one line, so about eight layouts of your own; let it scroll when somebody has more.

    /**
     * [all] of them in this [span], with how many of what you look for each has. Returns where the next button goes.
     */
    fun Canvas.tabs(all: List<Tab>, now: Tab, finds: Map<Tab, Int>, span: IntRange, choose: (Tab) -> Unit): Int {
        // Three digits, so the tabs do not move with each letter that you type.
        val count = if (finds.isEmpty()) 0 else font.width(" 000")
        val space = span.last + 1 - span.first - HIGH

        fun length(titles: Map<Shelf.StorageKind, String>, tabs: List<Tab> = all) =
            tabs.sumOf { wide(title(it, titles)) + count + BETWEEN }
        val titles = if (length(TITLES) <= space) TITLES else SHORT_TITLES
        // Only names of your own are cut, each to the same share of what is left.
        val (own, fixed) = all.partition { it.layout != null }
        val share = if (length(titles) <= space) Int.MAX_VALUE else (space - length(titles, fixed)) / own.size - BETWEEN
        var x = span.first
        places = all.map { one ->
            val width = wide(title(one, titles)) + count
            val place = TabPlace(one, x, if (one.layout == null) width else minOf(width, share))
            place.also { x += it.width + BETWEEN }
        }
        for (place in places) {
            val words = font.plainSubstrByWidth(title(place.tab, titles), place.width - count - 4)
            tab(place, words, place.tab == now, finds[place.tab])
            spot(place.x, MARGIN, place.width, HIGH) { choose(place.tab) }
        }
        return x
    }

    private fun title(tab: Tab, titles: Map<Shelf.StorageKind, String>) =
        tab.layout ?: tab.kind?.let(titles::getValue) ?: ALL

    private fun Canvas.tab(place: TabPlace, words: String, isNow: Boolean, count: Int?) {
        val isLit = isNow || over(place.x, MARGIN, place.width, HIGH)
        at(place.x.toFloat(), MARGIN.toFloat()) {
            key(place.width, HIGH, isLit)
            text(words, 5, 3, if (isLit) Theme.text else Theme.quiet)
            if (count != null) textRight("$count", place.width - 5, 3, if (count > 0) Theme.aqua else Theme.quiet)
        }
    }

    companion object {
        const val HIGH = 14
        private const val ALL = "All"
        val TITLES = mapOf(Shelf.StorageKind.ENDER to "Ender chest", Shelf.StorageKind.BACKPACK to "Backpacks")

        /** For a line that is too short for the others. */
        private val SHORT_TITLES = mapOf(Shelf.StorageKind.ENDER to "Ender", Shelf.StorageKind.BACKPACK to "Packs")
    }
}
