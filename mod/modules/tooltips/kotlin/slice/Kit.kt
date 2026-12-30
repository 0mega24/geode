package dev.omega24.geode.module.tooltips.slice

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Icon
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.module.tooltips.Ink
import dev.omega24.geode.module.tooltips.Signs
import net.minecraft.client.StringSplitter
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.world.item.ItemStack
import kotlin.math.ceil

/** Something that is drawn, in pixels of the screen. One pixel of its own has [size] of them. */
class Mark(val what: Any, val x: Int, val y: Int, val width: Int, val height: Int, val size: Int, val color: Int = 0)

/** Marks in their places. The next thing below starts at [height]; what you see of this one ends at [low]. */
class Laid(val marks: List<Mark>, val width: Int, val height: Int, val low: Int = height) {
    fun at(x: Int, y: Int) = marks.map { Mark(it.what, it.x + x, it.y + y, it.width, it.height, it.size, it.color) }
}

/** What can stand on a card. [need] is how much width it asks for; it is laid out into the width that there is. */
class Box(val need: Int = 0, val lay: (Int) -> Laid)

/** The pieces that a card or a page is put together from. */
class Kit(private val font: StringSplitter) {
    fun width(ink: Ink) = width(ink.text)

    private fun width(text: FormattedText) = ceil(font.stringWidth(text)).toInt()

    /** Breaks between words when it does not fit; each row takes [pitch] of its own pixels. */
    fun text(ink: Ink, size: Int, pitch: Int = LINE) = Box(width(ink) * size) { room ->
        val rows = rows(ink, room / size)
        val marks = rows.mapIndexed { i, row -> Mark(row, 0, i * pitch * size, width(row) * size, LETTER * size, size) }
        Laid(marks, marks.maxOf { it.width }, rows.size * pitch * size, marks.last().y + LOW * size)
    }

    /** In the middle of a square as wide as a letter is high, with room before what comes next. */
    fun sign(icon: Icon, size: Int, color: Int) = Box(SIGN * size) {
        val mark =
            Mark(icon, (LOW - icon.width) / 2 * size, 0, icon.width * size, icon.height * size, size, color)
        Laid(listOf(mark), SIGN * size, mark.height)
    }

    fun picture(stack: () -> ItemStack?, side: Int) = Box(side) {
        Laid(listOf(Mark(Picture(stack), 0, 0, side, side, 1)), side, side)
    }

    /** Below each other. With a [gap] the room between them is measured from what you see. */
    fun stack(all: List<Box>, gap: Int? = null) = Box(all.maxOfOrNull { it.need } ?: 0) { room ->
        val marks = mutableListOf<Mark>()
        var (y, low, width) = Triple(0, 0, 0)
        for (laid in all.map { it.lay(room) }) {
            marks += laid.at(0, y)
            low = maxOf(low, y + laid.low)
            width = maxOf(width, laid.width)
            y = if (gap == null) y + laid.height else low + gap
        }
        Laid(marks, width, if (gap == null) y else low, low)
    }

    /** Beside each other on one line of writing, whatever their size. */
    fun row(all: List<Box>, gap: Int = 0) = Box(all.sumOf { it.need + gap } - gap) { room ->
        val laid = all.map { it.lay(room) }
        val low = laid.maxOf { it.low }
        var x = 0
        val marks = laid.flatMap { one -> one.at(x, low - one.low).also { x += one.width + gap } }
        Laid(marks, x - gap, laid.maxOf { it.height }, low)
    }

    /** [side] at the left and [main] beside it, both with the same middle. */
    fun beside(side: Box, main: Box, gap: Int) = Box { room ->
        val left = side.lay(room)
        val right = main.lay(room - left.width - gap)
        val (down, up) = maxOf(0, right.low - left.low) / 2 to maxOf(0, left.low - right.low) / 2
        val marks = left.at(0, down) + right.at(left.width + gap, up)
        Laid(marks, room, maxOf(down + left.low, up + right.low))
    }

    /** One at each edge, [least] apart. Dots fill all but [free] beside the texts, and stand below those of other rows. */
    fun ends(left: Box, right: Box, least: Int, free: Int, dot: Int) = Box(left.need + least + right.need) { room ->
        val (from, to) = left.need to room - right.need
        val step = STEP * dot
        val last = room - (room - to + free + step - 1) / step * step
        val count = (last - from - free) / step + 1
        val (start, end) = left.lay(room) to right.lay(room)
        val low = maxOf(start.low, end.low)
        val dots = Mark(Dots(count), last - (count - 1) * step, low - dot, ((count - 1) * STEP + 1) * dot, dot, dot)
        val marks = start.at(0, low - start.low) + end.at(to, low - end.low)
        Laid(if (count < LEAST_DOTS) marks else marks + dots, room, maxOf(start.height, end.height), low)
    }

    /** As many beside each other as there is room for, at most [most], all in columns. */
    fun grid(all: List<Box>, most: Int, apart: Int, pitch: Int): Box {
        val cell = all.maxOf { it.need } + apart
        return Box(minOf(most, all.size) * cell - apart) { room ->
            val count = ((room + apart) / cell).coerceIn(1, most)
            val step = maxOf(cell, (room + apart) / count)
            val last = (all.size - 1) / count * pitch
            val marks = all.flatMapIndexed { i, one -> one.lay(room).at(i % count * step, i / count * pitch) }
            Laid(marks, room, last + pitch, last + all.last().lay(room).low)
        }
    }

    /** A thin line of [thick] pixels over the whole width; [draw] makes it. */
    fun rule(thick: Int, draw: (Int, Int) -> Shape) = Box { room ->
        Laid(listOf(Mark(draw(room, thick), 0, 0, room, thick, 1)), room, thick)
    }

    /** Few rows win, then a last row of more than one word. */
    private fun rows(ink: Ink, room: Int): List<Ink> {
        fun split(width: Int, text: FormattedText = ink.text) = font.splitLines(text, width, Style.EMPTY)

        if (width(ink) <= room) return listOf(ink)
        val rows = split(room)
        if (!isAlone(rows)) return ink.rows(rows)
        val other =
            (room - 2 downTo room / 2 step 2).asSequence().map { split(it) }.firstOrNull {
                it.size <= rows.size && !isAlone(it)
            }
        if (other != null) return ink.rows(other)
        // The last word of the row before goes down to the one that is alone.
        val before = rows[rows.size - 2]
        val parts = split(width(before) - 1, before)
        val last = FormattedText.composite(parts.last(), FormattedText.of(" "), rows.last())
        return ink.rows(if (parts.size != 2 || width(last) > room) rows else rows.dropLast(2) + parts[0] + last)
    }

    private fun isAlone(rows: List<FormattedText>) =
        rows.size > 1 && !hasMany(rows.last()) && hasMany(rows[rows.size - 2])

    private fun hasMany(row: FormattedText) = row.string.trim().any { it == ' ' || it == Signs.BOUND }

    companion object {
        /** In pixels of a letter: 7 high, one below, and one between two rows. */
        const val LINE = 9
        const val LETTER = 8
        const val LOW = 7
        const val SIGN = 10
        const val STEP = 3
        const val LEAST_DOTS = 3
    }
}

class Dots(val count: Int)

class Picture(val stack: () -> ItemStack?) {
    val drawn = ItemPicture()
}

/** Draws what a [Kit] has laid out; [quiet] is the colour of dots. */
fun Canvas.draw(laid: Laid, quiet: Int) {
    for (mark in laid.marks) {
        at(mark.x.toFloat(), mark.y.toFloat(), mark.size.toFloat()) {
            when (val what = mark.what) {
                is Icon -> {
                    what.draw(this, 0, 0, mark.color)
                }

                is Shape -> {
                    what.draw(graphics)
                }

                is Dots -> {
                    repeat(what.count) { fill(it * Kit.STEP, 0, 1, 1, quiet) }
                }

                is Picture -> {
                    at(0f, 0f, mark.width / 16f) {
                        what.stack()?.let { what.drawn.draw(graphics, it, 0, 0) }
                    }
                }

                is Ink -> {
                    text(what.now(), 0, 0)
                    what.marks(font.splitter).forEach {
                        it.icon.draw(this, it.x + (Kit.LOW - it.icon.width) / 2, 0, it.color)
                    }
                }
            }
        }
    }
}
