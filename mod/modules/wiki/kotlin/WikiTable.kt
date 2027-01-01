package dev.omega24.geode.module.wiki

import dev.omega24.geode.hud.Theme
import kotlin.math.ceil

/** How much smaller the letters of a table may get. */
private const val SMALLEST = 0.6f

private class Place(val field: Field, val x: Int, val y: Int)

/** Every field in the columns and rows that it takes, as a browser does it. */
private fun places(table: Block.Table): List<Place> {
    val taken = HashSet<Pair<Int, Int>>()
    return table.rows.flatMapIndexed { y, row ->
        var x = 0
        row.map { field ->
            while (x to y in taken) x++
            for (right in 0 until field.across) for (low in 0 until field.down) taken += x + right to y + low
            Place(field, x, y).also { x += field.across }
        }
    }
}

/** The line of a table and the room behind it; the same room is before the next line. */
private val Sizes.before get() = page + near
private val Sizes.around get() = before + near

private fun WikiColumn.content(field: Field, sizes: Sizes, width: Int) =
    WikiColumn(font, sizes, width, isField = true).apply { field.blocks.forEach { add(it) } }

/** As wide as each column wants to be with letters of these [sizes]. */
private fun WikiColumn.wishes(places: List<Place>, sizes: Sizes): IntArray {
    val wish = IntArray(places.maxOf { it.x + it.field.across })
    for (place in places.sortedBy { it.field.across }) {
        val columns = place.x until place.x + place.field.across
        val more = content(place.field, sizes, Int.MAX_VALUE / 2).used + sizes.around - columns.sumOf { wish[it] }
        if (more > 0) wish[columns.last] += more
    }
    return wish
}

/** A table as wide as the column lets it be. */
internal fun WikiColumn.table(table: Block.Table) {
    space(sizes.apart)
    val places = places(table)
    val page = sizes.page
    val room = width - page
    // Smaller letters before broken lines, in whole pixels of the screen.
    val ways = (sizes.letter downTo minOf(sizes.letter, ceil(page * SMALLEST).toInt())).asSequence().map { letter ->
        sizes.copy(letter = letter).let { it to wishes(places, it) }
    }
    val (small, wish) = ways.firstOrNull { it.second.sum() <= room } ?: ways.last()
    val left = share(wish, room, small).runningFold(0, Int::plus)
    val cells = places.map {
        it to content(it.field, small, left[it.x + it.field.across] - left[it.x] - small.around)
    }
    val high = IntArray(places.maxOf { it.y + it.field.down }) { small.row + small.around }
    for ((place, content) in cells.sortedBy { it.first.field.down }) {
        val rows = place.y until place.y + place.field.down
        val more = content.height + small.around - rows.sumOf { high[it] }
        if (more > 0) high[rows.last] += more
    }
    val top = high.runningFold(height, Int::plus)
    val all = cells.flatMap { (place, content) ->
        val (x, y) = left[place.x] to top[place.y]
        val (wide, tall) = left[place.x + place.field.across] - x to top[place.y + place.field.down] - y

        fun box(right: Int, low: Int, width: Int, height: Int, color: Int) =
            Item(x + right, y + low, 1f, box = Box(width, height, color))
        listOfNotNull(
            box(0, 0, wide, tall, Theme.selected).takeIf { place.field.isHead },
            // Each field has the line at its right and below it; the first ones close the frame.
            box(0, tall, wide + page, page, Theme.cardEdge),
            box(wide, 0, page, tall, Theme.cardEdge),
            box(0, 0, wide, page, Theme.cardEdge).takeIf { place.y == 0 },
            box(0, 0, page, tall, Theme.cardEdge).takeIf { place.x == 0 },
        ) + content.items.map { it.copy(x = x + small.before + it.x, y = y + small.before + it.y) }
    }
    put(all, top.last() + page, left.last() + page)
}

/** Narrow columns keep what they want; the wide ones share the rest. */
private fun share(wish: IntArray, room: Int, sizes: Sizes): IntArray {
    val wide = wish.copyOf()
    var left = room
    wish.indices.sortedBy { wish[it] }.forEachIndexed { i, column ->
        wide[column] = minOf(wish[column], left / (wish.size - i)).coerceAtLeast(sizes.around + sizes.row)
        left -= wide[column]
    }
    return wide
}
