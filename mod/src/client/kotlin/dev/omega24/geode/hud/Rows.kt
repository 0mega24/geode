package dev.omega24.geode.hud

import dev.omega24.geode.game.TabList
import dev.omega24.geode.game.short
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.locale.Language
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.item.ItemStack

/** One line of a card: text at the left, a value at the right edge. Both have `§` colours. */
class Row(
    val left: String,
    val right: String = "",
    val height: Int = LINE,
    val icon: ItemStack? = null,
    /** How full the line below the text is; negative for no line. */
    val meter: Float = -1f,
) {
    companion object {
        const val LINE = 11
        val SPACE = Row("", height = 6)
        private val STATE = Regex("""^(.+?) (?:§.)*\[((?:§.)*)([A-Z ]+)(?:§.)*]$""")

        fun brief(value: String, numbers: Regex = NUMBER) = numbers.replace(value) { match ->
            val number = match.value.replace(",", "").toDouble()
            if (number < 10_000) "%.1fk".format(number / 1000) else short(number)
        }

        /** Also `1,234.5`, and one right behind a colour such as `§6`. */
        val EVERY = Regex("""(?<!§)(?:(?<=§.)|(?<![\d,.]))\d{1,3}(?:,\d{3})+(?:\.\d+)?(?![\d,kMB])""")
        private val NUMBER = Regex("""^((?:§.)*)\d+\) """)

        /** A line as Hypixel writes it: `Key: value`, or `Name [STATE]`. */
        fun of(line: String): Row {
            val text = line.trim().replace(NUMBER, "$1")
            STATE.find(text)?.let {
                val (name, color, state) = it.destructured
                return Row(name, color + state.lowercase())
            }
            val (key, value) = TabList.split(text)
            return Row("§f$key", value)
        }

        /** `3x Refined Mithril` in place of three lines that say the same. */
        fun merge(rows: List<Row>): List<Row> {
            val counted = counted(rows)
            return counted.groupBy { it.left to it.right }.map { (_, same) ->
                val first = same.first()
                if (same.size == 1) first else Row("§f${same.size}x ${first.left}", first.right, icon = first.icon)
            }
        }

        /** `Shard Traps 5/5` when `Trap 1` to `Trap 5` below it are all green. The others keep a line for each state. */
        private fun counted(rows: List<Row>): List<Row> {
            val head = rows.firstOrNull() ?: return rows
            val all = rows.drop(1)
            if (all.size < 2 || head.right.replace(CODES, "").isNotBlank()) return rows
            if (all.map { it.left.replace(LAST, "") }.distinct().size > 1 ||
                all.any { !LAST.containsMatchIn(it.left) }
            ) {
                return rows
            }
            val (done, open) = all.partition { it.right.startsWith("§a") }
            return listOf(Row(head.left, "§${if (open.isEmpty()) 'a' else 'f'}${done.size}/${all.size}")) +
                open.map { Row(it.left.replace(LAST, ""), it.right) }
        }

        private val CODES = Regex("§.")
        private val LAST = Regex(""" \d+$""")
    }
}

/** The forms of a list that has not enough room. A section is what stands between two [Row.SPACE]. */
object Sections {
    fun of(rows: List<Row>): List<List<Row>> {
        val all = mutableListOf(mutableListOf<Row>())
        for (row in rows) if (row === Row.SPACE) all += mutableListOf<Row>() else all.last() += row
        return all.filter { it.isNotEmpty() }
    }

    /**
     * `Forest Whispers 101.4k` of the tab list says the same as `Whispers 101.4k (+24)` of the sidebar, which comes first.
     * Only the names are compared: the tab list is some seconds behind.
     */
    fun once(groups: List<List<Row>>): List<List<Row>> {
        val names = mutableListOf<String>()
        return groups.filter { group ->
            val counts = group
                .filter { COUNT.containsMatchIn(it.right) }
                .map { it.left.replace(CODES, "").trim() }
                .filter(String::isNotEmpty)
            val isAgain = group.size == 1 &&
                counts.any { name -> names.any { " $name".endsWith(" $it") || " $it".endsWith(" $name") } }
            names += counts
            !isAgain
        }
    }

    /** How often [short] makes it shorter. */
    fun forms(rows: List<Row>, way: String?): Int {
        val gaps = if (Row.SPACE in rows) 1 else 0
        return if (way == Way.FOLDED.word) gaps + order(of(rows)).size else gaps
    }

    /**
     * With [form] one more section shows only its head each time: from the last one up, what goes on or runs out later
     * than the others, and never the first, which says where you are. The room between them goes last.
     */
    fun short(rows: List<Row>, form: Int, way: String?): List<Row> {
        if (form == 0) return rows
        val all = of(rows)
        val folded = if (way == Way.FOLDED.word) order(all).take(form).toSet() else emptySet()
        val new = all.mapIndexed { i, one -> if (i in folded) listOf(head(one)) else one }
        return if (form == forms(rows, way)) new.flatten() else new.flatMap { listOf(Row.SPACE) + it }.drop(1)
    }

    private fun head(section: List<Row>): Row {
        val head = section.first()
        return if (head.right.isNotEmpty()) head else Row(head.left, "§8${section.size - 1} lines")
    }

    private fun order(all: List<List<Row>>) =
        all.indices
            .drop(1)
            .filter { all[it].size > 1 }
            .sortedWith(compareBy({ isBusy(all[it]) }, { -it }))

    /** Something of it is on its way: a bar, `12/1000` or a time that runs. */
    private fun isBusy(section: List<Row>) =
        section.any { it.meter > 0 || GOING.containsMatchIn("${it.left} ${it.right}".replace(CODES, "")) }

    private val CODES = Regex("§.")

    // `Cliffside Veins Mithril 40%` is a commission and says nothing of your mithril.
    private val COUNT = Regex("""^(?:§.)*\d[^%]*$""")
    private val GOING = Regex("""\d+[ms]\b|[1-9][\d,.k]*/\d""")
}

/** Lines that are measured once, so that nothing can run out of its [width] or over its neighbour. */
class Rows(private val rows: List<Row>, val width: Int, private val look: Look? = null) {
    private class Line(
        val row: Row,
        val left: FormattedCharSequence,
        val right: FormattedCharSequence,
        val rightX: Int,
    ) {
        val picture = ItemPicture()
    }

    private val font: Font = Minecraft.getInstance().font
    val height = rows.sumOf { it.height }

    private val lines =
        rows.map { row ->
            val left = Theme.paint(row.left)
            val room = width - icon(row)
            // The value matters most, but a name keeps at least its half. Only a number is never cut.
            val values = briefer(look?.numbers(row.right) ?: row.right)
            val value = values.firstOrNull { font.width(left) + APART + font.width(Theme.paint(it)) <= room }
            val least = if (values.size > 1) 0 else minOf(font.width(left) + APART, room / 2)
            val right = font.short(Theme.paint(value ?: values.last()), room - least)
            val rightWidth = font.width(right)
            Line(
                row,
                font.short(left, if (rightWidth == 0) room else room - rightWidth - APART),
                right,
                width - rightWidth,
            )
        }

    private var short: Pair<Int, Rows>? = null

    /** Only the first lines and how many more there are, when all do not fit in [room]. */
    fun within(room: Int): Rows {
        if (height <= room) return this
        short?.takeIf { it.first == room }?.let { return it.second }
        var left = room - Row.LINE
        val shown = rows
            .takeWhile {
                left -= it.height
                left >= 0
            }.dropLastWhile { it === Row.SPACE }
        val hidden = rows.drop(shown.size).count { it !== Row.SPACE }
        return Rows(shown + Row("§8$hidden more"), width, look).also { short = room to it }
    }

    fun draw(canvas: Canvas, x: Int, top: Int) {
        var y = top
        for (line in lines) {
            val row = line.row
            row.icon?.let { canvas.at(x.toFloat(), y.toFloat(), 0.5f) { line.picture.draw(canvas.graphics, it, 0, 0) } }
            canvas.text(line.left, x + icon(row), y)
            canvas.text(line.right, x + line.rightX, y)
            if (row.meter >= 0) canvas.meter(x, y + 10, width, row.meter, Theme.pink)
            y += row.height
        }
    }

    companion object {
        /** All cards of a column have lines of this length, so their edges stand in one line. */
        const val CARD = 144

        /** Three lines and the edges of a card: less says nothing. */
        const val LEAST = 3 * Row.LINE + 9
        private const val APART = 5

        /**
         * The same value with less each time: the number short, then without the words behind it and what is in brackets there.
         * `3 of 5` stays, since `3` alone would be wrong.
         */
        fun briefer(value: String): List<String> {
            if (!NUMBER.containsMatchIn(value) && !WORDS.containsMatchIn(value)) return listOf(value)
            val brief = brief(value)
            return listOf(value, brief, value.replace(WORDS, ""), brief.replace(WORDS, ""))
        }

        fun brief(value: String, numbers: Regex = NUMBER) = numbers.replace(value) { match ->
            val number = match.value.replace(",", "").toDouble()
            if (number < 10_000) "%.1fk".format(number / 1000) else short(number)
        }

        /** Also `1,234.5`, and one right behind a colour such as `§6`. */
        val EVERY = Regex("""(?<!§)(?:(?<=§.)|(?<![\d,.]))\d{1,3}(?:,\d{3})+(?:\.\d+)?(?![\d,kMB])""")
        private val NUMBER = Regex("""(?<![\d,.])\d{1,3}(?:,\d{3})+(?![\d,.kMB])""")
        private val WORDS = Regex("""(?<=[\dkMB%])(?:§.)* (?:§.)*[A-Za-z](?:§.|[^\d§(])*(?:\(.*)?$""")

        private fun icon(row: Row) = if (row.icon == null) 0 else 11

        /** How wide the lines would like to be. */
        fun wish(rows: List<Row>): Int {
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
    protected abstract val lines: List<Row>

    final override val kind get() = PartKind.LIST
    override val hasCard get() = true
    override val comes get() = mapOf<Trait<*>, String>(Style.NUMBERS to "full")
    override val hasForms get() = true
    private val way get() = layout.way?.value
    override val forms: Int get() {
        read()
        return most
    }
    override val width get() = Rows.CARD + 2 * SIDE
    override val height: Int get() {
        read()
        return high + 2 * SIDE - 3
    }
    override val least get() = Rows.LEAST
    override val visible get() = lines.isNotEmpty()

    // Asked for more than once in a frame, and other lines come only now and then.
    private var of: List<Row>? = null
    private var ofForm = 0
    private var ofWay: String? = null
    private var ofLook: Look? = null
    private var short = emptyList<Row>()
    private var rows: Rows? = null
    private var most = 0
    private var high = 0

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
        high = short.sumOf { it.height }
    }

    override fun Canvas.draw() {
        read()
        val rows = (rows ?: Rows(short, Rows.CARD, look).also { rows = it }).within(room - 2 * SIDE + 3)
        if (card) tile(width, rows.height + 2 * SIDE - 3)
        rows.draw(this, SIDE, SIDE)
    }

    private companion object {
        const val SIDE = 6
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
