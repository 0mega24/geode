package dev.omega24.geode.hud

import dev.omega24.geode.core.plain
import dev.omega24.geode.core.readNumber
import dev.omega24.geode.game.TabList
import dev.omega24.geode.game.short
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.locale.Language
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.ItemStack
import java.util.Locale
import kotlin.math.roundToInt

/** One line of a card: text at the left, a value at the right edge. Both have `§` colours. */
class CardRow(
    val left: String,
    val right: String = "",
    val height: Int = LINE,
    val icon: ItemStack? = null,
    /** How full the line below the text is; negative for no line. */
    val meter: Float = -1f,
    /** A small picture behind the value. One row with it keeps the room free in all rows, so the values stay in line. */
    val mark: ItemStack? = null,
) {
    /** Where a row without a value stands: 0 is left, 1 is right. */
    var align = 0f

    /** What stands there in place of [left], for a name with more colors than a text of Hypixel can have. */
    var name: Component? = null

    /** What a click on it runs, such as `/hotm`; empty for nothing. */
    var command = ""

    /** What it says when you point at it. */
    var hint = emptyList<String>()

    /** The line as Hypixel wrote it when nobody here knows it. */
    var unknown = ""

    /** For how many lines it stands, such as 5 for `5 more`. */
    var stands = 1

    companion object {
        const val LINE = 11
        val SPACE = CardRow("", height = 6)
        private val STATE = Regex("""^(.+?) (?:§.)*\[((?:§.)*)([A-Z ]+)(?:§.)*]$""")
        private val NUMBER = Regex("""^((?:§.)*)\d+\) """)

        /** A line as Hypixel writes it: `Key: value`, or `Name [STATE]`. */
        fun of(line: String): CardRow {
            val text = line.trim().replace(NUMBER, "$1")
            STATE.find(text)?.let {
                val (name, color, state) = it.destructured
                return CardRow(name, color + state.lowercase())
            }
            val (key, value) = TabList.split(text)
            return CardRow("§f$key", value)
        }

        /** `3x Refined Mithril` in place of three lines that say the same. */
        fun merge(rows: List<CardRow>): List<CardRow> {
            val counted = counted(rows)
            return counted.groupBy { it.left to it.right }.map { (_, same) ->
                val first = same.first()
                if (same.size == 1) first else CardRow("§f${same.size}x ${first.left}", first.right, icon = first.icon)
            }
        }

        /** `Shard Traps 5/5` when `Trap 1` to `Trap 5` below it are all green. The others keep a line for each state. */
        private fun counted(rows: List<CardRow>): List<CardRow> {
            val head = rows.firstOrNull() ?: return rows
            val all = rows.drop(1)
            if (all.size < 2 || head.right.plain.isNotBlank()) return rows
            if (all.map { it.left.replace(LAST, "") }.distinct().size > 1 ||
                all.any { !LAST.containsMatchIn(it.left) }
            ) {
                return rows
            }
            val (done, open) = all.partition { it.right.startsWith("§a") }
            return listOf(CardRow(head.left, "§${if (open.isEmpty()) 'a' else 'f'}${done.size}/${all.size}")) +
                open.map { CardRow(it.left.replace(LAST, ""), it.right) }
        }

        private val LAST = Regex(""" \d+$""")
    }
}

/** The forms of a list that has not enough room. A section is what stands between two [CardRow.SPACE]. */
object Sections {
    fun of(rows: List<CardRow>): List<List<CardRow>> {
        val all = mutableListOf(mutableListOf<CardRow>())
        for (row in rows) if (row === CardRow.SPACE) all += mutableListOf<CardRow>() else all.last() += row
        return all.filter { it.isNotEmpty() }
    }

    /**
     * `Forest Whispers 101.4k` of the tab list says the same as `Whispers 101.4k (+24)` of the sidebar, which comes first.
     * Only the names are compared: the tab list is some seconds behind.
     */
    fun once(groups: List<List<CardRow>>): List<List<CardRow>> {
        val names = mutableListOf<String>()
        return groups.filter { group ->
            val counts = group
                .filter { COUNT.containsMatchIn(it.right) }
                .map { it.left.plain.trim() }
                .filter(String::isNotEmpty)
            val isAgain = group.size == 1 &&
                counts.any { name -> names.any { " $name".endsWith(" $it") || " $it".endsWith(" $name") } }
            names += counts
            !isAgain
        }
    }

    /** How often [short] makes it shorter. */
    fun forms(rows: List<CardRow>, way: String?): Int {
        val gaps = if (CardRow.SPACE in rows) 1 else 0
        return if (way == ShrinkStep.FOLDED.word) gaps + order(of(rows)).size else gaps
    }

    /**
     * With [form] one more section shows only its head each time: from the last one up, what goes on or runs out later
     * than the others, and never the first, which says where you are. The room between them goes last.
     */
    fun short(rows: List<CardRow>, form: Int, way: String?): List<CardRow> {
        if (form == 0) return rows
        val all = of(rows)
        val folded = if (way == ShrinkStep.FOLDED.word) order(all).take(form).toSet() else emptySet()
        val new = all.mapIndexed { i, one -> if (i in folded) listOf(head(one)) else one }
        return if (form == forms(rows, way)) new.flatten() else new.flatMap { listOf(CardRow.SPACE) + it }.drop(1)
    }

    private fun head(section: List<CardRow>): CardRow {
        val head = section.first()
        return if (head.right.isNotEmpty()) head else CardRow(head.left, "§8${section.size - 1} lines")
    }

    private fun order(all: List<List<CardRow>>) =
        all.indices
            .drop(1)
            .filter { all[it].size > 1 }
            .sortedWith(compareBy({ isBusy(all[it]) }, { -it }))

    /** Something of it is on its way: a bar, `12/1000` or a time that runs. */
    private fun isBusy(section: List<CardRow>) =
        section.any { it.meter > 0 || GOING.containsMatchIn("${it.left} ${it.right}".plain) }

    // `Cliffside Veins Mithril 40%` is a commission and says nothing of your mithril.
    private val COUNT = Regex("""^(?:§.)*\d[^%]*$""")
    private val GOING = Regex("""\d+[ms]\b|[1-9][\d,.k]*/\d""")
}

/**
 * Lines that are measured once, so that nothing can run out of its [width] or over its neighbour. A module may make one
 * without rows at the start of the game, when there is no font yet.
 */
class CardRows(private val rows: List<CardRow>, val width: Int, private val look: PartStyle? = null) {
    private class MeasuredLine(
        val row: CardRow,
        val left: FormattedCharSequence,
        val right: FormattedCharSequence,
        val pictureX: Int,
        val leftX: Int,
        val rightX: Int,
    ) {
        val picture = ItemPicture()
        val mark = ItemPicture()
    }

    private val font: Font get() = Minecraft.getInstance().font
    val height = rows.sumOf { high(it, look) }

    private val end = width - if (rows.any { it.mark != null }) ICON else 0

    private val lines = alike(rows.map(::step), rows).zip(rows) { step, row ->
        val left = name(row)
        val room = end - icon(row)
        // The value matters most, but a name keeps at least its half. Only a number is never cut.
        val values = values(row)
        val least = if (values.size > 1) 0 else minOf(font.width(left) + APART, room / 2)
        val right = font.short(paint(values.getOrElse(step) { values.last() }), room - least)
        val rightWidth = font.width(right)
        val name = font.short(left, if (rightWidth == 0) room else room - rightWidth - APART)
        val pictureX = ((room - font.width(name)) * row.align).toInt()
        val start = icon(row) + pictureX
        when (look?.values.takeIf { rightWidth > 0 && row.left.isNotEmpty() }) {
            Style.BEFORE -> MeasuredLine(row, name, right, pictureX, start + rightWidth + SPACE, start)
            Style.BESIDE -> MeasuredLine(row, name, right, pictureX, start, start + font.width(name) + SPACE)
            else -> MeasuredLine(row, name, right, pictureX, start, end - rightWidth)
        }
    }

    private fun paint(text: String) = Theme.paint(text, look?.ink ?: Theme.text)

    private fun name(row: CardRow) = row.name ?: paint(row.left)

    private fun values(row: CardRow) = briefer(look?.numbers(row.right) ?: row.right)

    /** Which of the [values] is the first with room behind the name. */
    private fun step(row: CardRow): Int {
        val room = end - icon(row) - font.width(name(row)) - APART
        val values = values(row)
        return values.indexOfFirst { font.width(paint(it)) <= room }.takeIf { it >= 0 } ?: values.lastIndex
    }

    private var short: Pair<Int, CardRows>? = null

    /** Only the first lines and how many more there are, when all do not fit in [room]. */
    fun within(room: Int): CardRows {
        if (height <= room) return this
        short?.takeIf { it.first == room }?.let { return it.second }
        var left = room - high(LAST, look)
        val shown = rows
            .takeWhile {
                left -= high(it, look)
                left >= 0
            }.dropLastWhile { it === CardRow.SPACE }
        val hidden = rows.drop(shown.size).filter { it !== CardRow.SPACE }.sumOf { it.stands }
        return CardRows(shown + CardRow("§8$hidden more"), width, look).also { short = room to it }
    }

    /** The one at [y] from the top; null for a gap and beside the rows. */
    fun rowAt(y: Int): CardRow? {
        var end = 0
        return rows
            .takeIf { y >= 0 }
            ?.firstOrNull { row ->
                end += high(row, look)
                y < end
            }?.takeIf { it !== CardRow.SPACE }
    }

    fun draw(canvas: Canvas, x: Int, top: Int) {
        var y = top
        for (line in lines) {
            val row = line.row
            val high = high(row, look)
            val next = y + high
            y += (high - row.height) / 2
            row.icon?.let {
                canvas.at((x + line.pictureX).toFloat(), y.toFloat(), 0.5f) {
                    line.picture.draw(canvas.graphics, it, 0, 0)
                }
            }
            canvas.text(line.left, x + line.leftX, y)
            canvas.text(line.right, x + line.rightX, y)
            row.mark?.let { canvas.at(x + end + 3f, y.toFloat(), 0.5f) { line.mark.draw(canvas.graphics, it, 0, 0) } }
            if (row.meter >= 0) canvas.meter(x, y + 10, width, row.meter, Theme.pink)
            y = next
        }
    }

    companion object {
        /** All cards of a column have lines of this length, so their edges stand in one line. */
        const val CARD = 144

        /** Three lines and the edges of a card: less says nothing. */
        const val LEAST = 3 * CardRow.LINE + 9
        private const val APART = 5
        private val LAST = CardRow("")

        /** With more or less room between the lines than usual when you want that. */
        internal fun high(row: CardRow, look: PartStyle?) =
            if (look == null) row.height else (row.height * look.tall).roundToInt()
        private const val ICON = 11

        /** Between a name and the value right beside it. */
        private const val SPACE = 4

        /**
         * The same value with less each time: the number short, then without the words behind it and what is in brackets there.
         * `3 of 5` stays, since `3` alone would be wrong.
         */
        fun briefer(value: String): List<String> {
            if (!NUMBER.containsMatchIn(value) && !WORDS.containsMatchIn(value)) return listOf(value)
            val brief = brief(value)
            return listOf(value, brief, value.replace(WORDS, ""), brief.replace(WORDS, ""))
        }

        /**
         * Rows of one block write their numbers the same way: when one of [steps] has it short, all have. Every second
         * step of [briefer] is short.
         */
        fun alike(steps: List<Int>, rows: List<CardRow>): List<Int> {
            val new = steps.toMutableList()
            var from = 0
            for (i in 0..rows.size) {
                if (i < rows.size && rows[i] !== CardRow.SPACE) continue
                val numbers = (from until i).filter { NUMBER.containsMatchIn(rows[it].right) }
                if (numbers.any { steps[it] % 2 == 1 }) numbers.forEach { new[it] = steps[it] or 1 }
                from = i + 1
            }
            return new
        }

        fun brief(value: String, numbers: Regex = NUMBER) = numbers.replace(value) { match ->
            val number = readNumber(match.value) ?: return@replace match.value
            when (number) {
                in 0.0..<10_000.0 -> "%.1fk".format(Locale.ROOT, number / 1000)
                in 999_500.0..<9_995_000.0 -> "%.2f".format(Locale.ROOT, number / 1e6).trimEnd('0').trimEnd('.') + "M"
                else -> short(number)
            }
        }

        /** Also `1,234.5`, and one right behind a colour such as `§6`. */
        val EVERY = Regex("""(?<!§)(?:(?<=§.)|(?<![\d,.]))\d{1,3}(?:,\d{3})+(?:\.\d+)?(?![\d,kMB])""")
        private val NUMBER = Regex("""(?<![\d,.])\d{1,3}(?:,\d{3})+(?![\d,.kMB])""")
        private val WORDS = Regex("""(?<=[\dkMB%])(?:§.)* (?:§.)*[A-Za-z](?:§.|[^\d§(])*(?:\(.*)?$""")

        private fun icon(row: CardRow) = if (row.icon == null) 0 else ICON

        /** How wide the lines would like to be. */
        fun wish(rows: List<CardRow>): Int {
            val font = Minecraft.getInstance().font
            return rows.maxOfOrNull {
                val right = font.width(Theme.paint(it.right))
                icon(it) + font.width(Theme.paint(it.left)) + if (right == 0) 0 else right + APART
            } ?: 0
        }
    }
}

/** A card with a list. It draws the form that it has room for. */
abstract class ListPart(name: String, home: Zone, order: Int) : HudPart(name, home, order) {
    /** All that it would like to say; empty for no card. */
    protected abstract val lines: List<CardRow>

    final override val kind get() = PartKind.LIST
    override val hasCard get() = true
    override val comes get() = COMES
    override val hasForms get() = true
    private val way get() = layout.way?.value
    override val forms: Int get() {
        read()
        return most
    }
    override val width get() = wide(CardRows.CARD) + 2 * SIDE
    override val height: Int get() {
        read()
        return high + 2 * SIDE - 3
    }
    override val least get() = CardRows.LEAST
    override val visible get() = lines.isNotEmpty()

    // Asked for more than once in a frame, and other lines come only now and then.
    private var of: List<CardRow>? = null
    private var ofForm = 0
    private var ofWay: String? = null
    private var ofLook: PartStyle? = null
    private var short = emptyList<CardRow>()
    private var rows: CardRows? = null
    private var most = 0
    private var high = 0
    private var drawn: CardRows? = null

    /** [down] is how far down in the card, from 0 to 1. */
    fun rowAt(down: Float) = drawn?.let { it.rowAt((down * (it.height + 2 * SIDE - 3)).toInt() - SIDE) }

    private fun read() {
        val lines = lines
        if (of !== lines || ofWay != way) most = Sections.forms(lines, way)
        if (of === lines && ofForm == form && ofWay == way && ofLook === look) return
        of = lines
        ofForm = form
        ofWay = way
        ofLook = look
        rows = null
        short = Sections.short(lines, form, way)
        high = short.sumOf { CardRows.high(it, look) }
    }

    override fun Canvas.draw() {
        read()
        val rows = (rows ?: CardRows(short, wide(CardRows.CARD), look).also { rows = it }).within(room - 2 * SIDE + 3)
        if (card) tile(width, rows.height + 2 * SIDE - 3)
        rows.draw(this, SIDE, SIDE)
        drawn = rows
    }

    private companion object {
        const val SIDE = 6
        val COMES = mapOf<Trait<*>, String>(
            Style.NUMBERS to "full",
            Style.VALUES to "at the edge",
            Style.WIDE to "100",
            Style.TALL to "100",
        )
    }
}

private const val CUT = ".."

/** What fits in [room], with a mark when that is not all of it. */
fun Font.short(text: String, room: Int) =
    if (width(text) <= room) text else plainSubstrByWidth(text, (room - width(CUT)).coerceAtLeast(0)) + CUT

fun Font.short(text: Component, room: Int): FormattedCharSequence {
    if (width(text) <= room) return text.visualOrderText
    val cut = substrByWidth(text, (room - width(CUT)).coerceAtLeast(0))
    return Language.getInstance().getVisualOrder(FormattedText.composite(cut, FormattedText.of(CUT)))
}
