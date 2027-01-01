package dev.omega24.geode.module.wiki

import dev.omega24.geode.hud.Theme
import kotlin.math.ceil
import kotlin.math.roundToInt

/** As wide as a table ever gets. */
private const val WIDEST = 600
private const val SMALLEST = 0.6f

/** The room between the lines of a table and what is in it. */
private const val IN = 3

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

private fun WikiColumn.content(field: Field, width: Int) = WikiColumn(font, guiScale, width, isField = true).apply {
    field.blocks.forEach { add(it) }
    // The last text needs no room to the next one.
    height = maxOf(WikiColumn.LINE, height - 3)
}

/** A table as wide as the column lets it be. */
internal fun WikiColumn.table(table: Block.Table) {
    val places = places(table)
    val wish = IntArray(places.maxOf { it.x + it.field.across })
    for (place in places.sortedBy { it.field.across }) {
        val columns = place.x until place.x + place.field.across
        val more = content(place.field, WIDEST).used + 2 * IN - columns.sumOf { wish[it] }
        if (more > 0) wish[columns.last] += more
    }
    // Smaller letters before broken lines, in whole pixels of the screen.
    val steps = (guiScale downTo ceil(guiScale * SMALLEST).toInt()).map { it / guiScale.toFloat() }
    val scale = steps.firstOrNull { wish.sum() * it <= width } ?: steps.last()
    val wide = share(wish, (width / scale).toInt())
    val left = wide.runningFold(0, Int::plus)
    val cells = places.map { it to content(it.field, left[it.x + it.field.across] - left[it.x] - 2 * IN) }
    val high = IntArray(places.maxOf { it.y + it.field.down }) { WikiColumn.LINE }
    for ((place, content) in cells.sortedBy { it.first.field.down }) {
        val rows = place.y until place.y + place.field.down
        val more = content.height + 2 * IN - rows.sumOf { high[it] }
        if (more > 0) high[rows.last] += more
    }
    val top = high.runningFold(0, Int::plus)

    fun at(length: Int) = (length * scale).roundToInt()
    height += 2
    for ((place, content) in cells) {
        val (x, y) = left[place.x] to top[place.y]
        val boxWidth = at(left[place.x + place.field.across]) - at(x)
        val boxHeight = at(top[place.y + place.field.down]) - at(y)

        fun box(right: Int, low: Int, width: Int, height: Int, color: Int) {
            items += Item(at(x) + right, this.height + at(y) + low, box = Box(width, height, color))
        }
        if (place.field.isHead) box(0, 0, boxWidth, boxHeight, Theme.selected)
        // Each field has the line at its right and below it; the first ones close the frame.
        box(0, boxHeight, boxWidth + 1, 1, Theme.cardEdge)
        box(boxWidth, 0, 1, boxHeight, Theme.cardEdge)
        if (y == 0) box(0, 0, boxWidth, 1, Theme.cardEdge)
        if (x == 0) box(0, 0, 1, boxHeight, Theme.cardEdge)
        for (item in content.items) {
            items += item.copy(
                x = at(x + IN + item.x),
                y = height + at(y + IN + item.y),
                scale = scale * item.scale,
                box = item.box?.let { it.copy(width = at(it.width)) },
            )
        }
    }
    used = maxOf(used, at(left.last()))
    height += at(top.last()) + 7
}

/** Narrow columns keep what they want; the wide ones share the rest. */
private fun share(wish: IntArray, room: Int): IntArray {
    val wide = wish.copyOf()
    var left = room
    wish.indices.sortedBy { wish[it] }.forEachIndexed { i, column ->
        wide[column] = minOf(wish[column], left / (wish.size - i)).coerceAtLeast(2 * IN + WikiColumn.LINE)
        left -= wide[column]
    }
    return wide
}
