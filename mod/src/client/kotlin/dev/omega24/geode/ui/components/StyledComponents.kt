package dev.omega24.geode.ui.components

import dev.omega24.geode.game.MenuItemState
import dev.omega24.geode.game.Rarity
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.MenuTheme
import dev.omega24.geode.hud.Shape
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.cell
import dev.omega24.geode.hud.frame
import dev.omega24.geode.hud.key
import dev.omega24.geode.hud.light
import dev.omega24.geode.hud.row
import dev.omega24.geode.hud.short
import dev.omega24.geode.ui.Clickable
import dev.omega24.geode.ui.toggle
import net.minecraft.client.StringSplitter
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.util.ARGB
import net.minecraft.world.item.ItemStack
import kotlin.math.abs
import kotlin.math.roundToInt

/** Says more about a thing at the mouse, which is at [x] and [y]. */
fun interface Tip {
    fun show(graphics: GuiGraphicsExtractor, x: Int, y: Int)
}

/**
 * What the mouse can do with a piece: all of it is lit under the mouse, and all of it takes the [click]. One that stands
 * for a [slot] of the open menu leaves the click and the text at the mouse to the game.
 */
abstract class Touch(val tip: Tip?, val click: (() -> Unit)?, val slot: Int? = null) : Drawing {
    val isAlive get() = tip != null || click != null || slot != null

    /** Only the page knows where the mouse is, and says so before it draws. */
    var isLit = false

    /** Whether the page goes to it when it is laid out. */
    var isWanted = false
}

/** A button that is a picture. [title] is what the mouse is told. */
class PageButton(
    val stack: ItemStack,
    val title: String,
    val isChosen: Boolean = false,
    val click: (() -> Unit)? = null,
    val slot: Int? = null,
)

/** A thing on a [chart][StyledComponents.chart], with its middle at [x] and [y]. Dots lead to it [from] another one. */
class Spot(
    val x: Int,
    val y: Int,
    val stack: ItemStack,
    val name: String,
    val from: Spot?,
    val isChosen: Boolean,
    val click: () -> Unit,
)

/**
 * The pieces of a page. A page only says what stands where: how large a piece is, its colours, the gaps and what the
 * mouse does stand here. [unit] is how many pixels of the screen one of the game has, and [small] those of small text.
 */
class StyledComponents(private val font: StringSplitter, private val unit: Int, private val small: Int) {
    private val builder = LayoutBuilder(font)

    /** What the page has for its content, in pixels of the screen. Only the page knows it, and says so before it lays. */
    internal var high = 0

    /** One thing on the mouse. */
    private inner class Frame(
        private val width: Int,
        private val height: Int,
        tip: Tip?,
        click: (() -> Unit)?,
        slot: Int? = null,
        private val art: Canvas.(width: Int, height: Int, isLit: Boolean) -> Unit,
    ) : Touch(tip, click, slot) {
        override fun draw(canvas: Canvas) = canvas.art(width / unit, height / unit, isLit)

        val mark get() = Mark(this, 0, 0, width, height, unit.toFloat())
    }

    /** As much text as you like, in rows; [isSmall] for what you read second. */
    fun text(coded: String, isSmall: Boolean = false) =
        builder.text(Ink(Theme.paint(coded)), if (isSmall) small else unit)

    /** One row, which ends with two dots where there is no room for all of it. */
    fun row(coded: String, isSmall: Boolean = false): Box {
        val size = if (isSmall) small else unit
        val ink = Ink(Theme.paint(coded))
        val need = builder.width(ink) * size
        return Box(need) { room -> builder.line(if (need <= room) ink else cut(ink, room / size), size).lay(room) }
    }

    private fun cut(ink: Ink, room: Int): Ink {
        val dots = FormattedText.of("..")
        val head = font.headByWidth(ink.text, (room - builder.width(dots)).coerceAtLeast(0), Style.EMPTY)
        return Ink(textOf(FormattedText.composite(head, dots).pieces()))
    }

    /** Below each other as rows of one group. */
    fun rows(vararg all: Box) = rows(all.toList())

    fun rows(all: List<Box>) = builder.groups(all.map { it.seen() }, Space.NEAR * unit)

    /** Below each other as things that have nothing to do with each other. */
    fun groups(vararg all: Box) = builder.groups(all.map { it.seen() }, Space.APART * unit)

    /** Letters such as g go below their line, and the gap to the next thing begins there. */
    private fun Box.seen() = Box(need, least) { room ->
        lay(room).run { FinishedLayout(marks, width, height, maxOf(low, bottom), rows) }
    }

    /** Something that draws itself, as [high] as it says for a width, and takes its own clicks. */
    fun controls(high: (width: Int) -> Int, show: Canvas.(clicks: Clickable, width: Int) -> Unit) = Box { room ->
        val (width, height) = room / unit to high(room / unit) * unit
        val mark = Mark(Controls { show(it, width) }, 0, 0, room, height, unit.toFloat())
        FinishedLayout(listOf(mark), room, height)
    }

    /** A line to write in, as high as a button. The [hint] stands there until you write. */
    fun field(box: EditBox, hint: String) = controls({ BUTTON }) { clicks, width ->
        tile(width, BUTTON, Theme.slot, Theme.cardEdge, cut = 1)
        val y = (BUTTON - LayoutBuilder.LETTER) / 2
        if (box.value.isEmpty()) text(font.short(hint, width - 3 * Space.EDGE), 2 * Space.EDGE, y, Theme.quiet)
        field(box, Space.APART, y, width - 2 * Space.APART, clicks)
    }

    /** A line with [before] at its left and [after] at its right; [middle] has what is left. */
    fun toolbar(before: List<Box>, middle: Box, after: List<Box>): Box {
        val gap = Space.NEAR * unit
        val fixed = (before + after).sumOf { it.need + gap }
        return Box(fixed + LEAST_FIELD * unit) { room ->
            val wide = before.map { it.need } + (room - fixed) + after.map { it.need }
            across(before + middle + after, wide, gap).lay(room)
        }
    }

    /** A hole over the whole width, as high as what is [above] and [below] it leaves of the page. */
    fun view(above: Box, window: Window, below: Box) = Box(maxOf(above.need, below.need), below.least) { room ->
        // The edge of a hole is outside of it.
        fun hole(height: Int) = Mark(window, unit, unit, room - 2 * unit, height - 2 * unit, unit.toFloat())

        fun around(height: Int) =
            groups(above.whole(), Box { FinishedLayout(listOf(hole(height)), room, height) }, below).lay(room)
        around(maxOf(high - around(0).low, LEAST_VIEW * unit) / unit * unit)
    }

    /** As many of the [names] as there is room for, and how many more there are. A name is never cut. */
    private fun names(names: List<String>): Box {
        fun words(count: Int): Box {
            val rest = names.size - count
            val end = if (rest > 0) " and $rest more" else ""
            return row("§7${names.take(count).joinToString()}$end", isSmall = true)
        }
        return Box(words(names.size).need) { room ->
            val count = (names.size downTo 1).firstOrNull { words(it).need <= room } ?: 1
            words(count).lay(room)
        }
    }

    /** As far from both edges as the words of a [plate]. */
    fun inset(inside: Box): Box {
        val side = Space.APART * unit
        return Box(inside.need + 2 * side, inside.least + 2 * side) { inside.lay(it - 2 * side).moved(side, 0) }
    }

    /** As many beside each other as there is room for. */
    fun flow(all: List<Box>) = builder.flow(all, Space.APART * unit)

    /** Small words that lead somewhere. */
    fun link(words: String, click: () -> Unit): Box {
        val scale = small / unit.toFloat()
        val text = Theme.paint(words)
        val need = builder.width(text) * small
        return Box(need) { room ->
            val wide = minOf(need, room)
            val shown = if (need <= room) text else cut(Ink(text), room / small).text
            val frame = Frame(wide, LayoutBuilder.LETTER * small, null, click) { _, _, isLit ->
                at(0f, 0f, scale) { text(shown, 0, 0, if (isLit) Theme.accent else Theme.quiet) }
            }
            FinishedLayout(listOf(frame.mark), wide, LayoutBuilder.LETTER * small)
        }
    }

    /**
     * The head of a group that opens in place, with a line of what is in it while it is closed. [isOn] is its switch;
     * null for a group without one. The page goes to the one that [isWanted].
     */
    fun fold(
        title: String,
        inside: List<String>,
        isOn: Boolean?,
        isWanted: Boolean = false,
        turn: () -> Unit = {},
        click: () -> Unit,
    ): Box {
        val name = row(if (isOn == false) "§7$title" else title)
        val words = if (inside.isEmpty()) name else rows(name, names(inside))
        val all = plate(if (isOn == null) words else atEdge(words, switch(isOn, turn)), click = click)
        return Box(all.need, all.least) { room ->
            all.lay(room).also { (it.marks.first().what as Touch).isWanted = isWanted }
        }
    }

    private fun atEdge(words: Box, end: Box) = Box(words.need + end.need) { room ->
        val left = words.lay(room - end.need)
        val right = end.lay(room)
        val low = maxOf(left.low, right.low)
        val atRight = right.moved(room - end.need, (low - right.low) / 2)
        FinishedLayout(left.moved(0, (low - left.low) / 2).marks + atRight.marks, room, low)
    }

    private fun switch(isOn: Boolean, turn: () -> Unit): Box {
        val (wide, high) = (SWITCH + Space.APART) * unit to LayoutBuilder.LETTER * unit
        val frame = Frame(wide, high, null, turn) { width, _, _ -> toggle(width - SWITCH, 0, isOn) }
        return Box(wide) { FinishedLayout(listOf(frame.mark), wide, high) }
    }

    /** What belongs together, with its [title] above. */
    fun list(title: String, all: List<Box>) = rows(listOf(row("§e$title")) + all)

    /** What the page is about, and below that how far you are, with its [number]. */
    fun head(title: String, value: String, share: Float, number: String, color: Int = Theme.accent) =
        groups(ends(row(title), row(value)), bar(share, number, color))

    /** In columns as wide as each needs. Without room for that each gives way, and then the last ones go below. */
    fun columns(vararg all: Box): Box {
        val gap = Space.APART * unit
        val whole = all.map { Box(it.need.whole(), it.least.whole(), lay = it.lay) }
        return Box(whole.sumOf { it.need + gap } - gap, whole.sumOf { it.least + gap } - gap) { room ->
            val lines = mutableListOf(mutableListOf<Box>())
            for (box in whole) {
                val used = lines.last().sumOf { it.least + gap }
                if (used > 0 && used + box.least > room) lines += mutableListOf<Box>()
                lines.last() += box
            }
            builder
                .groups(lines.map { line -> across(line, shares(line, room - gap * (line.size - 1)), gap) }, gap)
                .lay(room)
        }
    }

    /** Ends on a pixel of the game, as a hole has to start on one. */
    private fun Box.whole() = Box(need, least) { room ->
        lay(room).run { FinishedLayout(marks, width, height, maxOf(low, bottom).whole(), rows) }
    }

    /** Rounded up to pixels of the game. */
    private fun Int.whole() = (this + unit - 1) / unit * unit

    /** How much of [room] each gets, in whole pixels of the game; the last one has what is left. */
    private fun shares(line: List<Box>, room: Int): List<Int> {
        val spare = room - line.sumOf { it.least }
        val wish = line.sumOf { it.need - it.least }
        val wide = line.map { box ->
            val more = if (spare <
                wish
            ) {
                spare * (box.need - box.least) / wish
            } else {
                box.need - box.least + (spare - wish) / line.size
            }
            (box.least + more) / unit * unit
        }
        return wide.dropLast(1) + (room - wide.dropLast(1).sum())
    }

    /** In rows of [most], all as wide as each other, and in fewer when their names have no room. */
    fun grid(all: List<Box>, most: Int, gap: Int = Space.NEAR): Box {
        val apart = gap * unit
        val (need, least) = all.maxOf { it.need }.whole() to all.maxOf { it.least }.whole()
        return Box(most * (need + apart) - apart, most * (least + apart) - apart) { room ->
            val many = ((room + apart) / (least + apart)).coerceIn(1, most)
            val ends = (0..many).map { (room + apart) * it / many / unit * unit }
            val wide = ends.zipWithNext { from, to -> to - from - apart }
            builder.groups(all.chunked(many).map { across(it, wide, apart) }, apart).lay(room)
        }
    }

    private fun across(all: List<Box>, wide: List<Int>, gap: Int) = Box { room ->
        val starts = wide.runningFold(0) { x, one -> x + one + gap }
        val laid = all.mapIndexed { i, box -> box.lay(wide[i]) }
        val low = laid.maxOf { it.low }
        FinishedLayout(laid.zip(starts).flatMap { (one, x) -> one.moved(x, 0).marks }, room, low)
    }

    /** Beside each other, all with the same middle; the last one has what is left of the width. */
    fun beside(vararg all: Box) = Space.NEAR.times(unit).let { gap ->
        Box(all.sumOf { it.need + gap } - gap) { room ->
            var left = room
            val laid = all.map { box -> box.lay(left).also { left -= it.width + gap } }
            val low = laid.maxOf { it.low }
            val starts = laid.runningFold(0) { x, one -> x + one.width + gap }
            val marks = laid.zip(starts).flatMap { (one, x) -> one.moved(x, (low - one.low) / 2).marks }
            FinishedLayout(marks, starts.last() - gap, laid.maxOf { it.height }, low)
        }
    }

    /** [value] at the right edge. It is never cut, and [name] has what is left. */
    fun ends(name: Box, value: Box) = Box(name.need + Space.APART * unit + value.need) { room ->
        val right = value.lay(room)
        val left = name.lay(room - right.width - Space.APART * unit)
        val low = maxOf(left.low, right.low)
        val marks = left.moved(0, low - left.low).marks + right.moved(room - right.width, low - right.low).marks
        FinishedLayout(marks, room, maxOf(left.height, right.height), low)
    }

    /** A picture with its words, which have the same middle. */
    fun pictured(picture: Box, words: Box) = builder.beside(picture, words, Space.APART * unit)

    /** Below each other, each in the middle. */
    private fun centred(vararg all: Box) = Box(all.maxOf { it.need }) { room ->
        val middle = all.map { box -> Box { box.lay(room).run { moved((room - width) / 2, 0) } } }
        rows(middle).lay(room)
    }

    /** What the page or a part of it is about, with a thin line below. */
    fun headline(title: String, value: String = ""): Box {
        val words = if (value.isEmpty()) row(title) else ends(row(title), row(value))
        return Box(words.need) { room -> rows(words, rule()).lay(room) }
    }

    /** A thin line from edge to edge. */
    private fun rule() = Box { room ->
        FinishedLayout(listOf(Mark(Bar(room, unit, 0, Theme.cardEdge, 0), 0, 0, room, unit)), room, unit)
    }

    /** How far something is, always with its number beside it. */
    fun bar(share: Float, number: String, color: Int = Theme.accent): Box {
        val words = row(number, isSmall = true)
        val gap = Space.NEAR * unit
        val high = THICK * unit
        return Box(LEAST_BAR * unit + gap + words.need) { room ->
            val right = words.lay(room)
            val wide = room - right.width - gap
            val track = Bar(wide, high, (wide * share.coerceIn(0f, 1f)).roundToInt(), Theme.meter, color)
            val y = (right.low - high + 1) / 2
            val marks = right.moved(room - right.width, 0).marks + Mark(track, 0, y, wide, high)
            FinishedLayout(marks, room, right.height, right.low)
        }
    }

    /** A thing in its slot. The frame has the colour of its [state], else that of its [rarity]; pinned has a dot. */
    fun slot(
        stack: ItemStack,
        state: MenuItemState? = null,
        rarity: Rarity? = null,
        isPinned: Boolean = false,
        tip: Tip? = tip(stack),
        click: (() -> Unit)? = null,
    ): Box {
        val picture = ItemPicture()
        val count = if (stack.count > 1) "${stack.count}" else ""
        val edge = MenuTheme.color(state.takeIf { it != MenuItemState.NEW }) ?: rarity?.let { ARGB.opaque(it.color) }
        val art: Canvas.(Int, Int, Boolean) -> Unit = { side, _, isLit ->
            cell(0, 0)
            if (edge != null) graphics.frame(0, 0, side, edge, MenuTheme.BREATH)
            if (isLit) light(0, 0)
            picture.draw(graphics, stack, 0, 0)
            if (count.isNotEmpty()) textRight(count, side + 1, side - LayoutBuilder.LOW)
            if (state == MenuItemState.LOCKED) spot(0, 0, side, side, Theme.hide)
            if (state == MenuItemState.NEW) fill(side - DOT, 0, DOT, DOT, Theme.aqua)
            if (isPinned) fill(0, 0, DOT, DOT, Theme.title)
        }
        val side = Picture.SIDE * unit
        val mark = Frame(side, side, tip.takeIf { !stack.isEmpty }, click, art = art).mark
        return Box(side) { FinishedLayout(listOf(mark), side, side) }
    }

    /** A [slot] of the open menu, in which the game [draws] what is in it now. */
    fun slot(slot: Int, draws: Drawing): Box {
        val side = Picture.SIDE * unit
        val frame = Frame(side, side, null, null, slot) { _, _, isLit ->
            cell(0, 0)
            if (isLit) light(0, 0)
            draws.draw(this)
        }
        return Box(side) { FinishedLayout(listOf(frame.mark), side, side) }
    }

    /** Where a slot could be. */
    fun gap() = (Picture.SIDE * unit).let { side -> Box(side) { FinishedLayout(emptyList(), side, side) } }

    /** Slots in rows of [wide], as in a chest. */
    fun slots(all: List<Box>, wide: Int) = rows(all.chunked(wide).map { builder.row(it, Space.NEAR * unit) })

    /** Quiet until the mouse comes. The [isMain] one of a page is higher than the others. */
    fun button(words: String, isChosen: Boolean = false, isMain: Boolean = false, click: () -> Unit): Box {
        val height = (if (isMain) MAIN else BUTTON) * unit
        val text = Theme.paint(words)
        val need = builder.width(text) * unit + 2 * Space.EDGE * unit
        val art: Canvas.(Int, Int, Boolean) -> Unit = { width, high, isLit ->
            val isBright = isLit || isChosen
            key(width, high, isLit, isChosen)
            val color = if (isBright) Theme.text else Theme.quiet
            text(text, (width - font.width(text) + 1) / 2, (high - LayoutBuilder.LETTER) / 2, color)
        }
        return Box(need) { FinishedLayout(listOf(Frame(need, height, null, click, art = art).mark), need, height) }
    }

    /** A card with anything on it, [around] which it is so high. All of it is one button. */
    fun plate(
        inside: Box,
        state: MenuItemState? = null,
        tip: Tip? = null,
        slot: Int? = null,
        around: Int = Space.APART,
        click: (() -> Unit)? = null,
    ): Box {
        val (side, top) = Space.APART * unit to around * unit
        return Box(inside.need + 2 * side, inside.least + 2 * side) { room ->
            val laid = inside.lay(room - 2 * side).moved(side, top)
            val height = (laid.low + top).whole()
            val frame = Frame(room, height, tip, click, slot) { width, high, isLit ->
                row(width, high, isLit, state)
                if (state == MenuItemState.LOCKED) spot(0, 0, width, high, Theme.shade)
            }
            FinishedLayout(listOf(frame.mark) + laid.marks, room, height)
        }
    }

    /** A button that is a picture with its name below. */
    fun sign(stack: ItemStack, name: String, slot: Int? = null, click: (() -> Unit)? = null) =
        plate(
            centred(builder.picture(Picture.SIDE * unit) { stack }, row(name, isSmall = true)),
            slot = slot,
            click = click,
        )

    /** A hole in a plate that is as high as so many [lines] of a list beside it. */
    fun window(wide: Int, lines: Int, window: Window): Box {
        val (width, height) = wide * unit to high(lines)
        return Box(width) { FinishedLayout(listOf(Mark(window, 0, 0, width, height, unit.toFloat())), width, height) }
    }

    /** Inside a plate that is as high as so many [lines] of a list. */
    private fun high(lines: Int) =
        (lines * (Picture.SIDE + 3 * Space.NEAR) - Space.NEAR - 2 * Space.APART) * unit

    /** Rows with the same gap between them, from the top to the bottom of a [window]. They are small without room. */
    fun spread(lines: Int, rows: (isSmall: Boolean) -> List<Box>): Box {
        val normal = rows(false)
        val little = spread(rows(true), small, high(lines))
        val isTight = normal.size * (LayoutBuilder.LETTER + Space.NEAR) - Space.NEAR > high(lines) / unit
        return if (isTight) little else spread(normal, unit, high(lines)).or(little)
    }

    private fun spread(all: List<Box>, size: Int, high: Int) = Box(all.maxOfOrNull { it.need } ?: 0) { room ->
        val letter = LayoutBuilder.LETTER * size
        val step = maxOf((high - letter) / maxOf(1, all.size - 1), letter + Space.NEAR * unit)
        val spare = maxOf(0, high - letter - step * (all.size - 1))
        val laid = all.mapIndexed { i, box -> box.lay(room).moved(0, i * step + minOf(i, spare)) }
        FinishedLayout(laid.flatMap { it.marks }, room, maxOf(high, laid.maxOfOrNull { it.bottom } ?: 0))
    }

    /**
     * Things where they lie, on a chart of [width] and [height]. It gets wider when their names need that; with less
     * than [Box.least] a name is cut or lies under the box of another.
     */
    fun chart(width: Int, height: Int, all: List<Spot>): Box {
        val names = all.map { builder.width(Theme.paint(it.name)) * small }
        val need = maxOf(width * unit, width * names.max() / NAME)
        return Box(need, least(width, all, names)) { room ->
            fun x(spot: Spot) = room * spot.x / width / unit
            val wide = room * NAME / width / unit
            val dots = all
                .flatMap { spot ->
                    spot.from?.let { between(x(it), it.y, x(spot), spot.y) }.orEmpty()
                }.filter { (x, y) -> all.none { abs(x - x(it)) <= wide / 2 && abs(y - it.y) <= PLACE / 2 } }
            val shape =
                Shape(room / unit, height, dots.size).apply { for ((x, y) in dots) fill(x, y, 1, 1, Theme.quiet) }
            val lines = Mark({ shape.draw(it.graphics) }, 0, 0, room, height * unit, unit.toFloat())
            val marks = all.map { place(it, wide).moved((x(it) - wide / 2) * unit, (it.y - PLACE / 2) * unit) }
            FinishedLayout(listOf(lines) + marks, room, height * unit)
        }
    }

    /** Without any room between two things it is more than any window has. */
    private fun least(width: Int, all: List<Spot>, names: List<Int>) = all.indices.maxOf { i ->
        val spot = all[i]
        val inside = names[i] * width / maxOf(1, 2 * minOf(spot.x, width - spot.x))
        // Those in the same row, whose box or name could reach this one.
        val beside = all.indices.filter { it != i && abs(all[it].y - spot.y) < PLACE }.maxOfOrNull {
            val far = abs(all[it].x - spot.x)
            maxOf(names[i] * width / maxOf(1, 2 * far - NAME), (names[i] + names[it]) * width / maxOf(1, 2 * far))
        }
        maxOf(inside, beside ?: 0)
    }

    private fun between(fromX: Int, fromY: Int, toX: Int, toY: Int): List<Pair<Int, Int>> {
        val steps = maxOf(abs(toX - fromX), abs(toY - fromY)) / Space.APART
        return (1 until steps).map { fromX + (toX - fromX) * it / steps to fromY + (toY - fromY) * it / steps }
    }

    /** Without a card, so that all of the chart is one picture. */
    private fun place(spot: Spot, wide: Int): Mark {
        val picture = ItemPicture()
        return Frame(wide * unit, PLACE * unit, null, spot.click) { width, high, isLit ->
            val x = (width - Picture.SIDE) / 2
            if (isLit) light(x, 1)
            picture.draw(graphics, spot.stack, x, 1)
            val color = if (spot.isChosen) {
                Theme.accent
            } else if (isLit) {
                Theme.text
            } else {
                Theme.quiet
            }
            val scale = small / unit.toFloat()
            val left = (width - font.width(spot.name) * scale) / 2
            at(left, high - LayoutBuilder.LETTER * scale, scale) { text(spot.name, 0, 0, color) }
        }.mark
    }

    /**
     * One line of a list: a picture, a name, what there is to say at the right, and how far it is below that. A [note]
     * is what you read second; it goes when there is no room for all of it, or it [stands below][isBelow] the name.
     * With that all lines are as high as the two texts need.
     */
    fun line(
        stack: ItemStack,
        name: String,
        value: String = "",
        share: Float? = null,
        state: MenuItemState? = null,
        tip: Tip? = null,
        note: String = "",
        isBelow: Boolean = false,
        slot: Int? = null,
        click: (() -> Unit)? = null,
    ): Box {
        val words = when {
            isBelow && note.isNotEmpty() -> rows(row(name), row(note, isSmall = true))
            value.isNotEmpty() -> ends(row(name), row(value))
            note.isNotEmpty() -> ends(row(name), row(note, isSmall = true)).or(row(name))
            else -> row(name)
        }
        val color = MenuTheme.color(state) ?: Theme.accent
        val main = if (share == null) words else rows(words, thin(share, color))
        val high = if (isBelow) (LayoutBuilder.LETTER + Space.NEAR) * unit + LayoutBuilder.LETTER * small else 0
        return plate(pictured(picture(stack, high), main), state, tip, slot, Space.NEAR, click)
    }

    /** In the middle of what is at least so [high]. */
    private fun picture(stack: ItemStack, high: Int): Box {
        val side = Picture.SIDE * unit
        val all = maxOf(side, high)
        return Box(side) {
            FinishedLayout(
                builder
                    .picture(side) { stack }
                    .lay(side)
                    .moved(0, (all - side) / 2)
                    .marks,
                side,
                all,
            )
        }
    }

    /** A bar in a line, which has its number above it. */
    private fun thin(share: Float, color: Int) = Box { room ->
        val high = THICK * unit
        val full = (room * share.coerceIn(0f, 1f)).roundToInt()
        FinishedLayout(listOf(Mark(Bar(room, high, full, Theme.meter, color), 0, 0, room, high)), room, high)
    }

    /** All about one thing, for the side of a page. */
    fun details(stack: ItemStack, title: String, lines: List<String>): Box {
        val head = pictured(builder.picture(Picture.SIDE * unit) { stack }, text(title))
        return groups(head, builder.stack(lines.map { text(it, isSmall = true) }))
    }

    /** The ground of a page or of its side, unless you want menus without one. */
    fun card(inside: Box): Box {
        val edge = Space.EDGE * unit
        return Box(inside.need + 2 * edge, inside.least + 2 * edge) { room ->
            val laid = inside.lay(room - 2 * edge)
            ground(room, laid.low + 2 * edge, laid.moved(edge, edge).marks)
        }
    }

    internal fun ground(width: Int, height: Int, inside: List<Mark>): FinishedLayout {
        val tile = Drawing { it.tile(width / unit, height / unit, MenuTheme.panel) }
        val ground = Mark(tile, 0, 0, width, height, unit.toFloat()).takeIf { MenuTheme.hasCard }
        return FinishedLayout(listOfNotNull(ground) + inside, width, height)
    }

    /**
     * What gets you away from a page, at its left and outside of the card, so that the card has only content: [back],
     * the pages, and the [buttons] of the chest. A new column begins where [height] ends; the first is next to the card.
     */
    fun rail(
        back: PageButton?,
        pages: List<PageButton>,
        buttons: List<PageButton>,
        height: Int,
        hasNames: Boolean = false,
    ): Box {
        val side = RAIL * unit
        val name = if (hasNames) pages.maxOf { builder.width(Component.literal(it.title)) } + 2 * Space.APART else 0
        val broad = side + name * unit
        val groups = listOf(listOfNotNull(back), pages, buttons).filter { it.isNotEmpty() }
        val columns = mutableListOf(mutableListOf<Pair<PageButton, Int>>())
        var y = 0
        for (group in groups) {
            for (press in group) {
                if (y + side > height && columns.last().isNotEmpty()) {
                    columns += mutableListOf<Pair<PageButton, Int>>()
                    y = 0
                }
                columns.last() += press to y
                y += side + Space.NEAR * unit
            }
            y += (Space.APART - Space.NEAR) * unit
        }
        val step = broad + Space.NEAR * unit
        val marks = columns.asReversed().flatMapIndexed { i, column ->
            column.flatMap { (press, top) -> press(press, broad, hasNames).moved(i * step, top).marks }
        }
        val wide = columns.size * step - Space.NEAR * unit
        return Box(wide) { FinishedLayout(marks, wide, columns.maxOf { it.lastOrNull()?.second ?: 0 } + side) }
    }

    private fun press(press: PageButton, wide: Int, hasName: Boolean): FinishedLayout {
        val picture = ItemPicture()
        val title = Component.literal(press.title)
        val tip = Tip { graphics, x, y -> graphics.setTooltipForNextFrame(game.font, title, x, y) }
        val side = RAIL * unit
        val hasTip = press.slot == null && !hasName
        val frame = Frame(wide, side, tip.takeIf { hasTip }, press.click, press.slot) { width, height, isLit ->
            val isBright = isLit || press.isChosen
            key(width, height, isLit, press.isChosen)
            val edge = (height - Picture.SIDE) / 2
            picture.draw(graphics, press.stack, if (hasName) edge else (width - Picture.SIDE) / 2, edge)
            val y = (height - LayoutBuilder.LETTER) / 2
            if (hasName) text(title, height + Space.APART, y, if (isBright) Theme.text else Theme.quiet)
        }
        return FinishedLayout(listOf(frame.mark), wide, side)
    }

    companion object {
        private val game get() = net.minecraft.client.Minecraft
            .getInstance()
        private const val THICK = 2
        private const val LEAST_BAR = 40
        private const val DOT = 3
        private const val BUTTON = 16
        private const val MAIN = 20
        private const val SWITCH = 20
        private const val LEAST_FIELD = 60
        private const val LEAST_VIEW = 66

        /** How wide a name on a chart may be that is as wide as it asks for, and how high a thing with its name is. */
        private const val NAME = 66
        private const val PLACE = 27

        /** A picture with one pixel around it. */
        private const val RAIL = Picture.SIDE + 2

        /** As the game says it of an item. */
        fun tip(stack: ItemStack) = Tip { graphics, x, y -> graphics.setTooltipForNextFrame(game.font, stack, x, y) }
    }
}
