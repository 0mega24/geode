package dev.omega24.geode.ui.kit

import dev.omega24.geode.game.Rarity
import dev.omega24.geode.game.State
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.ItemPicture
import dev.omega24.geode.hud.Parts
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.cell
import dev.omega24.geode.hud.frame
import dev.omega24.geode.hud.key
import dev.omega24.geode.hud.light
import dev.omega24.geode.hud.row
import net.minecraft.client.StringSplitter
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.util.ARGB
import net.minecraft.world.item.ItemStack
import kotlin.math.roundToInt

/** Says more about a thing at the mouse, which is at [x] and [y]. */
fun interface Tip {
    fun show(graphics: GuiGraphicsExtractor, x: Int, y: Int)
}

/** What the mouse can do with a piece: all of it is lit under the mouse, and all of it takes the [click]. */
abstract class Touch(val tip: Tip?, val click: (() -> Unit)?) : Drawing {
    /** Only the page knows where the mouse is, and says so before it draws. */
    var isLit = false
}

/** A button that is a picture. [title] is what the mouse is told. */
class Press(val stack: ItemStack, val title: String, val isChosen: Boolean = false, val click: () -> Unit)

/**
 * The pieces of a page. A page only says what stands where: how large a piece is, its colours, the gaps and what the
 * mouse does stand here. [unit] is how many pixels of the screen one of the game has, and [small] those of small text.
 */
class Pieces(private val font: StringSplitter, private val unit: Int, private val small: Int) {
    private val kit = Kit(font)

    /** One thing on the mouse. */
    private inner class Frame(
        private val width: Int,
        private val height: Int,
        tip: Tip?,
        click: (() -> Unit)?,
        private val art: Canvas.(width: Int, height: Int, isLit: Boolean) -> Unit,
    ) : Touch(tip, click) {
        override fun draw(canvas: Canvas) = canvas.art(width / unit, height / unit, isLit)

        val mark get() = Mark(this, 0, 0, width, height, unit.toFloat())
    }

    /** As much text as you like, in rows; [isSmall] for what you read second. */
    fun text(coded: String, isSmall: Boolean = false) =
        kit.text(Ink(Theme.paint(coded)), if (isSmall) small else unit)

    /** One row, which ends with two dots where there is no room for all of it. */
    fun row(coded: String, isSmall: Boolean = false): Box {
        val size = if (isSmall) small else unit
        val ink = Ink(Theme.paint(coded))
        val need = kit.width(ink) * size
        return Box(need) { room -> kit.line(if (need <= room) ink else cut(ink, room / size), size).lay(room) }
    }

    private fun cut(ink: Ink, room: Int): Ink {
        val dots = FormattedText.of("..")
        val head = font.headByWidth(ink.text, (room - kit.width(dots)).coerceAtLeast(0), Style.EMPTY)
        return Ink(textOf(FormattedText.composite(head, dots).pieces()))
    }

    /** Below each other as rows of one group. */
    fun rows(vararg all: Box) = rows(all.toList())

    fun rows(all: List<Box>) = kit.groups(all, Space.NEAR * unit)

    /** Below each other as things that have nothing to do with each other. */
    fun groups(vararg all: Box) = kit.groups(all.toList(), Space.APART * unit)

    /** Beside each other, all with the same middle. */
    fun beside(vararg all: Box) = Space.NEAR.times(unit).let { gap ->
        Box(all.sumOf { it.need + gap } - gap) { room ->
            val laid = all.map { it.lay(room) }
            val low = laid.maxOf { it.low }
            val starts = laid.runningFold(0) { x, one -> x + one.width + gap }
            val marks = laid.zip(starts).flatMap { (one, x) -> one.moved(x, (low - one.low) / 2).marks }
            Laid(marks, starts.last() - gap, laid.maxOf { it.height }, low)
        }
    }

    /** [value] at the right edge. It is never cut, and [name] has what is left. */
    fun ends(name: Box, value: Box) = Box(name.need + Space.APART * unit + value.need) { room ->
        val right = value.lay(room)
        val left = name.lay(room - right.width - Space.APART * unit)
        val low = maxOf(left.low, right.low)
        val marks = left.moved(0, low - left.low).marks + right.moved(room - right.width, low - right.low).marks
        Laid(marks, room, maxOf(left.height, right.height), low)
    }

    /** What the page or a part of it is about, with a thin line below. */
    fun headline(title: String, value: String = ""): Box {
        val words = if (value.isEmpty()) row(title) else ends(row(title), row(value))
        return Box(words.need) { room -> kit.groups(listOf(words, rule()), Space.NEAR * unit).lay(room) }
    }

    /** A thin line from edge to edge. */
    private fun rule() = Box { room ->
        Laid(listOf(Mark(Bar(room, unit, 0, Theme.cardEdge, 0), 0, 0, room, unit)), room, unit)
    }

    /** How far something is, always with its number beside it. */
    fun bar(share: Float, number: String, color: Int = Theme.accent): Box {
        val words = row(number, isSmall = true)
        val gap = Space.APART * unit
        val high = THICK * unit
        return Box(LEAST_BAR * unit + gap + words.need) { room ->
            val right = words.lay(room)
            val wide = room - right.width - gap
            val track = Bar(wide, high, (wide * share.coerceIn(0f, 1f)).roundToInt(), Theme.meter, color)
            val y = (right.low - high + 1) / 2
            val marks = right.moved(room - right.width, 0).marks + Mark(track, 0, y, wide, high)
            Laid(marks, room, right.height, right.low)
        }
    }

    /** A thing in its slot. The frame has the colour of its [state], else that of its [rarity]; pinned has a dot. */
    fun slot(
        stack: ItemStack,
        state: State? = null,
        rarity: Rarity? = null,
        isPinned: Boolean = false,
        tip: Tip? = tip(stack),
        click: (() -> Unit)? = null,
    ): Box {
        val picture = ItemPicture()
        val count = if (stack.count > 1) "${stack.count}" else ""
        val edge = Parts.color(state.takeIf { it != State.NEW }) ?: rarity?.let { ARGB.opaque(it.color) }
        val art: Canvas.(Int, Int, Boolean) -> Unit = { side, _, isLit ->
            cell(0, 0)
            if (edge != null) graphics.frame(0, 0, side, edge, Parts.BREATH)
            if (isLit) light(0, 0)
            picture.draw(graphics, stack, 0, 0)
            if (count.isNotEmpty()) textRight(count, side + 1, side - Kit.LOW)
            if (state == State.LOCKED) spot(0, 0, side, side, Theme.hide)
            if (state == State.NEW) fill(side - DOT, 0, DOT, DOT, Theme.aqua)
            if (isPinned) fill(0, 0, DOT, DOT, Theme.title)
        }
        val side = Picture.SIDE * unit
        val mark = Frame(side, side, tip.takeIf { !stack.isEmpty }, click, art).mark
        return Box(side) { Laid(listOf(mark), side, side) }
    }

    /** Slots in rows of [wide], as in a chest. */
    fun slots(all: List<Box>, wide: Int) = rows(all.chunked(wide).map { kit.row(it, Space.NEAR * unit) })

    /** Quiet until the mouse comes. The [isMain] one of a page is higher than the others. */
    fun button(words: String, isChosen: Boolean = false, isMain: Boolean = false, click: () -> Unit): Box {
        val height = (if (isMain) MAIN else BUTTON) * unit
        val text = Theme.paint(words)
        val need = kit.width(text) * unit + 2 * Space.EDGE * unit
        val art: Canvas.(Int, Int, Boolean) -> Unit = { width, high, isLit ->
            val isBright = isLit || isChosen
            key(width, high, isBright)
            val color = if (isBright) Theme.text else Theme.quiet
            text(text, (width - font.width(text) + 1) / 2, (high - Kit.LETTER) / 2, color)
        }
        return Box(need) { Laid(listOf(Frame(need, height, null, click, art).mark), need, height) }
    }

    /** One line of a list: a picture, a name, what there is to say at the right, and how far it is below that. */
    fun line(
        stack: ItemStack,
        name: String,
        value: String = "",
        share: Float? = null,
        state: State? = null,
        tip: Tip? = null,
        click: (() -> Unit)? = null,
    ): Box {
        val words = if (value.isEmpty()) row(name) else ends(row(name), row(value))
        val color = Parts.color(state) ?: Theme.accent
        val main = if (share == null) words else rows(words, thin(share, color))
        val inside = kit.beside(kit.picture(Picture.SIDE * unit) { stack }, main, Space.APART * unit)
        val (side, top) = Space.APART * unit to Space.NEAR * unit
        return Box(inside.need + 2 * side) { room ->
            val laid = inside.lay(room - 2 * side).moved(side, top)
            val height = (Picture.SIDE * unit) + 2 * top
            val frame = Frame(room, height, tip, click) { width, high, isLit ->
                row(width, high, isLit, state)
                if (state == State.LOCKED) spot(0, 0, width, high, Theme.shade)
            }
            Laid(listOf(frame.mark) + laid.marks, room, height)
        }
    }

    /** A bar in a line, which has its number above it. */
    private fun thin(share: Float, color: Int) = Box { room ->
        val high = THICK * unit
        val full = (room * share.coerceIn(0f, 1f)).roundToInt()
        Laid(listOf(Mark(Bar(room, high, full, Theme.meter, color), 0, 0, room, high)), room, high)
    }

    /** All about one thing, for the side of a page. */
    fun details(stack: ItemStack, title: String, lines: List<String>): Box {
        val head = kit.beside(kit.picture(Picture.SIDE * unit) { stack }, text(title), Space.APART * unit)
        return groups(head, kit.stack(lines.map { text(it, isSmall = true) }))
    }

    /** The ground of a page or of its side, unless you want menus without one. */
    fun card(inside: Box): Box {
        val edge = Space.EDGE * unit
        return Box(inside.need + 2 * edge) { room ->
            val laid = inside.lay(room - 2 * edge)
            ground(room, laid.low + 2 * edge, laid.moved(edge, edge).marks)
        }
    }

    internal fun ground(width: Int, height: Int, inside: List<Mark>): Laid {
        val tile = Drawing { it.tile(width / unit, height / unit, Parts.panel) }
        val ground = Mark(tile, 0, 0, width, height, unit.toFloat()).takeIf { Parts.hasCard }
        return Laid(listOfNotNull(ground) + inside, width, height)
    }

    /**
     * What gets you away from a page, at its left and outside of the card, so that the card has only content: [back],
     * the pages, and the [buttons] of the chest. A new column begins where [height] ends; the first is next to the card.
     */
    fun rail(back: Press?, pages: List<Press>, buttons: List<Press>, height: Int): Box {
        val side = RAIL * unit
        val groups = listOf(listOfNotNull(back), pages, buttons).filter { it.isNotEmpty() }
        val columns = mutableListOf(mutableListOf<Pair<Press, Int>>())
        var y = 0
        for (group in groups) {
            for (press in group) {
                if (y + side > height && columns.last().isNotEmpty()) {
                    columns += mutableListOf<Pair<Press, Int>>()
                    y = 0
                }
                columns.last() += press to y
                y += side + Space.NEAR * unit
            }
            y += (Space.APART - Space.NEAR) * unit
        }
        val step = side + Space.NEAR * unit
        val marks = columns.asReversed().flatMapIndexed { i, column ->
            column.flatMap { (press, top) -> press(press).moved(i * step, top).marks }
        }
        val wide = columns.size * step - Space.NEAR * unit
        return Box(wide) { Laid(marks, wide, columns.maxOf { it.lastOrNull()?.second ?: 0 } + side) }
    }

    private fun press(press: Press): Laid {
        val picture = ItemPicture()
        val title = Component.literal(press.title)
        val tip = Tip { graphics, x, y -> graphics.setTooltipForNextFrame(game.font, title, x, y) }
        val side = RAIL * unit
        val frame = Frame(side, side, tip, press.click) { width, height, isLit ->
            key(width, height, isLit || press.isChosen)
            picture.draw(graphics, press.stack, (width - Picture.SIDE) / 2, (height - Picture.SIDE) / 2)
        }
        return Laid(listOf(frame.mark), side, side)
    }

    companion object {
        private val game get() = net.minecraft.client.Minecraft
            .getInstance()
        private const val THICK = 2
        private const val LEAST_BAR = 40
        private const val DOT = 3
        private const val BUTTON = 16
        private const val MAIN = 20

        /** A picture with one pixel around it. */
        private const val RAIL = Picture.SIDE + 2

        /** As the game says it of an item. */
        fun tip(stack: ItemStack) = Tip { graphics, x, y -> graphics.setTooltipForNextFrame(game.font, stack, x, y) }
    }
}
