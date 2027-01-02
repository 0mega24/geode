package dev.omega24.geode.module.tooltips

import dev.omega24.geode.game.Rarity
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.TallTooltip
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.ui.components.Bar
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.FinishedLayout
import dev.omega24.geode.ui.components.Ink
import dev.omega24.geode.ui.components.LayoutBuilder
import dev.omega24.geode.ui.components.Leader
import dev.omega24.geode.ui.components.Mark
import dev.omega24.geode.ui.components.Picture
import dev.omega24.geode.ui.components.joined
import dev.omega24.geode.ui.components.pieces
import dev.omega24.geode.ui.components.textOf
import net.minecraft.client.StringSplitter
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.util.ARGB
import net.minecraft.util.FormattedCharSequence

/** In pixels of the menus. [room] is how high it is without the strip. */
data class Screen(val guiScale: Int, val width: Int, val room: Int)

/**
 * What a card needs to know besides its lines. [item] stands beside its name and is null for a button; [data] is what
 * Hypixel says about it. [given] has the texts of the game for lines with more than a colour, such as letters that
 * flicker. [thing] is the item with an id, null when nobody knows it.
 */
class Frame(
    val options: Options,
    val screen: Screen,
    val rarity: Rarity? = null,
    val chroma: Chroma = Chroma.ALL,
    val item: Thing? = null,
    data: CompoundTag = CompoundTag(),
    val given: Map<String, Component> = emptyMap(),
    private val isWhole: Boolean = false,
    private val thing: (String) -> Thing? = { null },
) {
    private val installed = Installed(data)

    fun part(part: Part) = if (part.isMissing) null else installed.part(part.kind)?.let(thing)

    fun gems(slots: List<String>) =
        installed.gems(slots).map { id -> id?.takeIf { !isWhole || options.hasAltItems }?.let(thing) }
}

/** A line of another mod. One that fits is drawn as it came. */
private class OtherInk(private val line: FormattedCharSequence) : Ink(Paint.text(line)) {
    override fun draw(canvas: Canvas) = canvas.text(line, 0, 0)
}

/**
 * Where everything on a card stands, from [lines] of ours and those that [others] add below them. It is worked out once
 * and drawn many times. All numbers are pixels of the screen, so letters stay sharp.
 */
class Layout(
    lines: List<Line>,
    val hint: Ink?,
    private val frame: Frame,
    font: StringSplitter,
    others: List<FormattedCharSequence> = emptyList(),
) {
    private val options = frame.options
    private val scale = frame.screen.guiScale
    private val item = frame.item.takeIf { options.hasPicture }
    private val builder = LayoutBuilder(font)

    /** Screen pixels for one pixel of a text of this size. */
    private val sizes = Size.entries.associateWith { TallTooltip.dots(scale, options.percent(it)) }
    val unit = sizes.getValue(Size.STATS)
    val small = sizes.getValue(Size.TEXT)
    val pad = PAD * unit
    private val leader = if (options.hasDots) Leader(small, 2 * unit, Paint.quiet(DOT)) else null
    private val stats = Stats(builder, unit, small, leader, options.columns)
    private val names = lines.filterIsInstance<Line.Names>()
    private val boxes = lines.associateWith(::box)

    /** The width for the content. That of a button is not wider than its words. */
    val inner: Int
    private val laid: FinishedLayout
    val marks get() = laid.marks
    val rows get() = laid.rows

    /** How high all of it is, and how much of that shows at once. */
    val content: Int
    val view: Int
    val width: Int
    val height: Int

    /** Where each page starts; empty when it does not have pages. */
    val pages: List<Int>

    /** The rows as text, for all that reads tooltips and for the game when we can not draw. */
    val texts: List<Component>
    val isTall get() = content > view
    val shine by lazy {
        frame.rarity
            ?.takeIf { options.shines(it) && options.rarityStyle != "off" }
            ?.let { Shine(it.color, width / unit, height / unit, PAD, CUT) }
    }

    init {
        val widest = minOf(options.widest, frame.screen.width - EDGES) * scale
        val most = widest / unit * unit - 2 * pad - SIDE * unit
        val least = if (frame.item == null) 0 else minOf(up(options.narrowest * scale - 2 * pad), most)
        val name = if (frame.item == null) builder.width(name(lines[0] as Line.Head)) * sizes.getValue(Size.NAME) else 0
        val below = others.map { builder.text(OtherInk(it), unit, Stats.PITCH).saying(null) }
        val needs = (boxes.values + below).map { it.need } + (hint?.let { builder.width(it) * small } ?: 0)
        val texts = lines.filterIsInstance<Line.Words>().filter { it.wraps }.map { ink(it) to sizes.getValue(it.size) }
        val from = up((needs + name).max().coerceIn(least, most))
        inner = builder.widen(texts, from, minOf(most, from + from / 5), 2 * unit)
        laid = builder.stack(listOf(card(nestle(lines))) + below).lay(inner)
        content = laid.bottom
        val room = (frame.screen.room - 2 * EDGE) * scale * options.height / 100 - 2 * pad
        val hasPages = options.scrollStyle == "pages"
        val hasFoot = hint != null || (content > room && hasPages)
        val foot = if (hasFoot) LayoutBuilder.LETTER * small + pad else 0
        val open = maxOf(room - foot, LayoutBuilder.LINE * unit)
        pages = if (content > open && hasPages) pages(open) else emptyList()
        view = minOf(content, open)
        width = inner + 2 * pad + if (isTall) SIDE * unit else 0
        val low = if (others.isEmpty()) laid.low else content
        height = up(view + foot + 2 * pad - if (hasFoot || isTall) small else content - low)
        this.texts = rows.mapNotNull { it.says } + listOfNotNull(hint?.text)
    }

    /** The tile is drawn in whole units. */
    private fun up(pixels: Int) = (pixels + unit - 1) / unit * unit

    /** A page ends between two texts when that leaves it more than half full. */
    private fun pages(room: Int): List<Int> {
        val tops = rows.map { it.top } + laid.height
        val out = mutableListOf(0)
        for (i in rows.indices) {
            if (tops[i + 1] - out.last() <= room) continue
            val gap = (i downTo 1).firstOrNull { rows[it - 1].isGap && tops[it] - out.last() > room / 2 }
            out += tops[gap?.takeIf { tops[i + 1] - tops[it] <= room } ?: i]
        }
        return out
    }

    private fun ink(coded: String) = frame.given[coded]?.let(::SignedInk) ?: ink(coded, Chroma.ALL)

    private fun ink(line: Line.Words) = ink(line.text)

    /** The head has a line below it unless only the foot follows. It stands in the middle of a gap like any other. */
    private fun card(lines: List<Line>): Box {
        val head = head(lines[0] as Line.Head)
        val rest = lines.drop(1)
        val groups = rest
            .runs { _, line -> line is Line.Gap }
            .map { it - Line.Gap }
            .filter { it.isNotEmpty() }
            .map(::group)
        val hasRest = rest.any { it !is Line.Gap && (it as? Line.Words)?.isFoot != true }
        if (options.line == "off" || !hasRest) return builder.groups(listOf(head) + groups, pad)
        val thick = Divider.thick(options.line, unit, small)
        val around = (pad - thick + 1) / 2
        val top = builder.groups(listOf(head, divider(thick)), around, says = null)
        return builder.groups(listOf(top, builder.groups(groups, pad)), around)
    }

    /** In the colour of the rarity, but calmer than the border. */
    private fun divider(thick: Int) = Box { room ->
        val color = ARGB.srgbLerp(CALM, ARGB.opaque(frame.rarity?.color ?: Theme.dark), Theme.ground)
        val divider = Divider(options.line, room, thick, color) { shine }
        FinishedLayout(listOf(Mark(divider, 0, 0, room, thick)), room, thick)
    }

    /** What is installed has a box as a gem has it, and all lines up to the next one stand beside it. */
    private fun group(lines: List<Line>): Box {
        fun part(line: Line) = (line as? Line.Words)?.part?.takeIf { options.hasPartItems }
        val runs = lines.runs { _, line -> part(line) != null }.map { run ->
            val texts = builder.stack(run.map(boxes::getValue))
            val part = part(run[0]) ?: return@map texts
            builder.beside(listOf(slot(Slot.of(part, frame.part(part))), texts), BETWEEN * unit)
        }
        return builder.stack(runs)
    }

    private fun slot(slot: Slot, below: Int = 0): Box {
        val side = slot.side * unit
        return Box(side) {
            FinishedLayout(listOf(Mark(slot, 0, 0, side, side, unit.toFloat())), side, side + below, low = side)
        }
    }

    /** The picture of the item takes a third of the card at most. */
    private val side get() = if (item == null) 0 else minOf(Picture.SIDE * scale * options.pictureSize / 100, inner / 3)

    private fun name(line: Line.Head) = frame.given[line.name]?.let(::SignedInk) ?: ink(line.name, frame.chroma)

    /** The name gets smaller, down to the stats, before it breaks. */
    private fun fitted(line: Line.Head): Pair<List<Ink>, Int> {
        val room = if (side == 0) inner else inner - side - BETWEEN * unit
        val name = name(line)
        val largest = sizes.getValue(Size.NAME)
        val least = minOf(unit, largest)
        val size = (largest downTo least).firstOrNull { builder.width(name) * it <= room } ?: least
        return builder.rows(name, room / size, more = 0) to size
    }

    /** The skin and the dye stand right below a name of one row. When the name breaks they stay where they are. */
    private fun nestle(lines: List<Line>): List<Line> {
        val head = lines[0] as Line.Head
        val looks = lines.filterIsInstance<Line.Words>().filter { it.isLook }
        if (looks.isEmpty() || fitted(head).first.size > 1) return lines
        return listOf(Line.Head(head.name, head.stars, looks.map { it.text } + head.notes)) + (lines.drop(1) - looks)
    }

    private fun head(line: Line.Head): Box {
        val (name, size) = fitted(line)
        val stars = if (line.stars.isEmpty()) emptyList() else listOf(builder.text(ink(line.stars), size))
        val notes = line.notes.map { builder.text(ink(it), small) }
        val texts = builder.stack(name.map { builder.line(it, size) } + stars + notes)
        if (item == null) return texts
        return builder.beside(listOf(builder.picture(side, item.stack), texts), BETWEEN * unit)
    }

    /** What [line] looks like. It needs some width when it should not break; a text takes what there is. */
    private fun box(line: Line): Box = when (line) {
        is Line.Words -> words(line)
        is Line.Numbers -> stats.box(line)
        is Line.Count -> stats.count(line, ink(line.text))
        is Line.Pair -> pair(line)
        is Line.Gems -> gems(line)
        is Line.Names -> Box { room -> names(line, nameSize(room)).lay(room) }
        is Line.Head, Line.Gap -> builder.stack(emptyList())
    }

    private fun words(line: Line.Words): Box {
        val given = ink(line)
        filled(given.text)?.let { return bar(it).saying(given.text) }
        val size = sizes.getValue(line.size)
        val pitch = if (line.size == Size.TEXT) LayoutBuilder.LINE else Stats.PITCH
        val ink = if (line.isCalm) SignedInk(Paint.pale(given.text, CALM)) else given
        val hang = if (line.hangs) HANG.find(ink.text.string)?.value.orEmpty() else ""
        val text = builder.text(ink, size, pitch, builder.width(FormattedText.of(hang)) * size)
        val box = if (line.right.isEmpty()) text else cost(ink, text, ink(line.right), size)
        return if (line.wraps) box.modest else box
    }

    /** What does not fit beside the first words of a [text] stands below them, still at the right edge. */
    private fun cost(ink: Ink, text: Box, right: Ink, size: Int): Box {
        val end = builder.line(right, small)
        val least = LEAST * unit
        return Box(text.need + least + end.need) { room ->
            if (end.need > room / 2 && text.need + least + end.need > room) {
                val below = builder.ends(builder.blank(size, Stats.PITCH), end).saying(right.text)
                return@Box builder.stack(listOf(text, below)).lay(room)
            }
            val rows = builder.rows(ink, (room - end.need - least) / size)
            val lines = rows.map { builder.line(it, size, Stats.PITCH) }
            val first = builder.ends(lines[0], end, least, leader).saying(joined(rows[0].text, right.text, "  "))
            builder.stack(listOf(first) + lines.drop(1)).lay(room)
        }
    }

    private class Filled(val full: Int, val all: Int, val number: Ink)

    /** The bar of a level, which the game writes as crossed out spaces: its number would lie on the end. */
    private fun filled(text: Component): Filled? {
        val (bar, others) = text.pieces().partition { (piece, style) -> style.isStrikethrough && piece.isBlank() }
        val number = others.dropWhile { (piece) -> piece.isBlank() }
        if (bar.isEmpty() || number.isEmpty()) return null
        val full = bar.filter { (_, style) -> style.color?.value !in EMPTY }
        return Filled(full.sumOf { it.first.length }, bar.sumOf { it.first.length }, SignedInk(textOf(number)))
    }

    private fun bar(filled: Filled): Box {
        val hasBar = options.hasBars || frame.item == null
        val number = builder.line(filled.number, unit)
        return Box(SHORT_BAR * unit + number.need) { room ->
            val long = room - number.need - BETWEEN * unit
            val bar = Bar(long, 2 * unit, long * filled.full / filled.all, Paint.quiet(TRACK), Theme.green)
            val end = builder.ends(builder.blank(unit, Stats.PITCH), number).lay(room)
            val mark = Mark(bar, 0, (LayoutBuilder.LOW - 1) / 2 * unit, long, 2 * unit)
            FinishedLayout(if (hasBar) listOf(mark) + end.marks else end.marks, room, end.height, end.low)
        }
    }

    private fun pair(line: Line.Pair): Box {
        val name = Line.Words(line.name, Size.TEXT)
        if (line.text.isEmpty()) return words(name)
        val inks = listOf(ink(line.name), ink(line.text))
        val row =
            builder
                .row(inks.map { builder.line(it, small) }, APART * small)
                .saying(joined(inks[0].text, inks[1].text, "  "))
        return row.or(builder.stack(listOf(words(name), words(Line.Words(line.text, Size.TEXT))))).modest
    }

    /**
     * The frame has the colour of how good the gem is, the sign in it that of the gem. No word says that they are slots.
     * Where gems are items there is room for one in every box, also in an empty one.
     */
    private fun gems(line: Line.Gems): Box {
        val gems = if (line.isLarge) frame.gems(line.slots) else line.slots.map { null }
        val side = if (line.isLarge) Slot.LARGE else Slot.SMALL
        val boxes = line.slots.zip(gems) { slot, gem -> slot(Slot(slot, gem, side), below = 2 * unit) }
        val need = minOf(boxes.size, MOST_SLOTS) * (side + 2) * unit
        return Box(need, lay = builder.flow(boxes, 2 * unit).saying(Theme.paint(line.text)).lay)
    }

    /** A name that is longer than a row breaks. */
    private fun names(line: Line.Names, size: Int) = Box { room ->
        val rows = breaks(line, room / size).flatMap { builder.rows(it, room / size) }
        builder.stack(rows.map { builder.line(it, size) }).lay(room)
    }

    /** When you leave the size of the names of enchants to us, few are large and many are small. */
    private fun nameSize(room: Int): Int {
        if (options.percent(Size.ENCHANTS) != Design.AUTO) return sizes.getValue(Size.ENCHANTS)
        val isMany = names.map { breaks(it, room / unit) }.any { rows ->
            rows.size > MOST_LARGE || rows.any { builder.width(it) > room / unit }
        }
        return if (isMany) small else unit
    }

    /** As many names in a row as fit, each with a comma behind it but the last one. */
    private fun breaks(line: Line.Names, room: Int): List<Ink> {
        val rows = mutableListOf(line.names[0])
        for (name in line.names.drop(1)) {
            val longer = "${rows.last()}§7, $name"
            if (builder.width(ink("$longer,")) <= room) {
                rows[rows.lastIndex] = longer
            } else {
                rows[rows.lastIndex] += "§7,"
                rows += name
            }
        }
        return rows.map(::ink)
    }

    companion object {
        /** All of these are in pixels of a letter: what is free at the edges and between two groups. */
        private const val PAD = 6

        /** What stays free at an edge of the screen, and at both sides of it, in pixels of the menus. */
        const val EDGE = 4
        private const val EDGES = 24

        /** For the scroll bar. It has its room from the start, so a card that gets tall is still not too wide. */
        private const val SIDE = 2

        /** Between two things that stand beside each other, and between two texts at least. */
        const val APART = 10
        private const val BETWEEN = 5
        const val LEAST = 5
        private const val SHORT_BAR = 60

        /** How much the corners of the border lack. */
        const val CUT = 3

        /** A card gets wider for so many slots. */
        private const val MOST_SLOTS = 5

        /** More rows of enchants than this are small. */
        private const val MOST_LARGE = 3
        private const val CALM = 0.35f
        private const val DOT = 0.45f
        private const val TRACK = 0.6f

        /** What stands before the first word: room, and the sign of a list. */
        private val HANG = Regex("""^ *(?:[^\p{L}\p{N} ]+[ ${Ink.BOUND}])?""")

        /** The game's white and gray: the part of a bar that is not there yet. */
        private val EMPTY
            get() = setOf(0xFFFFFF, 0xAAAAAA, 0x555555, Theme.text and 0xFFFFFF, Theme.dark and 0xFFFFFF)
    }
}
