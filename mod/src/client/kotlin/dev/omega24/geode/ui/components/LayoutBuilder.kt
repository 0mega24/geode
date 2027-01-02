package dev.omega24.geode.ui.components

import dev.omega24.geode.hud.Icon
import net.minecraft.client.StringSplitter
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.world.item.ItemStack
import java.util.Optional
import kotlin.math.ceil

/** The pieces that a card or a page is put together from. All sizes are pixels of the screen for one of a letter. */
class LayoutBuilder(private val font: StringSplitter) {
    fun width(ink: Ink) = width(ink.text)

    fun width(text: FormattedText) = ceil(font.stringWidth(text)).toInt()

    /** One row of letters, which takes [pitch] of its own pixels. */
    fun line(ink: Ink, size: Int, pitch: Int = LINE): Box {
        val width = width(ink) * size
        val mark = Mark(ink, 0, 0, width, LETTER * size, size.toFloat())
        return Box(width) {
            FinishedLayout(listOf(mark), width, pitch * size, LOW * size, listOf(LayoutRow(0, ink.text)))
        }
    }

    /** Breaks between words when it does not fit; then all rows but the first start [hang] pixels in. */
    fun text(ink: Ink, size: Int, pitch: Int = LINE, hang: Int = 0): Box {
        val need = width(ink) * size
        return Box(need, 0) { room ->
            val left = if (need <= room) 0 else hang
            val rows = rows(ink, (room - left) / size).map { line(it, size, pitch) }
            stack(rows.take(1) + rows.drop(1).map { it.indented(left) }).lay(room)
        }
    }

    /** A row of letters without any, for something that stands alone at its end. */
    fun blank(size: Int, pitch: Int = LINE) = Box { FinishedLayout(emptyList(), 0, pitch * size, LOW * size) }

    /** In the middle of the width of a letter, with room behind it: [wide] of its pixels in all. */
    fun sign(icon: Icon, size: Int, color: Int, wide: Int = SIGN): Box {
        val x = (LOW - icon.width) / 2 * size
        val mark = Mark(IconDrawing(icon, color), x, 0, icon.width * size, icon.height * size, size.toFloat())
        return Box(wide * size) { FinishedLayout(listOf(mark), wide * size, mark.height) }
    }

    fun picture(side: Int, stack: () -> ItemStack?) = Box(side) {
        FinishedLayout(listOf(Mark(Picture(stack), 0, 0, side, side, side / Picture.SIDE.toFloat())), side, side)
    }

    /** Below each other, row after row. */
    fun stack(all: List<Box>) = Box(all.most { it.need }, all.most { it.least }) { room ->
        val laid = all.map { it.lay(room) }
        below(laid, laid.runningFold(0) { y, one -> y + one.height })
    }

    /** Below each other with a [gap], which is measured from what you see. The room in it [says] that they are two. */
    fun groups(
        all: List<Box>,
        gap: Int,
        says: Component? = LayoutRow.GAP,
    ) = Box(all.most { it.need }, all.most { it.least }) { room ->
        all.map { it.lay(room) }.reduceOrNull { above, next ->
            val space = FinishedLayout(emptyList(), 0, above.low + gap - above.height, 0, listOf(LayoutRow(0, says)))
            below(listOf(above, space, next), listOf(0, above.height, above.low + gap))
        } ?: FinishedLayout.NOTHING
    }

    private fun List<Box>.most(width: (Box) -> Int) = maxOfOrNull(width) ?: 0

    private fun below(all: List<FinishedLayout>, tops: List<Int>): FinishedLayout {
        val moved = all.zip(tops) { one, top -> one.moved(0, top) }
        return FinishedLayout(
            moved.flatMap { it.marks },
            moved.maxOfOrNull { it.width } ?: 0,
            moved.lastOrNull()?.height ?: 0,
            moved.maxOfOrNull { it.low } ?: 0,
            moved.flatMap { it.rows },
        )
    }

    /** Beside each other on one line of writing, whatever their size. */
    fun row(all: List<Box>, gap: Int = 0) = along(all, gap) { spare -> spare }

    /** Beside each other, all with the same middle. The last one has what is left of the width, and says what it says. */
    fun beside(all: List<Box>, gap: Int) = along(all, gap) { spare -> spare / 2 }

    /** [down] tells how far one stands below the top that is so much less high than the highest. */
    private fun along(all: List<Box>, gap: Int, down: (spare: Int) -> Int): Box {
        val before = all.dropLast(1).sumOf { it.need + gap }
        return Box(before + all.last().need, before + all.last().least) { room ->
            var x = 0
            val laid = all.map { box -> box.lay(room - x).moved(x, 0).also { x = it.width + gap } }
            val low = laid.maxOf { it.low }
            val moved = laid.map { it.moved(0, down(low - it.low)) }
            val rows = listOf(LayoutRow(0, null)) + moved.last().rows
            FinishedLayout(moved.flatMap { it.marks }, moved.last().width, moved.maxOf { it.height }, low, rows)
        }
    }

    /** Beside each other, each [step] after the one before and [wide]. All of them are one row. */
    fun columns(all: List<Box>, step: Int, wide: Int = step) = Box(all.size * step) { room ->
        val laid = all.mapIndexed { i, box -> box.lay(wide).moved(i * step, 0) }
        val says = laid.mapNotNull { it.rows[0].says }.reduceOrNull { one, next -> joined(one, next, "   ") }
        FinishedLayout(
            laid.flatMap { it.marks },
            room,
            laid.maxOf { it.height },
            laid.maxOf { it.low },
            listOf(LayoutRow(0, says)),
        )
    }

    /** As many beside each other as there is room for, with [apart] between them, and its rows [put] below each other. */
    fun flow(all: List<Box>, apart: Int, put: (List<Box>) -> Box = ::stack) = Box(all.maxOf { it.need }) { room ->
        val rows = mutableListOf<List<Box>>()
        for (box in all) {
            val last = rows.lastOrNull()
            val used = last.orEmpty().sumOf { it.need + apart }
            if (last == null || used + box.need > room) rows += listOf(box) else rows[rows.lastIndex] = last + box
        }
        put(rows.map { row(it, apart) }).lay(room)
    }

    /**
     * One at each edge, at least [least] apart. The dots of all rows stand below each other, so they are counted from
     * the edge of the card, which is [beyond] pixels further.
     */
    fun ends(left: Box, right: Box, least: Int = 0, leader: Leader? = null, beyond: Int = 0) =
        Box(left.need + least + right.need) { room ->
            val end = right.lay(room)
            val start = left.lay(room - end.width - least)
            val low = maxOf(start.low, end.low)
            val x = room - end.width
            val dots = leader?.mark(start.width, x, room + beyond, low)
            val marks = start.moved(0, low - start.low).marks + listOfNotNull(dots) + end.moved(x, low - end.low).marks
            FinishedLayout(marks, room, maxOf(start.height, end.height), low)
        }

    /** From [from] to at most [most], the width at which the fewest [texts] end with one word alone. */
    fun widen(texts: List<Pair<Ink, Int>>, from: Int, most: Int, step: Int): Int {
        fun alone(room: Int) = texts.count { (ink, size) ->
            width(ink) * size > room && isAlone(split(ink.text, room / size))
        }
        return (from..most step step).minByOrNull(::alone) ?: from
    }

    /** In rows of [room] pixels. For the last one not to be a word alone they are shorter, or there are [more]. */
    fun rows(ink: Ink, room: Int, more: Int = 1): List<Ink> {
        if (width(ink) <= room) return listOf(ink)
        val rows = split(ink.text, room)
        val better = if (isAlone(rows)) shorter(ink, room, rows.size + more) ?: together(rows, room) else rows
        return better.map { ink.row(it.component()) }
    }

    /** As many words in each row as fit, also when that leaves the last one alone. */
    fun fullRows(ink: Ink, room: Int): List<Ink> = split(ink.text, room).map { ink.row(it.component()) }

    private fun split(text: FormattedText, room: Int) = font.splitLines(text, room, Style.EMPTY)

    /** Never so short that a word is cut in two. */
    private fun shorter(ink: Ink, room: Int, most: Int): List<FormattedText>? {
        val longest = ink.text.string
            .split(' ')
            .maxOf { width(FormattedText.of(it)) }
        return (room - 2 downTo maxOf(room / 2, longest) step 2)
            .asSequence()
            .map { split(ink.text, it) }
            .firstOrNull { it.size <= most && !isAlone(it) }
    }

    /** The last word of the row before goes down to the one that is alone, when there is room for both. */
    private fun together(rows: List<FormattedText>, room: Int): List<FormattedText> {
        val before = rows[rows.size - 2]
        val parts = split(before, width(before) - 1)
        val last = FormattedText.composite(parts.last(), FormattedText.of(" "), rows.last())
        return if (parts.size != 2 || width(last) > room) rows else rows.dropLast(2) + parts[0] + last
    }

    private fun isAlone(rows: List<FormattedText>) =
        rows.size > 1 && !hasMany(rows.last()) && hasMany(rows[rows.size - 2])

    /** A sign or a number and its word are two. */
    private fun hasMany(row: FormattedText) = row.string.trim().any { it == ' ' || it == Ink.BOUND }

    companion object {
        /** In pixels of a letter: 7 high, one below, and one between two rows. A sign has the room of a wide one. */
        const val LINE = 9
        const val LETTER = 8
        const val LOW = 7
        const val SIGN = 10
    }
}

/** Dots of [size] that fill the room between two texts, but for [free] beside each. */
class Leader(private val size: Int, private val free: Int, private val color: Int) {
    /** Between [from] and [to], counted from the edge at [room], right above [low]. Null when fewer than three fit. */
    fun mark(from: Int, to: Int, room: Int, low: Int): Mark? {
        val step = Dots.STEP * size
        val last = room - (room - to + free + step - 1) / step * step
        val count = (last - from - free) / step + 1
        if (last < from || count < LEAST) return null
        val dots = Dots(count, color)
        return Mark(dots, last - (count - 1) * step, low - size, dots.width * size, size, size.toFloat())
    }

    private companion object {
        const val LEAST = 3
    }
}

/** The parts of a text, each with one style. */
fun FormattedText.pieces(): List<Pair<String, Style>> {
    val out = mutableListOf<Pair<String, Style>>()
    visit(
        { style, piece ->
            out += piece to style
            Optional.empty<Unit>()
        },
        Style.EMPTY,
    )
    return out
}

/** The same text from other parts. */
fun textOf(pieces: List<Pair<String, Style>>): Component =
    pieces.fold(Component.empty()) { all, (piece, style) -> all.append(Component.literal(piece).withStyle(style)) }

private fun FormattedText.component() = textOf(pieces())

fun joined(one: Component, next: Component, between: String): Component =
    Component
        .empty()
        .append(one)
        .append(between)
        .append(next)
