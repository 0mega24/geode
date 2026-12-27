package dev.omega24.geode.module.menu

/** A button in one of the lines of a [flow]. */
data class Cell(val x: Int, val line: Int, val width: Int)

/** Things beside each other, in as many lines as they need. Each line fills all of the [room], so no name is cut. */
fun flow(wishes: List<Int>, room: Int, gap: Int): List<Cell> {
    val lines = mutableListOf(mutableListOf<Int>())
    var left = room
    for (wish in wishes) {
        if (wish > left && lines.last().isNotEmpty()) {
            lines += mutableListOf<Int>()
            left = room
        }
        lines.last() += minOf(wish, room)
        left -= wish + gap
    }
    return lines.flatMapIndexed { i, line ->
        val spare = room - line.sum() - gap * (line.size - 1)
        var x = 0
        line.mapIndexed { at, wish ->
            // What cannot be shared goes to the first ones.
            val width = wish + spare / line.size + if (at < spare % line.size) 1 else 0
            Cell(x, i, width).also { x += width + gap }
        }
    }
}
