package dev.omega24.geode.module.storage

import dev.omega24.geode.hud.Space
import dev.omega24.geode.ui.OriginalButton
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** How a page is drawn: [dots] pixels of the screen for each pixel of an item, so it stays sharp. */
class Size(val dots: Int, gui: Int) {
    private val gui = gui

    val scale = dots / gui.toFloat()

    /** The name stays larger than the items, or nobody could read it; name, worth and free slots still fit. */
    private val letters = if (dots == gui) gui else min(max(1, (gui * 0.75f).roundToInt()), 2 * dots)
    val title = letters / gui.toFloat()
    val head = whole(8 * letters) + 2 * Space.NEAR
    val width = whole(9 * SLOT * dots) + 2 * PAD

    fun height(rows: Int) = head + whole(rows * SLOT * dots) + PAD

    private fun whole(pixels: Int) = (pixels + gui - 1) / gui

    companion object {
        const val SLOT = 18
        const val PAD = 2
    }
}

/**
 * Where pages can stand: down to [bottom], but between [from] and [until] only above [top], because your inventory is
 * there. They start at [start].
 */
class Room(val width: Int, val start: Int, val bottom: Int, val from: Int, val until: Int, val top: Int) {
    /** Where slot [index] of your own items stands; the hotbar is the lowest row. */
    fun own(index: Int) = from + OWN_PAD + index % 9 * Size.SLOT to top + OWN_PAD + index / 9 * Size.SLOT

    companion object {
        /** The line with the search at the bottom of the screen. */
        const val STRIP = 18
        const val OWN_PAD = 3
        const val OWN_WIDTH = 9 * Size.SLOT + 2 * OWN_PAD
        const val OWN_HEIGHT = 4 * Size.SLOT + 2 * OWN_PAD
        private const val GAP = 2

        /** [above] is taken at the top, and [beside] at the right of your inventory. */
        fun of(width: Int, height: Int, above: Int = 0, beside: Int = 0): Room {
            val bottom = height - STRIP - GAP
            val from = (width - OWN_WIDTH) / 2
            return Room(width, Packing.MARGIN + above, bottom, from, from + OWN_WIDTH + beside, bottom - OWN_HEIGHT)
        }
    }
}

/** Where each page stands. [end] is the end of the longest column. */
class Packed(val size: Size, val places: List<Pair<Int, Int>>, val end: Int)

/** Pages in columns around your inventory: in rows that read left to right, or free where only that fits. */
object Packing {
    const val MARGIN = 2
    const val BETWEEN = Space.NEAR

    /** Where the first page starts when the button to the menu of Hypixel stands before it. */
    const val LEFT = MARGIN + OriginalButton.SIDE + Space.APART

    private class Column(val x: Int, val start: Int, val limit: Int) {
        val pages = mutableListOf<Int>()
        var next = start
    }

    /**
     * The first of [sizes] that has them all in sight; null when none has. [rows] has the rows of each page. The room
     * for the button costs no size.
     */
    fun largest(rows: List<Int>, sizes: IntProgression, gui: Int, room: Room) =
        sizes.firstNotNullOfOrNull { dots ->
            val size = Size(dots, gui)
            fit(rows, size, room, LEFT) ?: fit(rows, size, room, MARGIN)
        }

    /** All above your inventory and as long as it takes, to scroll. */
    fun endless(rows: List<Int>, size: Size, room: Room): Packed {
        val count = most(size, room, LEFT).coerceIn(1, max(1, rows.size))
        val columns = line(count, size, room, LEFT).map { Column(it, room.start, Int.MAX_VALUE) }
        val heights = rows.map(size::height)
        inRows(heights, columns)
        return packed(size, heights, columns)
    }

    // shortcut: tries a few ways and not all, so a very tight case may get the next smaller size.
    private fun fit(rows: List<Int>, size: Size, room: Room, left: Int): Packed? {
        if (rows.isEmpty()) return Packed(size, emptyList(), room.start)
        val heights = rows.map(size::height)
        val most = most(size, room, left)
        val counts = min(most, rows.size)..most
        val middle = counts.map { line(it, size, room, left) }
        val lines = (middle + middle.map { aside(it, size, room, left) })
            .map { line -> line.map { Column(it, room.start, limit(it, size, room)) } }
        val falling = rows.indices.sortedByDescending { heights[it] }
        // The order wins over how the columns stand, and only the size wins over the order.
        val done = lines.firstOrNull { inRows(heights, it) } ?: lines.firstOrNull { columns ->
            fill(rows.indices, heights, columns) { free -> free.minBy { it.next } } ||
                fill(rows.indices, heights, columns) { free -> free.first() } ||
                fill(falling, heights, columns) { free -> free.minBy { it.limit - it.next } }
        }
        return done?.let { packed(size, heights, it) }
    }

    private fun most(size: Size, room: Room, left: Int) =
        (room.width - left - MARGIN + BETWEEN) / (size.width + BETWEEN)

    private fun limit(x: Int, size: Size, room: Room) =
        if (x < room.until + BETWEEN && x + size.width + BETWEEN > room.from) room.top - BETWEEN else room.bottom

    /** So many columns in the middle, or as near to it as [left] lets them. */
    private fun line(count: Int, size: Size, room: Room, left: Int): List<Int> {
        val step = size.width + BETWEEN
        val first = max(left, (room.width - count * step + BETWEEN) / 2)
        return List(count) { first + it * step }
    }

    /** The outer ones move out as far as it takes to stand beside your inventory; there they can be longer. */
    private fun aside(line: List<Int>, size: Size, room: Room, start: Int): List<Int> {
        if (line.isEmpty()) return line
        val before = line.first() - start
        val after = room.width - MARGIN - line.last() - size.width
        val half = line.size / 2
        val left = (1..half).lastOrNull { line[it - 1] + size.width + BETWEEN - room.from <= before } ?: 0
        val right = (1..half).lastOrNull { room.until + BETWEEN - line[line.size - it] <= after } ?: 0
        return line.mapIndexed { i, x ->
            when {
                i < left -> x - max(0, line[left - 1] + size.width + BETWEEN - room.from)
                i >= line.size - right -> x + max(0, room.until + BETWEEN - line[line.size - right])
                else -> x
            }
        }
    }

    /** Left to right, each page straight below the one above it. A column that was too short once stays closed. */
    private fun inRows(heights: List<Int>, columns: List<Column>): Boolean {
        val open = columns.toMutableList()
        var at = 0
        return fill(heights.indices, heights, columns) { free ->
            while (true) {
                if (open.isEmpty()) return false
                if (at >= open.size) at = 0
                if (open[at] in free) break
                open.removeAt(at)
            }
            open[at++]
        }
    }

    private inline fun fill(
        order: Iterable<Int>,
        heights: List<Int>,
        columns: List<Column>,
        choose: (List<Column>) -> Column,
    ): Boolean {
        for (column in columns) {
            column.pages.clear()
            column.next = column.start
        }
        return order.all { page ->
            val free = columns.filter { it.next + heights[page] <= it.limit }
            if (free.isEmpty()) return@all false
            choose(free).run {
                pages += page
                next += heights[page] + BETWEEN
            }
            true
        }
    }

    private fun packed(size: Size, heights: List<Int>, columns: List<Column>): Packed {
        val used = columns.filter { it.pages.isNotEmpty() }
        val spare = used.minOfOrNull { it.limit - it.next + BETWEEN } ?: 0
        // What scrolls has no end, so it starts at the top.
        val down = if (used.any { it.limit == Int.MAX_VALUE }) 0 else spare / 2
        val places = arrayOfNulls<Pair<Int, Int>>(heights.size)
        for (column in used) {
            var y = column.start + down
            for (page in column.pages.sorted()) {
                places[page] = column.x to y
                y += heights[page] + BETWEEN
            }
        }
        return Packed(size, places.map { it!! }, (used.maxOfOrNull { it.next } ?: BETWEEN) - BETWEEN + down)
    }
}
