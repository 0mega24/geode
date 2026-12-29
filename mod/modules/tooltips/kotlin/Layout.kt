package dev.omega24.geode.module.tooltips

import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.hud.Icon
import dev.omega24.geode.hud.Theme
import net.minecraft.client.StringSplitter
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.util.ARGB
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.ItemStack
import java.math.BigDecimal
import java.util.Optional
import kotlin.math.ceil

/** An item that is drawn; it is asked for only then. */
class Thing(val rarity: Rarity? = null, val stack: () -> ItemStack?)

/** What a card needs to know of the item and the screen. All widths and heights are in pixels of the screen. */
class Frame(
    val look: Look,
    val guiScale: Int,
    /** The text of the game for lines with more than a colour, such as letters that flicker. */
    val given: Map<String, Component>,
    /** What is installed, for a [Part.kind]. Null when parts have no boxes. */
    val part: ((String) -> Thing?)?,
    val gems: (List<String>) -> List<Thing?>,
    /** The item itself and how large it is. */
    val item: Thing?,
    val itemSize: Int,
    val chroma: Chroma,
    val hasDots: Boolean,
    /** What stands between the head and the rest, one of [Look.LINE]. */
    val line: String,
    /** Whether the highest rarities have a [Shine]. */
    val shines: Boolean,
    /** How far you are to the next level, as a bar before its number. */
    val hasBars: Boolean,
    /** So many stats stand beside each other at most. */
    val columns: Int,
    val narrowest: Int,
    val widest: Int,
    val highest: Int,
)

/** One thing on a card. Its place is from the left edge of the content and from the top of its row. */
sealed interface Piece {
    val x: Int
    val y: Int
    val width: Int
    val height: Int

    /** Where what you see of it ends; few letters go below their line. */
    val low get() = y + height

    /** [size] is how many pixels of the screen one of its own has. One that [isRight] ends at the right edge. */
    class Text(
        val ink: Ink,
        override val x: Int,
        override val y: Int,
        val size: Int,
        override val width: Int,
        val kind: Size,
        val isRight: Boolean = false,
    ) : Piece {
        override val height = LETTER * size
        override val low = y + (LETTER - 1) * size
    }

    /** A line of another mod. */
    class Other(
        val text: FormattedCharSequence,
        override val y: Int,
        val size: Int,
        override val width: Int,
    ) : Piece {
        override val x = 0
        override val height = LETTER * size
    }

    class Sign(val icon: Icon, override val x: Int, override val y: Int, val size: Int, val color: Int) : Piece {
        override val width = icon.width * size
        override val height = icon.height * size
    }

    /** [count] dots of [height], each [STEP] of them after the one before. */
    class Dots(override val x: Int, override val y: Int, override val height: Int, val count: Int) : Piece {
        override val width = ((count - 1) * STEP + 1) * height
    }

    class Picture(val thing: Thing, override val x: Int, override val y: Int, override val width: Int) : Piece {
        override val height = width
    }

    /** Between the head and the rest. */
    class Divider(override val width: Int, override val height: Int) : Piece {
        override val x = 0
        override val y = 0
    }

    /** A slot for a gem such as `§9[§a…§9]`, with its sign or the gem in it, [side] of its own pixels wide. */
    class Slot(
        val coded: String,
        val gem: Thing?,
        override val x: Int,
        override val y: Int,
        val size: Int,
        val side: Int,
    ) : Piece {
        override val width = side * size
        override val height = width

        /** How much larger its sign is: all but the edge of the box is for it. */
        val grown = (side - 2) / (SLOT - 2)

        enum class State { FILLED, OPEN, LOCKED }

        /**
         * The game says it with its colours: the frame has that of the quality, or is dark when nothing is in it; then
         * the sign is lighter in a slot that you have, and as dark as the frame in one that you still have to unlock.
         */
        val state = state(coded)

        companion object {
            fun state(coded: String) = when {
                !coded.startsWith("§8") -> State.FILLED
                coded.substringAfter('[').startsWith("§7") -> State.OPEN
                else -> State.LOCKED
            }
        }
    }

    class Bar(override val x: Int, override val y: Int, override val width: Int, val full: Int, val size: Int) : Piece {
        override val height = 2 * size
    }

    companion object {
        /** A letter is 7 high with one below it; with a row of its own it has 9. */
        const val LETTER = 8
        const val STEP = 3
        const val SLOT = 11

        /** The edge, one free pixel and the 16 of an item. */
        const val GEM = 20
    }
}

/** [text] is what it says to all that reads tooltips; the room between two paragraphs is an empty text. */
class Row(val height: Int, val text: Component?, val pieces: List<Piece>) {
    val isGap get() = text == Component.empty()

    /** Where its last piece ends, with the whole letters. */
    val end = pieces.maxOfOrNull { it.y + it.height } ?: 0

    /** The same for what you see of them. */
    val low = pieces.maxOfOrNull { it.low } ?: 0

    /** The box of a part has no height of its own; the texts beside it are in the next rows. */
    val reach = maxOf(height, end)
}

/**
 * Where everything on a card stands. It is worked out once and drawn many times. All numbers are pixels of the
 * screen, so letters stay sharp.
 */
class Layout(
    lines: List<Line>,
    val hint: Ink?,
    private val frame: Frame,
    private val measure: StringSplitter,
    /** What other mods add to the tooltip; it stands below ours. */
    others: List<FormattedCharSequence> = emptyList(),
) {
    /** Screen pixels for one pixel of a text of this size. */
    private val dots = Size.entries.associateWith { TallTooltip.dots(frame.guiScale, frame.look.sizes.getValue(it)) }
    val unit = dots.getValue(Size.STATS)
    val small = dots.getValue(Size.TEXT)
    val pad = PAD * unit

    /** The size of the names of enchants. When you leave it to us, few are large and many are small. */
    private var names = if (frame.look.sizes[Size.ENCHANTS] == Look.AUTO) unit else dots.getValue(Size.ENCHANTS)

    private val placed = mutableListOf<Row>()
    val rows: List<Row> get() = placed
    val tops: List<Int>

    /** The width for the content, and how high it is. */
    val inner: Int
    val content: Int

    /** How much of [content] shows at once. */
    val view: Int
    val width: Int
    val height: Int

    /** Where each page starts; empty when it does not have pages. */
    val pages: List<Int>

    /** The rows as text, for all that reads tooltips and for the game when we can not draw. */
    val texts: List<Component>
    val isTall get() = content > view

    init {
        // The scroll bar has its room from the start, so a card that gets tall is still not too wide.
        val most = frame.widest / unit * unit - 2 * pad - SIDE * unit
        val least = minOf(up(frame.narrowest - 2 * pad), most)
        val firm = (lines.maxOfOrNull(::need) ?: 0)
            .coerceAtLeast(others.maxOfOrNull { width(it) * unit } ?: 0)
            .coerceAtLeast(hint?.let { width(it.text) * small } ?: 0)
        inner = widen(lines, up(firm.coerceIn(least, most)), most)
        val isMany = lines.filterIsInstance<Line.Names>().any { line ->
            breaks(line, inner).let { rows -> rows.size > MOST_LARGE || rows.any { width(it, names) > inner } }
        }
        if (frame.look.sizes[Size.ENCHANTS] == Look.AUTO && isMany) names = small
        lay(nestle(lines))
        for (text in others.flatMap(::broken)) {
            placed += Row((LINE + 1) * unit, null, listOf(Piece.Other(text, 0, unit, width(text) * unit)))
        }
        tops = rows.runningFold(0) { y, row -> y + row.height }
        // What a row has below its texts is for the next one.
        content = rows.zip(tops).maxOfOrNull { (row, top) -> top + row.end } ?: 0
        val room = frame.highest - 2 * pad
        val hasFoot = hint != null || (content > room && frame.look.scroll == "pages")
        val foot = if (hasFoot) Piece.LETTER * small + pad else 0
        val open = maxOf(room - foot, LINE * unit)
        pages = if (content > open && frame.look.scroll == "pages") pages(open) else emptyList()
        view = minOf(content, open)
        width = inner + 2 * pad + if (content > view) SIDE * unit else 0
        val low = rows.zip(tops).maxOfOrNull { (row, top) -> top + row.low } ?: 0
        height = up(view + foot + 2 * pad - if (hasFoot || isTall) small else content - low)
        texts = rows.mapNotNull { it.text } + listOfNotNull(hint?.text)
    }

    /** Also a line of another mod breaks where the card ends. One that fits stays as it is. */
    private fun broken(line: FormattedCharSequence) = if (width(line) * unit <= inner) {
        listOf(line)
    } else {
        wrap(Ink("", Paint.text(line)), inner / unit).map { it.text.visualOrderText }
    }

    /** The tile is drawn in whole units. */
    private fun up(pixels: Int) = (pixels + unit - 1) / unit * unit

    /** A page ends between two texts when that leaves it more than half full. */
    private fun pages(room: Int): List<Int> {
        val out = mutableListOf(0)
        for (i in rows.indices) {
            if (tops[i + 1] - out.last() <= room) continue
            val gap = (i downTo 1).firstOrNull { rows[it - 1].isGap && tops[it] - out.last() > room / 2 }
            out += tops[gap?.takeIf { tops[i + 1] - tops[it] <= room } ?: i]
        }
        return out
    }

    private fun width(text: FormattedText) = ceil(measure.stringWidth(text)).toInt()

    private fun width(text: FormattedCharSequence) = ceil(measure.stringWidth(text)).toInt()

    private fun ink(coded: String) = Ink(coded, frame.given[coded])

    private fun width(coded: String, size: Int) = width(ink(coded).text) * size

    /** How wide the card has to be for a line that should not break; a text takes what there is. */
    private fun need(line: Line): Int = when (line) {
        is Line.Head, is Line.Names, is Line.Pair, Line.Gap -> {
            0
        }

        is Line.Words -> {
            val size = dots.getValue(line.size)
            val bar = bar(ink(line.text).text)
            when {
                bar != null -> SHORT_BAR * unit + width(bar.number.text) * unit
                line.wraps -> 0
                line.right.isEmpty() -> width(line.text, size)
                else -> width(line.text, size) + LEAST_GAP * unit + width(line.right, small)
            }
        }

        is Line.Count -> {
            width(line.text, unit) + line.gives.sumOf { APART * unit + give(it, isNamed = false).width }
        }

        is Line.Numbers -> {
            numbers(line).need
        }

        is Line.Gems -> {
            minOf(line.slots.size, MOST_SLOTS) * (side(line) + 2) * unit
        }
    }

    /** A little wider when a text would else end with one word alone, up to a fifth. */
    private fun widen(lines: List<Line>, from: Int, most: Int): Int {
        val texts =
            lines.filterIsInstance<Line.Words>().filter { it.wraps }.map { ink(it.text).text to dots.getValue(it.size) }

        fun alone(width: Int) = texts.count { (text, size) ->
            width(text) * size > width && isAlone(measure.splitLines(text, width / size, Style.EMPTY))
        }
        val best = (from..minOf(most, from + from / 5) step 2 * unit).minByOrNull(::alone) ?: from
        return best
    }

    private fun isAlone(rows: List<FormattedText>) =
        rows.size > 1 && !hasMany(rows.last()) && hasMany(rows[rows.size - 2])

    /** A sign or a number and its word are two. */
    private fun hasMany(row: FormattedText) = row.string.trim().any { it == ' ' || it == Signs.BOUND }

    /** In rows. For the last one not to be a word alone they are a little shorter, and there can be [more] of them. */
    private fun wrap(ink: Ink, room: Int, more: Int = 1): List<Ink> {
        if (width(ink.text) <= room) return listOf(ink)
        val rows = measure.splitLines(ink.text, room, Style.EMPTY)
        if (!isAlone(rows)) return ink.rows(rows)
        val better = (room - 2 downTo room / 2 step 2).firstOrNull { width ->
            measure.splitLines(ink.text, width, Style.EMPTY).let { it.size <= rows.size + more && !isAlone(it) }
        }
        return ink.rows(better?.let { measure.splitLines(ink.text, it, Style.EMPTY) } ?: together(rows, room))
    }

    /** The last word of the row before goes down to the one that is alone, when there is room for both. */
    private fun together(rows: List<FormattedText>, room: Int): List<FormattedText> {
        val before = rows[rows.size - 2]
        val parts = measure.splitLines(before, width(before) - 1, Style.EMPTY)
        val last = FormattedText.composite(parts.last(), FormattedText.of(" "), rows.last())
        return if (parts.size != 2 || width(last) > room) rows else rows.dropLast(2) + parts[0] + last
    }

    private fun text(ink: Ink, x: Int, y: Int, size: Int, kind: Size) =
        Piece.Text(ink, x, y, size, width(ink.text) * size, kind)

    /** Ends at [right]. */
    private fun ends(ink: Ink, right: Int, y: Int, size: Int, kind: Size) =
        (width(ink.text) * size).let { Piece.Text(ink, right - it, y, size, it, kind, isRight = true) }

    /** Fills the room between two texts, [size] is that of the letters; nothing when there is no room for three. */
    private fun dots(from: Int, to: Int, y: Int, size: Int): Piece? {
        val step = Piece.STEP * small
        // All dots of a card stand below each other.
        val last = inner - (inner - to + 2 * unit + step - 1) / step * step
        val count = (last - from - 2 * unit) / step + 1
        if (!frame.hasDots || last < from || count < LEAST_DOTS) return null
        return Piece.Dots(last - (count - 1) * step, y + LOW * size - small, small, count)
    }

    /** In a box as a gem has it; one that is missing looks like a slot with room for a gem. */
    private fun box(part: Part, thing: (String) -> Thing?): Piece.Slot {
        val item = if (part.isMissing) null else thing(part.kind)
        val edge = item?.rarity?.let(Writer.LETTERS::get) ?: "§8"
        val inside = if (part.isMissing) "§7" else edge
        return Piece.Slot("$edge[$inside${part.sign}$edge]", item, 0, 0, unit, Piece.GEM)
    }

    private fun lay(lines: List<Line>) {
        var indent = 0
        var need = 0

        // The row of the box whose lines are still coming.
        var at = -1

        fun centre() {
            if (at >= 0) need -= centre(at)
            at = -1
        }

        // A box is higher than the one line beside it.
        fun close() {
            centre()
            if (need > 0) placed += Row(need, null, emptyList())
            indent = 0
            need = 0
        }
        for ((i, line) in lines.withIndex()) {
            when (line) {
                is Line.Head -> {
                    head(line, isAlone = lines.drop(i + 1).all { it is Line.Gap || (it is Line.Words && it.isFoot) })
                }

                is Line.Words -> {
                    if (line.part != null && frame.part != null) {
                        close()
                        indent = (Piece.GEM + BETWEEN) * unit
                        need = Piece.GEM * unit
                        at = placed.size
                        placed += Row(0, null, listOf(box(line.part, frame.part)))
                    }
                    val before = placed.sumOf { it.height }
                    words(line, indent)
                    need -= placed.sumOf { it.height } - before
                }

                is Line.Names -> {
                    for (text in breaks(line, inner)) {
                        val ink = Ink(text)
                        placed += Row(LINE * names, ink.text, listOf(text(ink, 0, 0, names, Size.ENCHANTS)))
                    }
                }

                is Line.Numbers -> {
                    numbers(line).lay()
                }

                is Line.Count -> {
                    count(line)
                }

                is Line.Pair -> {
                    pair(line)
                }

                is Line.Gems -> {
                    slots(line)
                }

                Line.Gap -> {
                    close()
                    if (!placed.last().isGap) gap(pad)
                }
            }
        }
        close()
        if (placed.lastOrNull()?.isGap == true) placed.removeLast()
    }

    /** The box in row [at] and the lines after it have the same middle. How far the lines went down for it. */
    private fun centre(at: Int): Int {
        val box = placed[at].pieces.single() as Piece.Slot
        val lines = placed.drop(at + 1)
        val high = lines.dropLast(1).sumOf { it.height } + (lines.lastOrNull() ?: return 0).low
        val (low, above) = around(high, box.width)
        placed[at] = Row(0, null, listOf(Piece.Slot(box.coded, box.gem, box.x, low, box.size, box.side)))
        if (above > 0) placed.add(at + 1, Row(above, null, emptyList()))
        return above
    }

    /** How far down a picture of [side] and the texts beside it start, for the lower of them to be in the middle. */
    private fun around(texts: Int, side: Int) = maxOf(0, texts - side) / 2 to maxOf(0, side - texts) / 2

    /** What comes next stands [room] below what you see, whatever that is. */
    private fun gap(room: Int, text: Component? = Component.empty()) {
        var top = 0
        val low = placed.maxOf { row -> (top + row.low).also { top += row.height } }
        placed += Row(low + room - top, text, emptyList())
    }

    /** The picture of the item takes a third of the card at most. */
    private fun side() = if (frame.item == null) 0 else minOf(frame.itemSize, inner / 3)

    /** The name gets smaller, down to the stats, before it breaks. */
    private fun name(line: Line.Head, room: Int): Pair<List<Ink>, Int> {
        val name = Ink(line.name, frame.given[line.name], frame.chroma)
        val largest = dots.getValue(Size.NAME)
        val size =
            (largest downTo minOf(unit, largest)).firstOrNull { width(name.text) * it <= room } ?: minOf(unit, largest)
        return wrap(name, room / size, more = 0) to size
    }

    private fun start(side: Int) = if (side == 0) 0 else side + BETWEEN * unit

    /** The skin and the dye stand right below a name of one row. When the name breaks they stay where they are. */
    private fun nestle(lines: List<Line>): List<Line> {
        val looks = lines.filterIsInstance<Line.Words>().filter { it.isLook }
        val head = lines.firstOrNull() as? Line.Head
        if (looks.isEmpty() || head == null || name(head, inner - start(side())).first.size > 1) return lines
        val out = mutableListOf<Line>(Line.Head(head.name, head.stars, looks.map { it.text } + head.notes))
        for (line in lines.drop(1)) {
            if (line !in looks && !(line is Line.Gap && out.last() is Line.Gap)) out += line
        }
        return out
    }

    private fun head(line: Line.Head, isAlone: Boolean) {
        val side = side()
        val start = start(side)
        val room = inner - start
        val (name, size) = name(line, room)
        val large = name + if (line.stars.isEmpty()) emptyList() else wrap(ink(line.stars), room / size)
        val texts = large.map { text(it, start, 0, size, Size.NAME) } +
            line.notes.flatMap { wrap(ink(it), room / small) }.map { text(it, start, 0, small, Size.TEXT) }
        val high = texts.sumOf { LINE * it.size } - 2 * texts.last().size
        val (low, above) = around(high, side)
        if (frame.item != null) placed += Row(0, null, listOf(Piece.Picture(frame.item, 0, low, side)))
        if (above > 0) placed += Row(above, null, emptyList())
        for (text in texts) placed += Row(LINE * text.size, text.ink.text, listOf(text))
        if (frame.line == "off" || isAlone) return gap(pad)
        val thick = when (frame.line) {
            // Odd, so that it has a middle.
            "tapered" -> unit / 2 * 2 + 1

            "bar" -> (unit + 1) / 2

            else -> small
        }
        // It stands in the middle of a gap like any other.
        val around = (pad - thick + 1) / 2
        gap(around, null)
        placed += Row(thick, null, listOf(Piece.Divider(inner, thick)))
        gap(around)
    }

    private fun words(line: Line.Words, indent: Int) {
        val given = ink(line.text)
        val bar = bar(given.text)
        if (bar != null) {
            val end = ends(bar.number, inner, 0, unit, Size.STATS)
            val long = end.x - BETWEEN * unit
            val piece = Piece.Bar(0, (LINE / 2 - 1) * unit, long, long * bar.full / bar.all, unit)
            placed += Row((LINE + 1) * unit, given.text, if (frame.hasBars) listOf(piece, end) else listOf(end))
            return
        }
        val size = dots.getValue(line.size)
        val pitch = (if (line.size == Size.TEXT) LINE else LINE + 1) * size
        val whole = if (line.isCalm) Ink("", Paint.pale(given.text, CALM)) else given
        val low = LOW * (size - small)
        val right = line.right.takeIf { it.isNotEmpty() }?.let { ends(ink(it), inner, low, small, Size.TEXT) }
        // What does not fit beside the first words stands below them, still at the right edge.
        val isBeside = right != null && (
            right.width <= inner / 2 ||
                indent + width(whole.text) * size + LEAST_GAP * unit + right.width <= inner
        )
        val room = inner - indent - if (isBeside) right.width + LEAST_GAP * unit else 0
        val sign = if (line.hangs && width(whole.text) * size > room) HANG.find(whole.text.string)?.value else null
        val hang = if (sign == null) 0 else width(FormattedText.of(sign)) * size
        wrap(whole, (room - hang) / size).forEachIndexed { i, ink ->
            val start = text(ink, indent + if (i > 0) hang else 0, 0, size, line.size)
            if (i > 0 || right == null || !isBeside) {
                placed += Row(pitch, ink.text, listOf(start))
            } else {
                placed += Row(
                    pitch,
                    join(ink.text, right.ink.text),
                    listOfNotNull(start, dots(start.x + start.width, right.x, 0, size), right),
                )
            }
        }
        if (right != null && !isBeside) placed += Row(pitch, right.ink.text, listOf(right))
    }

    private fun join(one: Component, other: Component, between: String = "  ") =
        Component
            .empty()
            .append(one)
            .append(between)
            .append(other)

    private fun breaks(line: Line.Names, room: Int): List<String> {
        var row = ""
        val out = mutableListOf<String>()
        for (name in line.names) {
            val longer = if (row.isEmpty()) name else "$row§7, $name"
            if (row.isEmpty() || width("$longer,", names) <= room) {
                row = longer
            } else {
                out += "$row§7,"
                row = name
            }
        }
        return out + row
    }

    private class BarText(val full: Int, val all: Int, val number: Ink)

    /** The bar of a level, which the game writes as crossed out spaces: its number would lie on the end. */
    private fun bar(text: Component): BarText? {
        var (full, all) = 0 to 0
        val number = Component.empty()
        text.visit(
            { style, piece ->
                if (style.isStrikethrough && piece.isBlank()) {
                    all += piece.length
                    if (style.color?.value !in EMPTY) full += piece.length
                } else if (number.siblings.isNotEmpty() || piece.isNotBlank()) {
                    number.append(Component.literal(piece).withStyle(style))
                }
                Optional.empty<Unit>()
            },
            Style.EMPTY,
        )
        return if (all == 0 || number.siblings.isEmpty()) null else BarText(full, all, Ink("", number))
    }

    private class Give(val icon: Icon?, val color: Int, val number: Ink, val name: Ink?, val width: Int)

    /** Two kinds of wisdom have the same sign, so only their names tell them apart. */
    private fun twice(cells: List<Cell>) = cells
        .filter { Signs.isKnown(it.name) }
        .groupBy { Signs.of(it.name) }
        .values
        .filter { it.size > 1 }
        .flatten()

    /** The number and its sign, as in the stats, and the name when the sign does not say enough. */
    private fun give(cell: Cell, isNamed: Boolean): Give {
        val icon = if (isNamed) null else Signs.of(cell.name)
        val number = Ink(if (icon == null) "${cell.number} §7${cell.name}" else cell.number)
        val name = if (icon == null || Signs.isKnown(cell.name)) null else Ink("§7${cell.name}")
        val wide = width(number.text) + (if (icon == null) 0 else SIGN) + (name?.let { 2 + width(it.text) } ?: 0)
        return Give(icon, Paint.first(cell.number), number, name, wide * unit)
    }

    /** What gives more than there is room for goes on in the next row. */
    private fun count(line: Line.Count) {
        val name = ink(line.text)
        val text = Theme.paint(View.text(listOf(line)).single())
        val twice = twice(line.gives)
        val gives = line.gives.map { give(it, isNamed = it in twice) }
        var pieces = mutableListOf<Piece>(text(name, 0, 0, unit, Size.STATS))
        var x = pieces[0].width + APART * unit
        if (x + gives.sumOf { it.width + APART * unit } - APART * unit > inner && gives.isNotEmpty()) {
            placed += Row((LINE + 1) * unit, text, pieces)
            pieces = mutableListOf()
            x = 0
        }
        for (give in gives) {
            if (x > 0 && x + give.width > inner) {
                placed += Row((LINE + 1) * unit, if (placed.last().text === text) null else text, pieces)
                pieces = mutableListOf()
                x = 0
            }
            val number = text(give.number, x, 0, unit, Size.STATS)
            pieces += number
            give.icon?.let { pieces += sign(it, x + number.width + 2 * unit, 0, give.color) }
            give.name?.let { pieces += text(it, x + give.width - width(it.text) * unit, 0, unit, Size.STATS) }
            x += give.width + APART * unit
        }
        if (pieces.isNotEmpty()) {
            placed +=
                Row((LINE + 1) * unit, if (placed.last().text === text) null else text, pieces)
        }
    }

    private fun sign(icon: Icon, x: Int, y: Int, color: Int) =
        Piece.Sign(icon, x + (ICON - icon.width) / 2 * unit, y, unit, color)

    private fun pair(line: Line.Pair) {
        val name = text(ink(line.name), 0, 0, small, Size.TEXT)
        val text = ink(line.text)
        val start = name.width + APART * small
        if (line.text.isNotEmpty() && start + width(text.text) * small <= inner) {
            placed +=
                Row(LINE * small, join(name.ink.text, text.text), listOf(name, text(text, start, 0, small, Size.TEXT)))
        } else {
            words(Line.Words(line.name, Size.TEXT), 0)
            if (line.text.isNotEmpty()) words(Line.Words(line.text, Size.TEXT), 0)
        }
    }

    private class Numbers(val need: Int, val lay: () -> Unit)

    private fun numbers(line: Line.Numbers): Numbers = when {
        // Brackets need the names beside them.
        line.style == "list" || line.cells.any { it.parts.isNotEmpty() } -> list(line.cells)

        line.style == "icons" -> icons(line.cells)

        line.style == "large" && line.cells.size > 2 -> large(line.cells)

        else -> columns(line.cells)
    }

    /** One in a row: its sign and name at the left, its number at the right edge, its brackets small before that. */
    private fun list(cells: List<Cell>): Numbers {
        class One(val cell: Cell) {
            val icon = Signs.of(cell.name)
            val name = Ink("§7${cell.name}")
            val number = Ink(cell.number)
            val parts = cell.parts.map { Ink("", Paint.pale(Theme.paint(it), PALE)) }
            val text = Theme.paint(View.text(listOf(Line.Numbers(listOf(cell), "list"))).single())
        }
        val all = cells.map(::One)
        val indent = if (all.any { it.icon != null }) SIGN * unit else 0

        fun left(one: One) = indent + width(one.name.text) * unit

        fun parts(one: One) = one.parts.sumOf { (width(it.text) + BESIDE) * small }
        val need = all.maxOf { left(it) + LEAST_GAP * unit + parts(it) + width(it.number.text) * unit }
        return Numbers(need) {
            for (one in all) {
                val name = text(one.name, indent, 0, unit, Size.STATS)
                val number = ends(one.number, inner, 0, unit, Size.STATS)
                val isBeside = left(one) + LEAST_GAP * unit + parts(one) + number.width <= inner
                val low = LOW * (unit - small)
                var x = number.x - parts(one)
                val start = listOfNotNull(one.icon?.let { sign(it, 0, 0, Paint.first(one.cell.number)) }, name)
                if (isBeside) {
                    val pieces = start + listOfNotNull(dots(name.x + name.width, x, 0, unit)) + one.parts.map { part ->
                        text(part, x, low, small, Size.TEXT).also { x += it.width + BESIDE * small }
                    } + number
                    placed += Row((LINE + 1) * unit, one.text, pieces)
                    continue
                }
                placed += Row(
                    (LINE + 1) * unit,
                    one.text,
                    start + listOfNotNull(dots(name.x + name.width, number.x, 0, unit), number),
                )
                // The card is as wide as it may be: the brackets have a row of their own.
                x = maxOf(0, inner - parts(one) + BESIDE * small)
                val below =
                    one.parts.map { part -> text(part, x, 0, small, Size.TEXT).also { x += it.width + BESIDE * small } }
                if (below.isNotEmpty()) placed += Row(LINE * small, null, below)
            }
        }
    }

    /** Two beside each other when there is room, each with its number at its right edge. */
    private fun columns(cells: List<Cell>): Numbers {
        val inks = cells.map { Ink("§7${it.name}") to Ink(it.number) }
        val cell = inks.maxOf { width(it.first.text) + LEAST_GAP + width(it.second.text) } * unit
        return Numbers(cell) {
            val count = if (2 * cell + APART * unit <= inner && cells.size > 1 && frame.columns > 1) 2 else 1
            val wide = (inner - (count - 1) * APART * unit) / count
            for (row in inks.chunked(count)) {
                val pieces = row.flatMapIndexed { i, (name, number) ->
                    val left = text(name, i * (inner - wide), 0, unit, Size.STATS)
                    val right = ends(number, left.x + wide, 0, unit, Size.STATS)
                    listOfNotNull(left, dots(left.x + left.width, right.x, 0, unit), right)
                }
                placed += Row((LINE + 1) * unit, text(row), pieces)
            }
        }
    }

    private fun text(cells: List<Pair<Ink, Ink>>) = cells.foldIndexed(Component.empty()) { i, all, (name, number) ->
        all
            .append(if (i == 0) "" else "   ")
            .append(name.text)
            .append(": ")
            .append(number.text)
    }

    private fun icons(cells: List<Cell>): Numbers {
        class One(val icon: Icon, val color: Int, val name: Ink, val number: Ink)
        val twice = twice(cells)
        val (known, others) = cells.partition { Signs.isKnown(it.name) && it !in twice }
        val all = known.map { One(Signs.of(it.name)!!, Paint.first(it.number), Ink("§7${it.name}"), Ink(it.number)) }
        val cell = ((all.maxOfOrNull { width(it.number.text) } ?: 0) + SIGN + APART) * unit
        val rest = when {
            others.isEmpty() -> null
            others.any { !Signs.isKnown(it.name) && Signs.of(it.name) != null } -> list(others)
            else -> columns(others)
        }
        val need = minOf(frame.columns, all.size) * cell - APART * unit
        return Numbers(maxOf(need, rest?.need ?: 0)) {
            val count = ((inner + APART * unit) / cell).coerceIn(1, frame.columns)
            val step = maxOf(cell, (inner + APART * unit) / count)
            for (row in all.chunked(count)) {
                val pieces = row.flatMapIndexed { i, one ->
                    listOf(
                        sign(one.icon, i * step, 0, one.color),
                        text(one.number, i * step + SIGN * unit, 0, unit, Size.STATS),
                    )
                }
                placed += Row((LINE + 2) * unit, text(row.map { it.name to it.number }), pieces)
            }
            rest?.lay?.invoke()
        }
    }

    /** The two highest numbers are what the item is for: no list of ours has to know it. */
    private fun large(cells: List<Cell>): Numbers {
        val top = cells.sortedByDescending { value(it.number) }.take(2)
        val inks = top.map { Ink("§7${it.name}") to Ink(it.number) }
        val size = 2 * unit
        val wide = inks.maxOf { (name, number) -> maxOf(width(name.text) * unit, width(number.text) * size) }
        val rest = columns(cells - top.toSet())
        return Numbers(maxOf(2 * wide + APART * unit, rest.need)) {
            // On a narrow card there is no room for two.
            if (2 * wide + APART * unit > inner) return@Numbers columns(cells).lay()
            val step = (inner + APART * unit) / 2
            val pieces = inks.flatMapIndexed { i, (name, number) ->
                listOf(
                    text(number, i * step, 0, size, Size.STATS),
                    text(name, i * step, LINE * size, unit, Size.STATS),
                )
            }
            placed += Row((LINE + 1) * size + (LINE + 2) * unit, text(inks), pieces)
            rest.lay()
        }
    }

    private fun value(number: String) =
        NUMBER
            .find(Reader.plain(number))
            ?.value
            ?.replace(",", "")
            ?.toBigDecimalOrNull() ?: BigDecimal.ZERO

    private fun gems(line: Line.Gems) = if (line.isLarge) frame.gems(line.slots) else line.slots.map { null }

    /** The frame has the colour of how good the gem is, the sign in it that of the gem. No word says that they are slots. */
    private fun slots(line: Line.Gems) {
        val gems = gems(line)
        val side = side(line)
        val step = (side + 2) * unit
        val rows = line.slots.zip(gems).chunked(maxOf(1, (inner + 2 * unit) / step))
        rows.forEachIndexed { i, row ->
            val boxes = row.mapIndexed { at, (slot, gem) -> Piece.Slot(slot, gem, at * step, 0, unit, side) }
            placed += Row(step, if (i == 0) Theme.paint(line.text) else null, boxes)
        }
    }

    /** Where gems are items there is room for one in every box, also in an empty one. */
    private fun side(line: Line.Gems) = if (line.isLarge) Piece.GEM else Piece.SLOT

    private companion object {
        /** In pixels of the font, as the letters: 7 high, one below, and one between two rows. */
        const val LINE = 9
        const val LOW = 7

        /** At the edges of the card, and between two groups. */
        const val PAD = 6
        const val SIDE = 2
        const val APART = 10
        const val BETWEEN = 5
        const val SIGN = 10
        const val ICON = 7
        const val BESIDE = 3
        const val SHORT_BAR = 60

        /** A card gets wider for so many slots. */
        const val MOST_SLOTS = 5

        /** What stays free between two texts at least. */
        const val LEAST_GAP = 5
        const val LEAST_DOTS = 3
        const val PALE = 0.5f
        const val CALM = 0.35f

        /** More rows of enchants than this are small. */
        const val MOST_LARGE = 3

        /** What stands before the first word: room, and the sign of a list. */
        val HANG = Regex("""^ *(?:[^\p{L}\p{N} ]+[ ${Signs.BOUND}])?""")

        /** The game's white and gray: the part of a bar that is not there yet. */
        val EMPTY get() = setOf(0xFFFFFF, 0xAAAAAA, 0x555555, Theme.text and 0xFFFFFF, Theme.dark and 0xFFFFFF)
        val NUMBER = Regex("""\d[\d,]*(?:\.\d+)?""")
    }
}
