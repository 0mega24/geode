package dev.omega24.geode.ui.components

import dev.omega24.geode.game.RomanLevels
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.MenuTheme
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import net.minecraft.client.StringSplitter
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style

/**
 * The pieces of a page. A page only says what stands where: how large a piece is, its colours, the gaps and what the
 * mouse does stand here. [unit] is how many pixels of the screen one of the game has, and [small] those of small text.
 */
class StyledComponents(private val font: StringSplitter, internal val unit: Int, internal val small: Int) {
    internal val builder = LayoutBuilder(font)

    /** What the page has for its content, in pixels of the screen. Only the page knows it, and says so before it lays. */
    internal var high = 0

    /** One thing on the mouse. */
    internal inner class Frame(
        private val width: Int,
        private val height: Int,
        press: Press,
        private val art: Canvas.(width: Int, height: Int, isLit: Boolean) -> Unit,
    ) : Touch(press) {
        override fun draw(canvas: Canvas) = canvas.art(width / unit, height / unit, isLit)

        val mark get() = Mark(this, 0, 0, width, height, unit.toFloat())
    }

    /** As much text as you like, in rows; [isSmall] for what you read second. */
    fun text(coded: String, isSmall: Boolean = false) =
        builder.text(Ink(Theme.paint(RomanLevels.inNumbers(coded))), if (isSmall) small else unit)

    /** One row, which ends with two dots where there is no room for all of it. */
    fun row(coded: String, isSmall: Boolean = false): Box {
        val size = if (isSmall) small else unit
        val ink = Ink(Theme.paint(RomanLevels.inNumbers(coded)))
        val need = builder.width(ink) * size
        return Box(need) { room -> builder.line(if (need <= room) ink else cut(ink, room / size), size).lay(room) }
    }

    internal fun cut(ink: Ink, room: Int): Ink {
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
    internal fun Box.seen() = Box(need, least) { room ->
        lay(room).run { FinishedLayout(marks, width, height, maxOf(low, bottom), rows) }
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

    /** As far from both edges as the words of a [plate]. */
    fun inset(inside: Box): Box {
        val side = Space.APART * unit
        return Box(inside.need + 2 * side, inside.least + 2 * side) { inside.lay(it - 2 * side).moved(side, 0) }
    }

    /** As many beside each other as there is room for. */
    fun flow(all: List<Box>) = builder.flow(all, Space.APART * unit, ::rows)

    /** What belongs together, with its [title] above. */
    fun list(title: String, all: List<Box>) = rows(listOf(row("§e$title")) + all)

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
    internal fun Box.whole() = Box(need, least) { room ->
        lay(room).run { FinishedLayout(marks, width, height, maxOf(low, bottom).whole(), rows) }
    }

    /** Rounded up to pixels of the game. */
    internal fun Int.whole() = (this + unit - 1) / unit * unit

    /** How much of [room] each gets, in whole pixels of the game; the last one has what is left. */
    private fun shares(line: List<Box>, room: Int): List<Int> {
        val spare = room - line.sumOf { it.least }
        val wish = line.sumOf { it.need - it.least }
        val wide = line.map { box ->
            val more = if (spare <
                wish
            ) {
                spare * (box.need - box.least) / maxOf(1, wish)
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
    fun beside(vararg all: Box, gap: Int = Space.NEAR) = builder.beside(all.toList(), gap * unit)

    /** [value] at the right edge. It is never cut, and [name] has what is left. */
    fun ends(name: Box, value: Box) = builder.ends(name, value, Space.APART * unit)

    /** A picture with its words, which have the same middle. */
    fun pictured(picture: Box, words: Box) = builder.beside(listOf(picture, words), Space.APART * unit)

    /** What the page or a part of it is about, with a thin line below. */
    fun headline(title: String, value: String = "") =
        ruled(if (value.isEmpty()) row(title) else ends(row(title), row(value)))

    /** The same with a [button] at the right end; [words] have the rest of the line. */
    fun headline(words: Box, button: Box) = ruled(headed(words, button))

    /** [words] and a [button] at the right edge, with one middle. */
    fun headed(words: Box, button: Box): Box {
        val gap = Space.APART * unit
        val end = button.need + gap
        return Box(words.need + end) { room ->
            val left = words.lay(room - end).run { FinishedLayout(marks, room - end, height, low, rows) }
            builder.beside(listOf(Box(room - end) { left }, button), gap).lay(room)
        }
    }

    private fun ruled(words: Box) = Box(words.need) { room -> rows(words, rule()).lay(room) }

    /** A thin line from edge to edge. */
    private fun rule() = Box { room ->
        FinishedLayout(listOf(Mark(Bar(room, unit, 0, Theme.cardEdge, 0), 0, 0, room, unit)), room, unit)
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

    private companion object {
        const val LEAST_FIELD = 60
        const val LEAST_VIEW = 66
    }
}
