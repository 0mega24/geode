package dev.omega24.geode.module.tooltips

import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.game.coded
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Icon
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.ARGB
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.ItemStack
import java.math.BigDecimal
import java.util.Optional

/** Text of a card. It is made once, but for letters that change their colour. */
class Ink(private val coded: String, given: Component? = null) {
    private val isChroma = Chroma.CODE in coded
    private var step = -1
    private var now = given ?: if (isChroma) Chroma.paint(coded, 0) else Theme.paint(coded)
    val text = now

    fun now(): Component {
        val step = Chroma.step()
        if (isChroma && step != this.step) {
            this.step = step
            now = Chroma.paint(coded, step)
        }
        return now
    }
}

/** What a card needs to know of the item and the screen. The two last are in pixels of the screen, like all here. */
class Frame(
    val look: Look,
    val guiScale: Int,
    val rarity: Int?,
    /** The text of the game for lines with more than a colour, such as a bar out of crossed out spaces. */
    val given: Map<String, Component>,
    val part: (String) -> ItemStack?,
    val gems: (List<String>) -> List<ItemStack?>,
    val widest: Int,
    val highest: Int,
)

/** A tooltip laid out once and drawn many times. All numbers are pixels of the screen, so letters stay sharp. */
class Card(
    lines: List<Line>,
    private val hint: String,
    private val frame: Frame,
    /** What other mods add to the tooltip; it stands below ours. */
    others: List<FormattedCharSequence> = emptyList(),
) {
    private val font = Minecraft.getInstance().font

    /** Screen pixels for one pixel of a text of this size. */
    private val dots = Size.entries.associateWith { TallTooltip.dots(frame.guiScale, frame.look.sizes.getValue(it)) }
    private val unit = dots.getValue(Size.STATS)
    private val small = dots.getValue(Size.TEXT)

    /** The size of the names of enchants. When you leave it to us, few are large and many are small. */
    private var names = if (frame.look.sizes[Size.ENCHANTS] == Look.AUTO) unit else dots.getValue(Size.ENCHANTS)

    private class Row(val height: Int, val text: Component?, val draw: Canvas.(y: Int) -> Unit) {
        val isGap get() = text == Component.empty()
    }

    private val rows = mutableListOf<Row>()
    private val tops: List<Int>
    private val inner: Int
    private val content: Int

    /** How much of [content] shows at once. */
    private val view: Int
    private val foot: Int
    val width: Int
    val height: Int

    /** Where each page starts; empty when it does not have pages. */
    private val pages: List<Int>

    /** The rows as text, for all that reads tooltips and for the game when we can not draw. */
    val texts: List<Component>
    private val isTall get() = content > view

    init {
        fun widest() = (wishes(lines) + others.map { font.width(it) * unit } + font.width(hint) * small)
            .max()
            .coerceAtMost(frame.widest)
        val wide = widest()
        val isMany = lines.any { it is Line.Names && rows(it, wide).size > MOST_LARGE }
        if (frame.look.sizes[Size.ENCHANTS] == Look.AUTO && isMany) names = small
        inner = widest()
        lay(lines)
        for (text in others) {
            rows += Row((LINE + 1) * unit, null) { y -> at(0f, y.toFloat(), unit.toFloat()) { text(text, 0, 0) } }
        }
        tops = rows.runningFold(0) { y, row -> y + row.height }
        content = tops.last()
        val pad = 2 * PAD * unit
        val most = frame.highest - pad
        val line = LINE * small + GAP * unit
        val hasFoot = hint.isNotEmpty() || (content > most && frame.look.scroll == "pages")
        foot = if (hasFoot) line else 0
        val room = maxOf(most - foot, LINE * unit)
        pages = if (content > room && frame.look.scroll == "pages") pages(room) else emptyList()
        view = minOf(content, room)
        width = up(inner + pad + if (content > view) SIDE * unit else 0)
        height = up(view + foot + pad)
        texts = rows.mapNotNull { it.text } + if (hint.isEmpty()) emptyList() else listOf(Theme.paint(hint))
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

    private fun width(coded: String, size: Int) = font.width(frame.given[coded] ?: Theme.paint(coded)) * size

    /** The lines below the first of a part stand beside its picture too, until the next gap. */
    private fun wishes(lines: List<Line>): List<Int> {
        var indent = 0
        return lines.map { line ->
            if (line == Line.Gap) indent = 0
            if (line is Line.Words && picture(line) != null) indent = ITEM * small
            wish(line) + if (line is Line.Words) indent else 0
        }
    }

    /** How wide a line would like to be. Texts are broken, so they ask for no more than what reads well. */
    private fun wish(line: Line): Int = when (line) {
        is Line.Words -> {
            val size = dots.getValue(line.size)
            val whole =
                width(line.text, size) + if (line.right.isEmpty()) 0 else APART * unit + width(line.right, small)
            if (line.size == Size.TEXT) minOf(whole, READS * unit) else whole
        }

        is Line.Names -> {
            minOf(line.names.sumOf { width("$it, ", names) }, READS * unit)
        }

        is Line.Count -> {
            width(line.text, unit) + line.gives.sumOf { APART * unit + give(it).width }
        }

        is Line.Pair -> {
            minOf(width(line.name, small) + APART * small + width(line.text, small), READS * unit)
        }

        is Line.Numbers -> {
            numbers(line).wish
        }

        is Line.Gems -> {
            gemWidth(line)
        }

        Line.Gap -> {
            0
        }
    }

    private fun picture(line: Line.Words) = line.part.takeIf { it.isNotEmpty() }?.let(frame.part)

    private fun lay(lines: List<Line>) {
        var indent = 0
        var need = 0

        // A picture is higher than the one line beside it.
        fun close() {
            if (need > 0) gap(need)
            indent = 0
            need = 0
        }
        for (line in lines) {
            when (line) {
                is Line.Words -> {
                    picture(line)?.let { stack ->
                        close()
                        indent = ITEM * small
                        need = ITEM * small
                        val drawing = ItemPicture()
                        rows +=
                            Row(0, null) { y ->
                                at(0f, y.toFloat(), small.toFloat()) { drawing.draw(graphics, stack, 0, 0) }
                            }
                    }
                    val before = rows.sumOf { it.height }
                    words(line, indent)
                    need -= rows.sumOf { it.height } - before
                }

                is Line.Names -> {
                    names(line)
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
                    gems(line)
                }

                Line.Gap -> {
                    close()
                    rows += Row(GAP * unit, Component.empty()) {}
                }
            }
        }
        close()
    }

    private fun gap(height: Int) {
        rows += Row(height, null) {}
    }

    private fun Canvas.ink(ink: Ink, x: Int, y: Int, size: Int) =
        at(x.toFloat(), y.toFloat(), size.toFloat()) { text(ink.now(), 0, 0) }

    private fun words(line: Line.Words, indent: Int) {
        bar(frame.given[line.text] ?: Theme.paint(line.text))?.let {
            rows += it
            return
        }
        val size = dots.getValue(line.size)
        val pitch = (if (line.size == Size.TEXT) LINE else LINE + 1) * size
        val right = line.right.takeIf { it.isNotEmpty() }?.let(::Ink)
        val rightWidth = if (right == null) 0 else font.width(right.text) * small
        val room = inner - indent - if (right == null) 0 else rightWidth + APART * small
        val whole = Ink(line.text, frame.given[line.text])
        val parts = if (font.width(whole.text) * size <= room) listOf(whole) else wrap(whole.text, room / size)
        parts.forEachIndexed { i, ink ->
            val end = right.takeIf { i == 0 }
            val text = if (end == null) {
                ink.text
            } else {
                Component
                    .empty()
                    .append(ink.text)
                    .append("  ")
                    .append(end.text)
            }
            rows += Row(pitch, text) { y ->
                ink(ink, indent, y, size)
                // Both stand on the same line, also with two sizes.
                if (end != null) ink(end, inner - rightWidth, y + BASE * (size - small), small)
            }
        }
    }

    private fun wrap(text: Component, width: Int) = font.splitter.splitLines(text, width, Style.EMPTY).map { part ->
        val out = Component.empty()
        part.visit(
            { style, piece ->
                out.append(Component.literal(piece).withStyle(style))
                Optional.empty<Unit>()
            },
            Style.EMPTY,
        )
        Ink("", out)
    }

    private fun rows(line: Line.Names, room: Int): List<String> {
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

    private fun names(line: Line.Names) {
        val size = names
        for (text in rows(line, inner)) {
            val ink = Ink(text)
            rows += Row(LINE * size, ink.text) { y -> ink(ink, 0, y, size) }
        }
    }

    /** The bar of a level, which the game writes as crossed out spaces: its number would lie on the end. */
    private fun bar(text: Component): Row? {
        var (full, all) = 0 to 0
        val color = Theme.green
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
        if (all == 0 || number.siblings.isEmpty()) return null
        val ink = Ink(number.coded)
        return Row((LINE + 1) * unit, text) { y ->
            val top = y + (LINE / 2 - 1) * unit
            fill(0, top, BAR * unit, 2 * unit, Theme.slot)
            fill(0, top, BAR * unit * full / all, 2 * unit, color)
            ink(ink, (BAR + BETWEEN) * unit, y, unit)
        }
    }

    private class Give(val icon: Icon?, val color: Int, val text: Ink, val width: Int)

    /** The number and its sign, as in the stats, or the word when there is no sign. */
    private fun give(cell: Cell): Give {
        val icon = Signs.of(cell.name)
        val text = Ink(if (icon == null) "${cell.number} §7${cell.name}" else cell.number)
        return Give(icon, color(cell.number), text, (font.width(text.text) + if (icon == null) 0 else SIGN) * unit)
    }

    private fun count(line: Line.Count) {
        val name = Ink(line.text)
        val gives = line.gives.map(::give)
        val text = Theme.paint(View.text(listOf(line)).single())
        // The second row is for what gives more than there is room for.
        val isOne = width(line.text, unit) + gives.sumOf { APART * unit + it.width } <= inner
        rows += Row((LINE + 1) * unit, text) { y ->
            ink(name, 0, y, unit)
            var x = if (isOne) width(line.text, unit) + APART * unit else 0
            val top = if (isOne) y else y + (LINE + 1) * unit
            for (give in gives) {
                ink(give.text, x, top, unit)
                give.icon?.let { sign(it, x + font.width(give.text.text) * unit + 2 * unit, top, give.color) }
                x += give.width + APART * unit
            }
        }
        if (!isOne) gap((LINE + 1) * unit)
    }

    private fun Canvas.sign(icon: Icon, x: Int, y: Int, color: Int) =
        at((x + (ICON - icon.width) / 2 * unit).toFloat(), y.toFloat(), unit.toFloat()) { icon.draw(this, 0, 0, color) }

    private fun pair(line: Line.Pair) {
        val name = Ink(line.name)
        val text = Ink(line.text)
        val start = (font.width(name.text) + APART) * small
        if (line.text.isEmpty() || start + font.width(text.text) * small <= inner) {
            val both = Component
                .empty()
                .append(name.text)
                .append("  ")
                .append(text.text)
            rows += Row(LINE * small, both) { y ->
                ink(name, 0, y, small)
                ink(text, start, y, small)
            }
        } else {
            words(Line.Words(line.name, Size.TEXT), 0)
            words(Line.Words(line.text, Size.TEXT), 0)
        }
    }

    private class Numbers(val wish: Int, val lay: () -> Unit)

    private fun numbers(line: Line.Numbers): Numbers = when {
        // Brackets need the names beside them.
        line.isWhole || line.cells.any { it.parts.isNotEmpty() } -> list(line.cells)

        frame.look.stats == "icons" -> icons(line.cells)

        frame.look.stats == "large" && line.cells.size > 2 -> large(line.cells)

        frame.look.stats == "list" -> list(line.cells)

        else -> columns(line.cells)
    }

    /** One in a row: its sign, its name, and at the right its brackets, small and pale, before the number. */
    private fun list(cells: List<Cell>): Numbers {
        class One(val cell: Cell) {
            val icon = Signs.of(cell.name)
            val name = Ink("§7${cell.name}")
            val number = Ink(cell.number)
            val parts = cell.parts.map { Ink("", pale(Theme.paint(it))) }
            val end = font.width(number.text) * unit
            val wide = end + parts.sumOf { (font.width(it.text) + BESIDE) * small }
        }
        val all = cells.map(::One)
        val sign = if (all.any { it.icon != null }) SIGN else 0
        val wide = all.maxOf { (sign + font.width(it.name.text) + BETWEEN) * unit + it.wide }
        return Numbers(wide) {
            for (one in all) {
                val text = Theme.paint(View.text(listOf(Line.Numbers(listOf(one.cell), true))).single())
                rows += Row((LINE + 1) * unit, text) { y ->
                    one.icon?.let { sign(it, 0, y, color(one.cell.number)) }
                    ink(one.name, sign * unit, y, unit)
                    ink(one.number, wide - one.end, y, unit)
                    var x = wide - one.wide
                    for (part in one.parts) {
                        ink(part, x, y + BASE * (unit - small), small)
                        x += (font.width(part.text) + BESIDE) * small
                    }
                }
            }
        }
    }

    /** Nearer to the gray of what is not important; you still see which of them is which. */
    private fun pale(text: Component) = Component.empty().apply {
        for (part in text.siblings) {
            val color = ARGB.srgbLerp(PALE, part.style.color?.let { ARGB.opaque(it.value) } ?: Theme.text, Theme.dark)
            append(Component.literal(part.string).withStyle(part.style.withColor(color and 0xFFFFFF)))
        }
    }

    /** Two beside each other with their numbers in one line, or one when there is no room. */
    private fun columns(cells: List<Cell>): Numbers {
        val inks = cells.map { Ink("§7${it.name}") to Ink(it.number) }
        val names = inks.maxOf { font.width(it.first.text) } * unit
        val numbers = inks.maxOf { font.width(it.second.text) } * unit
        val cell = names + BETWEEN * unit + numbers
        val both = 2 * cell + APART * unit
        val count = if (both <= frame.widest && cells.size > 1) 2 else 1
        return Numbers(if (count == 2) both else cell) {
            // With one column the numbers stay near their names.
            val wide = if (count == 2) (inner - APART * unit) / 2 else cell
            for (row in inks.chunked(count)) {
                rows += Row((LINE + 1) * unit, text(row)) { y ->
                    row.forEachIndexed { i, (name, number) ->
                        val x = i * (wide + APART * unit)
                        ink(name, x, y, unit)
                        ink(number, x + wide - font.width(number.text) * unit, y, unit)
                    }
                }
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
        // Two kinds of wisdom have the same sign, so only their names tell them apart.
        val signs = cells.groupingBy { Signs.of(it.name) }.eachCount()
        val (known, others) = cells.partition { cell -> Signs.of(cell.name)?.let { signs[it] == 1 } == true }
        val all = known.map { One(Signs.of(it.name)!!, color(it.number), Ink("§7${it.name}"), Ink(it.number)) }
        val wide = (all.maxOfOrNull { font.width(it.number.text) } ?: 0) * unit + (SIGN + APART) * unit
        val count = (frame.widest / wide).coerceIn(1, minOf(MOST_ICONS, maxOf(all.size, 1)))
        val rest = if (others.isEmpty()) null else columns(others)
        return Numbers(maxOf(if (all.isEmpty()) 0 else count * wide - APART * unit, rest?.wish ?: 0)) {
            val step = maxOf(wide, (inner + APART * unit) / MOST_ICONS)
            for (row in all.chunked(count)) {
                rows += Row((LINE + 2) * unit, text(row.map { it.name to it.number })) { y ->
                    row.forEachIndexed { i, cell ->
                        sign(cell.icon, i * step, y, cell.color)
                        ink(cell.number, i * step + SIGN * unit, y, unit)
                    }
                }
            }
            rest?.lay?.invoke()
        }
    }

    /** The two highest numbers are what the item is for: no list of ours has to know it. */
    private fun large(cells: List<Cell>): Numbers {
        val top = cells.sortedByDescending { value(it.number) }.take(2)
        val inks = top.map { Ink("§7${it.name}") to Ink(it.number) }
        val size = 2 * unit
        val wide = inks.maxOf { (name, number) -> maxOf(font.width(name.text) * unit, font.width(number.text) * size) }
        val rest = columns(cells - top.toSet())
        return Numbers(maxOf(2 * wide + APART * unit, rest.wish)) {
            val step = (inner + APART * unit) / 2
            rows += Row((LINE + 1) * size + (LINE + 2) * unit, text(inks)) { y ->
                inks.forEachIndexed { i, (name, number) ->
                    ink(number, i * step, y, size)
                    ink(name, i * step, y + LINE * size, unit)
                }
            }
            rest.lay()
        }
    }

    private fun value(number: String) =
        NUMBER
            .find(Reader.plain(number))
            ?.value
            ?.replace(",", "")
            ?.toBigDecimalOrNull() ?: BigDecimal.ZERO

    private fun color(coded: String) =
        Theme
            .paint(coded)
            .siblings
            .firstOrNull()
            ?.style
            ?.color
            ?.let { ARGB.opaque(it.value) } ?: Theme.text

    private fun gemItems(line: Line.Gems) =
        if (line.isWhole) frame.gems(line.slots) else line.slots.map { null }

    private fun gemWidth(line: Line.Gems): Int {
        val label = if (line.isWhole) width("${line.label} ", unit) else 0
        return label + gemItems(line).sumOf { if (it == null) SLOT + 2 else ITEM } * unit
    }

    /** The frame has the colour of how good the gem is, the sign in it that of the gem. Empty ones are dark. */
    private fun gems(line: Line.Gems) {
        val label = if (line.isWhole) Ink(line.label) else null
        val items = gemItems(line)
        val pictures = items.map { ItemPicture() }
        val high = if (items.any { it != null }) ITEM else SLOT + 2
        val text = Theme.paint((listOf(line.label) + line.slots).joinToString(" "))
        rows += Row(high * unit, text) { y ->
            var x = 0
            if (label != null) {
                ink(label, 0, y + (high - LINE) / 2 * unit, unit)
                x += width("${line.label} ", unit)
            }
            line.slots.forEachIndexed { i, slot ->
                val stack = items[i]
                if (stack != null) {
                    at(x.toFloat(), y.toFloat(), unit.toFloat()) { pictures[i].draw(graphics, stack, 0, 0) }
                    x += ITEM * unit
                } else {
                    at(x.toFloat(), y + (high - SLOT) / 2f * unit, unit.toFloat()) { slot(slot) }
                    x += (SLOT + 2) * unit
                }
            }
        }
    }

    private fun Canvas.slot(coded: String) {
        tile(SLOT, SLOT, Theme.slot, color(coded), cut = 1)
        val sign = Reader.plain(coded)[1]
        val inside = color(coded.substringAfter('['))
        val icon = Signs.slot(sign)
        if (icon == null) {
            text("$sign", (SLOT - font.width("$sign") + 1) / 2, 2, inside)
        } else {
            // All that has a sign here has an odd size, so the room around it is the same on each side.
            icon.draw(this, (SLOT - icon.width) / 2, (SLOT - icon.height) / 2, inside)
        }
    }

    private val ground get() = ARGB.color(GROUND, Theme.panel)
    private var glow: Shape? = null
    private val foots = Ink(hint)

    /** [key] is another one for another slot. Returns how far it is scrolled, and how far it can be. */
    fun draw(graphics: GuiGraphicsExtractor, x: Int, y: Int, key: Any?): Pair<Int, Int> {
        val canvas = Canvas(graphics, font, frame.guiScale, 0f)
        val canMove = frame.look.scroll != "off"
        val most = when {
            !isTall || !canMove -> 0
            pages.isNotEmpty() -> pages.size - 1
            else -> content - view
        }
        val at = TallTooltip.scroll(key, most, if (pages.isEmpty()) NOTCH * unit else 1)
        val from = pages.getOrNull(at) ?: at
        // A page ends where the next one starts, so that no row shows by half.
        val end = pages.getOrNull(at + 1) ?: minOf(from + view, content)
        graphics.nextStratum()
        graphics.pose().pushMatrix()
        graphics.pose().scale(1f / frame.guiScale)
        graphics.pose().translate(x.toFloat(), y.toFloat())
        canvas.at(0f, 0f, unit.toFloat()) { canvas.ground() }
        val pad = PAD * unit
        if (isTall) graphics.enableScissor(0, pad, width, pad + end - from)
        for (i in rows.indices) {
            // The picture of a part has no height of its own, and is as high as an item.
            if (tops[i + 1] + (if (rows[i].height == 0) ITEM * small else 0) <= from || tops[i] >= end) continue
            canvas.at(pad.toFloat(), 0f) { with(rows[i]) { canvas.draw(pad + tops[i] - from) } }
        }
        if (isTall) {
            graphics.disableScissor()
            canvas.scrolled(from, at, most)
        }
        if (hint.isNotEmpty()) canvas.at(pad.toFloat(), 0f) { canvas.ink(foots, 0, footY(), small) }
        graphics.pose().popMatrix()
        return at to most
    }

    private fun footY() = height - PAD * unit - LINE * small + small

    private fun Canvas.ground() {
        val (wide, high) = width / unit to height / unit
        val color = frame.rarity?.let(ARGB::opaque)
        // The edge of the theme is glass; what is below must not show through a tooltip.
        val edge = ARGB.srgbLerp(ARGB.alpha(Theme.cardEdge) / 255f, ground, ARGB.opaque(Theme.cardEdge))
        tile(wide, high, ground, color.takeIf { frame.look.rarity == "border" } ?: edge)
        if (color == null) return
        when (frame.look.rarity) {
            "gradient" -> {
                val shape = glow ?: Shape(wide, high, high).also { glow = it }.apply {
                    for (row in 1 until high - 1) {
                        val cut = maxOf(1, CUT - row, CUT - (high - 1 - row))
                        fill(cut, row, wide - 2 * cut, 1, ARGB.color(GLOW * (high - row) / high, color))
                    }
                }
                shape.draw(graphics)
            }

            "bar" -> {
                fill(1, CUT, 2, high - 2 * CUT, color)
            }
        }
    }

    /** Says that there is more, and where. */
    private fun Canvas.scrolled(from: Int, at: Int, most: Int) {
        val pad = PAD * unit
        when (frame.look.scroll) {
            "bar" -> {
                bar(from)
            }

            "fade" -> {
                fade(from > 0, at < most)
                if (from > 0) arrow(UP, pad)
                if (at < most) arrow(DOWN, pad + view - DOWN.height * unit)
            }

            Look.SOFT_BAR -> {
                fade(from > 0, at < most)
                bar(from)
            }

            "pages" -> {
                val text = Ink("§7${at + 1}§8/${pages.size}")
                ink(text, width - pad - font.width(text.text) * small, footY(), small)
            }
        }
    }

    private fun Canvas.bar(from: Int) {
        val pad = PAD * unit
        val x = width - pad / 2 - unit
        val long = maxOf(view * view / content, 4 * unit)
        fill(x, pad, unit, view, Theme.meter)
        fill(x, pad + (view - long) * from / maxOf(1, content - view), unit, long, Theme.accent)
    }

    /** Where the text is cut off it goes into the ground. */
    private fun Canvas.fade(isAbove: Boolean, isBelow: Boolean) {
        val (top, end, high) = Triple(PAD * unit, PAD * unit + view, FADE * unit)
        if (isAbove) graphics.fillGradient(unit, top, width - unit, top + high, ground, ARGB.color(0, ground))
        if (isBelow) graphics.fillGradient(unit, end - high, width - unit, end, ARGB.color(0, ground), ground)
    }

    private fun Canvas.arrow(icon: Icon, y: Int) =
        at((width - icon.width * unit) / 2f, y.toFloat(), unit.toFloat()) { icon.draw(this, 0, 0, Theme.accent) }

    private companion object {
        /** In pixels of the font, as the letters: 8 high and one below. */
        const val LINE = 9
        const val BASE = 7
        const val GAP = 4
        const val PAD = 6
        const val SIDE = 2
        const val APART = 10
        const val BETWEEN = 5
        const val SIGN = 10
        const val ICON = 7
        const val BESIDE = 3
        const val PALE = 0.5f
        const val BAR = 90

        /** More rows of enchants than this are small. */
        const val MOST_LARGE = 3
        const val SLOT = 11

        /** The game's white and gray: the part of a bar that is not there yet. */
        val EMPTY get() = setOf(0xFFFFFF, 0xAAAAAA, 0x555555, Theme.text and 0xFFFFFF, Theme.dark and 0xFFFFFF)
        const val ITEM = 18
        const val READS = 190
        const val FADE = 14
        const val CUT = 3
        const val NOTCH = 20
        const val MOST_ICONS = 4

        /** Letters of the menu below must not shine through. */
        const val GROUND = 0xFF
        const val GLOW = 0x60
        val NUMBER = Regex("""\d[\d,]*(?:\.\d+)?""")
        val UP = Icon("...#...", "..###..", ".#####.", "#######")
        val DOWN = Icon("#######", ".#####.", "..###..", "...#...")
    }
}
