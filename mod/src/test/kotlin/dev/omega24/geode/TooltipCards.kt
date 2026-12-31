package dev.omega24.geode

import dev.omega24.geode.core.plain
import dev.omega24.geode.data.Catalog
import dev.omega24.geode.module.tooltips.Block
import dev.omega24.geode.module.tooltips.Divider
import dev.omega24.geode.module.tooltips.Enchants
import dev.omega24.geode.module.tooltips.Frame
import dev.omega24.geode.module.tooltips.Item
import dev.omega24.geode.module.tooltips.Layout
import dev.omega24.geode.module.tooltips.Line
import dev.omega24.geode.module.tooltips.Options
import dev.omega24.geode.module.tooltips.Screen
import dev.omega24.geode.module.tooltips.Section
import dev.omega24.geode.module.tooltips.Signs
import dev.omega24.geode.module.tooltips.Slot
import dev.omega24.geode.module.tooltips.Thing
import dev.omega24.geode.module.tooltips.Writer
import dev.omega24.geode.module.tooltips.button
import dev.omega24.geode.ui.components.Ink
import dev.omega24.geode.ui.components.LayoutBuilder
import dev.omega24.geode.ui.components.Mark
import net.minecraft.util.FormattedCharSequence

/** A window with the widths of a card that you picked in it. */
class Window(val scale: Int, val width: Int, height: Int, val least: Int, val most: Int) {
    val screen = Screen(scale, width, height - STRIP)

    /** How high a card can be. */
    val highest = (height - STRIP - 2 * Layout.EDGE) * scale * 75 / 100

    override fun toString() = "scale $scale, $least to $most wide"

    companion object {
        /** What the strip at the edge takes. */
        private const val STRIP = 18
        val ALL = listOf(Window(3, 640, 352, 100, 200), Window(6, 430, 240, 100, 200), Window(6, 430, 240, 80, 120))

        /** As narrow as the settings allow, in a large window and in a small one. */
        val NARROW = listOf(Window(6, 640, 352, 80, 100), Window(2, 427, 240, 80, 100), Window(3, 640, 352, 80, 120))
    }
}

/** The ways to look at an item. */
enum class Keys {
    NONE,

    /** No key, and the stats with their names and brackets. */
    LIST,
    ALT,
    SHIFT,
    BOTH,

    /** No key, for leather: the game itself says that it is dyed. */
    DYED,
    BUTTON,
    ;

    val isWhole get() = this == ALT || this == BOTH
    val hasShift get() = this == SHIFT || this == BOTH
}

/** The words without colours, spaces and our signs, to look for one text in another. */
fun squeeze(line: String) = line.plain.filterNot { it.isWhitespace() || Signs.isOurs(it) }

/** A card that is laid out, with [lines] on it. [advice] is what Shift adds. */
class Seen(
    val item: Item,
    val keys: Keys,
    val window: Window,
    val options: Options,
    val lines: List<Line>,
    val layout: Layout,
    val advice: List<Block> = emptyList(),
) {
    val words = lines.filterIsInstance<Line.Words>()
    val marks = layout.marks
    val inks = marks.filter { it.what is Ink }
    val divider = marks.find { it.what is Divider }
    val head = lines[0] as Line.Head

    /** The rows of the name. */
    val names = inks.take(inks.indices.first { squeeze(said(inks.take(it + 1))) == squeeze(head.name) } + 1)
    val stars = if (head.stars.isEmpty()) null else inks[names.size]

    /** The boxes of gems and boosters, and those of what is installed. */
    val gems: List<Mark>
    val parts: List<Mark>

    init {
        val isPart = lines.flatMap { line ->
            when (line) {
                is Line.Gems -> line.slots.map { false }
                is Line.Words -> listOfNotNull(line.part?.takeIf { options.hasPartItems }?.let { true })
                else -> emptyList()
            }
        }
        val slots = marks.filter { it.what is Slot }
        gems = slots.filterIndexed { i, _ -> isPart.getOrNull(i) != true }
        parts = slots - gems.toSet()
    }

    /** What stands in each row. */
    val rows = layout.rows.indices.map { mutableListOf<Mark>() }.also { rows ->
        for (mark in marks) rows[layout.rows.indexOfLast { it.top <= mark.y }] += mark
    }

    /** The texts and numbers that belong to the right edge. */
    private val right = words.map { squeeze(it.right) }.filter { it.isNotEmpty() } +
        lines.filterIsInstance<Line.Numbers>().flatMap { it.cells }.map { squeeze(it.number) }

    fun isRight(mark: Mark) = mark.what is Ink && mark.x > 0 && squeeze(text(mark)) in right

    override fun toString() = "$keys at $window"

    companion object {
        fun text(mark: Mark) = (mark.what as Ink).text.string

        fun said(marks: List<Mark>) = marks.filter { it.what is Ink }.joinToString("") { text(it) }

        /** Where what you see of it ends: letters have a pixel below their line. */
        fun low(mark: Mark) = if (mark.what is Ink) mark.y + LayoutBuilder.LOW * mark.scale.toInt() else mark.bottom
    }
}

/** Makes the cards that the tests look at. */
class TooltipCards(catalog: Catalog?) {
    val enchants = Enchants.load().apply { catalog?.let { learn(it.items.values) } }
    private val writer = Writer(enchants) { catalog }

    fun see(
        item: Item,
        keys: Keys,
        window: Window,
        options: Options = Options(),
        others: List<FormattedCharSequence> = emptyList(),
    ): Seen {
        if (keys == Keys.LIST) options.stats = Options.LIST
        options.narrowest = window.least
        options.widest = window.most
        if (keys == Keys.BUTTON) {
            val lines = button(item.lines)
            return Seen(item, keys, window, options, lines, layout(lines, Frame(options, window.screen), others))
        }
        val dyed = Item(item.lines.take(1) + DYED + item.lines.drop(1), item.data)
        val color = Block(Section.METER, listOf("§7$COLOR")).takeIf { keys == Keys.DYED }
        val advice = if (keys.hasShift) writer.advice(item, options) else emptyList()
        val written = writer.write(
            if (keys == Keys.DYED) dyed else item,
            options,
            advice + listOfNotNull(color),
            isAdvice = keys.hasShift,
        )
        val lines = if (keys.isWhole) written.whole else written.short
        val frame = Frame(options, window.screen, written.rarity, written.chroma, THING, item.data) { THING }
        return Seen(item, keys, window, options, lines, layout(lines, frame, others), advice)
    }

    /** Shift only where it has something to say. */
    fun all(item: Item): List<Seen> {
        val hasAdvice = writer.advice(item, Options()).isNotEmpty()
        val keys = Keys.entries.filter { it != Keys.BUTTON && (hasAdvice || !it.hasShift) }
        return Window.ALL.flatMap { window -> keys.map { see(item, it, window) } }
    }

    private fun layout(lines: List<Line>, frame: Frame, others: List<FormattedCharSequence>) =
        Layout(lines, null, frame, TooltipItems.font, others)

    companion object {
        /** What the game writes on leather, and our line for it. */
        val DYED = listOf("Dyed", "Color: #C83200")
        const val COLOR = "Colour #C83200"

        /** Also where the data has no such item: with a picture there is more that can meet. */
        private val THING = Thing { null }
    }
}
