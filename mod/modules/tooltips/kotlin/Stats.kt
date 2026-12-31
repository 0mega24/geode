package dev.omega24.geode.module.tooltips

import dev.omega24.geode.core.plain
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.Ink
import dev.omega24.geode.ui.components.LayoutBuilder
import dev.omega24.geode.ui.components.Leader
import dev.omega24.geode.ui.components.joined
import java.math.BigDecimal

/** The stats of an item in the styles that you can pick, at most [columns] of them beside each other. */
class Stats(
    private val builder: LayoutBuilder,
    private val unit: Int,
    private val small: Int,
    private val leader: Leader?,
    private val columns: Int,
) {
    private class One(val cell: Cell) {
        val icon = Signs.of(cell.name)
        val name = ink("§7${cell.name}")
        val number = ink(cell.number)
        val says get() = joined(name.text, number.text, ": ")
    }

    /** Brackets need the names beside them. */
    fun box(line: Line.Numbers): Box = when {
        line.style == Options.LIST || line.cells.any { it.parts.isNotEmpty() } -> list(line.cells)
        line.style == "icons" -> icons(line.cells)
        line.style == "large" && line.cells.size > 2 -> large(line.cells)
        else -> pairs(line.cells)
    }

    private fun line(ink: Ink) = builder.line(ink, unit, PITCH)

    private fun sign(cell: Cell, wide: Int = LayoutBuilder.SIGN) =
        Signs.of(cell.name)?.let { builder.sign(it, unit, Paint.first(cell.number), wide) }

    /** One in a row: its sign and name at the left, its number at the right edge, its brackets small before that. */
    private fun list(cells: List<Cell>): Box {
        val all = cells.map(::One)
        val indent = if (all.any { it.icon != null }) LayoutBuilder.SIGN * unit else 0
        return builder.stack(all.map { list(it, indent) })
    }

    /** Where the card is as wide as it may be, the brackets have a row of their own. */
    private fun list(one: One, indent: Int): Box {
        val sign = sign(one.cell)
        val left = { name: Box -> if (sign == null) name.indented(indent) else builder.row(listOf(sign, name)) }
        val number = line(one.number)
        val parts = one.cell.parts.map { builder.line(SignedInk(Paint.pale(Theme.paint(it), PALE)), small) }
        val bare = ends(one, indent, left = left)
        val says = Theme.paint(one.cell.text)
        if (parts.isEmpty()) return bare.saying(says)
        val below = builder.ends(builder.blank(small), builder.row(parts, BESIDE * small))
        val beside = ends(left(line(one.name)), builder.row(parts + number, BESIDE * small))
        return beside.or(builder.stack(listOf(bare, below))).saying(says)
    }

    private fun ends(left: Box, right: Box, beyond: Int = 0) = builder
        .ends(left, right, Layout.LEAST * unit, leader, beyond)

    /** A name with no room beside its number breaks: its number stands at the first row, the others further in. */
    private fun ends(one: One, indent: Int = 0, beyond: Int = 0, left: (Box) -> Box = { it }): Box {
        val number = line(one.number)
        val whole = ends(left(line(one.name)), number, beyond)
        return whole.or(
            Box { room ->
                val free = room - indent - Layout.LEAST * unit - number.need
                val rows = builder.fullRows(one.name, free / unit).map(::line)
                val first = ends(left(rows[0]), number, beyond)
                builder.stack(listOf(first) + rows.drop(1).map { it.indented(indent + HANG * unit) }).lay(room)
            },
        )
    }

    /** Two beside each other when there is room, each with its number at its right edge. */
    private fun pairs(cells: List<Cell>): Box {
        val all = cells.map(::One)
        val need = all.maxOf { ends(it).need }
        return Box(need) { room ->
            val hasTwo = columns > 1 && all.size > 1 && 2 * need + Layout.APART * unit <= room
            if (!hasTwo) return@Box builder.stack(all.map { ends(it).saying(it.says) }).lay(room)
            val wide = (room - Layout.APART * unit) / 2
            val step = room - wide
            val rows = all.chunked(2).map { row ->
                builder.columns(
                    row.mapIndexed { i, one ->
                        ends(one, beyond = if (i == 0) step else 0).saying(one.says)
                    },
                    step,
                    wide,
                )
            }
            builder.stack(rows).lay(room)
        }
    }

    /** Signs and numbers in columns. What its sign does not tell stands below them with its name. */
    private fun icons(cells: List<Cell>): Box {
        val twice = twice(cells)
        val (known, others) = cells.partition { Signs.isKnown(it.name) && it !in twice }
        val rest = when {
            others.isEmpty() -> null
            others.any { !Signs.isKnown(it.name) && Signs.of(it.name) != null } -> list(others)
            else -> pairs(others)
        }
        return builder.stack(listOfNotNull(icons(known.map(::One), columns), rest))
    }

    private fun icons(all: List<One>, most: Int): Box {
        val apart = Layout.APART * unit
        val boxes = all.map { one ->
            builder.row(listOfNotNull(sign(one.cell), builder.line(one.number, unit, PITCH + 1))).saying(one.says)
        }
        val cell = (boxes.maxOfOrNull { it.need } ?: 0) + apart
        return Box(minOf(most, all.size) * cell - apart) { room ->
            val count = ((room + apart) / cell).coerceIn(1, most)
            val step = maxOf(cell, (room + apart) / count)
            builder.stack(boxes.chunked(count).map { builder.columns(it, step) }).lay(room)
        }
    }

    /**
     * The two highest numbers are what the item is for: no list of ours has to know it. On a narrow card there is no
     * room for them.
     */
    private fun large(cells: List<Cell>): Box {
        val top = cells.sortedByDescending { value(it.number) }.take(2)
        val rest = pairs(cells - top.toSet())
        val boxes = top.map(::One).map { one ->
            builder
                .stack(listOf(builder.line(one.number, 2 * unit), builder.line(one.name, unit, PITCH + 3)))
                .saying(one.says)
        }
        val apart = Layout.APART * unit
        val need = 2 * boxes.maxOf { it.need } + apart
        val both = Box(need) { room -> builder.columns(boxes, (room + apart) / 2).lay(room) }
        val all = builder.stack(listOf(both, rest))
        return Box(all.need) { room -> (if (need <= room) all else pairs(cells)).lay(room) }
    }

    private fun value(number: String) =
        NUMBER
            .find(number.plain)
            ?.value
            ?.replace(",", "")
            ?.toBigDecimalOrNull() ?: BigDecimal.ZERO

    /** Two kinds of wisdom have the same sign, so only their names tell them apart. */
    private fun twice(cells: List<Cell>) = cells
        .filter { Signs.isKnown(it.name) }
        .groupBy { Signs.of(it.name) }
        .values
        .filter { it.size > 1 }
        .flatten()

    /** What it gives stands beside the name of a counter, or below it when there is no room for all. */
    fun count(line: Line.Count, name: Ink): Box {
        val twice = twice(line.gives)
        val gives = line.gives.map { give(it, isNamed = it in twice) }
        val row = builder.row(listOf(line(name)) + gives, Layout.APART * unit)
        val says = Theme.paint(line.texts.single())
        val text = builder.text(name, unit, PITCH)
        if (gives.isEmpty()) return text.saying(says)
        return row.or(builder.stack(listOf(text, builder.flow(gives, Layout.APART * unit)))).saying(says)
    }

    /** The number and its sign, as in the stats, and the name when the sign does not say enough. */
    private fun give(cell: Cell, isNamed: Boolean): Box {
        val sign = if (isNamed) null else sign(cell, wide = LayoutBuilder.LETTER)
        if (sign == null) return line(ink("${cell.number} §7${cell.name}"))
        val name = if (Signs.isKnown(cell.name)) null else line(ink("§7${cell.name}"))
        return builder.row(listOfNotNull(line(ink(cell.number)), sign, name), 2 * unit)
    }

    companion object {
        /** A row of stats has one pixel more than one of a text. */
        const val PITCH = LayoutBuilder.LINE + 1
        private const val BESIDE = 3
        private const val HANG = 4
        private const val PALE = 0.5f
        private val NUMBER = Regex("""\d[\d,]*(?:\.\d+)?""")
    }
}
