package dev.omega24.geode.hud

import dev.omega24.geode.game.TabList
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
        fun merge(rows: List<Row>) = rows.groupBy { it.left to it.right }.map { (_, same) ->
            val first = same.first()
            if (same.size == 1) first else Row("§f${same.size}x ${first.left}", first.right, icon = first.icon)
        }
    }
}

/** Lines that are measured once, so that nothing can run out of its [width] or over its neighbour. */
class Rows(private val rows: List<Row>, val width: Int) {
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
            // The value matters most, but a name keeps at least its half.
            val right = fit(Theme.paint(row.right), room - minOf(font.width(left) + APART, room / 2))
            val rightWidth = font.width(right)
            Line(
                row,
                fit(left, if (rightWidth == 0) room else room - rightWidth - APART),
                right,
                width - rightWidth,
            )
        }

    private fun fit(text: Component, room: Int): FormattedCharSequence {
        if (font.width(text) <= room) return text.visualOrderText
        val cut = font.substrByWidth(text, (room - font.width(CUT)).coerceAtLeast(0))
        return Language.getInstance().getVisualOrder(FormattedText.composite(cut, FormattedText.of(CUT)))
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
        return Rows(shown + Row("§8$hidden more"), width).also { short = room to it }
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

private const val CUT = ".."

/** What fits in [room], with a mark when that is not all of it. */
fun Font.short(text: String, room: Int) =
    if (width(text) <= room) text else plainSubstrByWidth(text, (room - width(CUT)).coerceAtLeast(0)) + CUT
