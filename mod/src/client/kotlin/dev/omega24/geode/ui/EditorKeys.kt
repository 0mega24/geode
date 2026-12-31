package dev.omega24.geode.ui

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.HudPositions
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import net.minecraft.client.gui.navigation.ScreenRectangle

/** What the Move HUD screen helps you with, each with a key; it stays so until you close the game. */
object EditorKeys {
    var hasLines = true
    var hasGrid = false
    var isBlurred = false
    private var isShown = true

    private class HelpKey(val key: String, val words: String, val isOn: () -> Boolean = { true })

    private val hints = listOf(
        HelpKey("Arrows", "move, with Shift by 10"),
        HelpKey("+ -", "size"),
        HelpKey("Ctrl click", "several"),
        HelpKey("Alt", "free"),
        HelpKey("S", "snap") { hasLines },
        HelpKey("G", "grid") { hasGrid },
        HelpKey("B", "blur") { isBlurred },
        HelpKey("Ctrl Z", "undo"),
        HelpKey("Ctrl Y", "redo"),
        HelpKey("H", "hide this"),
    )

    /** True when [letter] is one of the keys. */
    fun press(letter: Char): Boolean {
        when (letter) {
            's' -> hasLines = !hasLines
            'g' -> hasGrid = !hasGrid
            'b' -> isBlurred = !isBlurred
            'h' -> isShown = !isShown
            else -> return false
        }
        return true
    }

    private class KeyCard(val rows: List<List<HelpKey>>, val at: ScreenRectangle)

    private var card: KeyCard? = null

    /** Where nothing of [taken] is, as near to the top as that goes; without them it stays where it was. */
    fun Canvas.draw(limit: ScreenRectangle, taken: List<ScreenRectangle>?) {
        if (!isShown) return
        val card = card?.takeIf { taken == null } ?: place(limit, taken.orEmpty())
        this@EditorKeys.card = card
        val (left, top) = card.at.left() to card.at.top()
        fill(left, top, card.at.width(), card.at.height(), Theme.strip)
        card.rows.forEachIndexed { i, row ->
            var x = left + SIDE
            for (hint in row) {
                val y = top + 2 + i * ROWS
                text(hint.key, x, y, if (hint.isOn()) Theme.title else Theme.quiet)
                text(hint.words, x + font.width(hint.key) + NEAR, y, Theme.quiet)
                x += wide(hint)
            }
        }
    }

    private fun Canvas.place(limit: ScreenRectangle, taken: List<ScreenRectangle>): KeyCard {
        val all = (1..MOST).map { card(limit, limit.width() / it) }
        return all.firstNotNullOfOrNull { card ->
            HudPositions.beside(card.at, taken, limit)?.let { KeyCard(card.rows, it) }
        } ?: all.first()
    }

    /** At the top, in the middle, in as many rows as it takes for this [width]. */
    private fun Canvas.card(limit: ScreenRectangle, width: Int): KeyCard {
        val rows = mutableListOf(mutableListOf<HelpKey>())
        for (hint in hints) {
            if (rows.last().isNotEmpty() &&
                wide(rows.last() + hint) > width - 2 * SIDE
            ) {
                rows += mutableListOf<HelpKey>()
            }
            rows.last() += hint
        }
        val most = rows.maxOf { wide(it) } + 2 * SIDE
        return KeyCard(rows, ScreenRectangle((limit.width() - most) / 2, 0, most, rows.size * ROWS + 3))
    }

    private fun Canvas.wide(hint: HelpKey) = font.width(hint.key) + NEAR + font.width(hint.words) + BETWEEN

    private fun Canvas.wide(row: List<HelpKey>) = row.sumOf { wide(it) } - BETWEEN

    private const val SIDE = 6

    /** As narrow as this part of the screen. */
    private const val MOST = 4
    private const val NEAR = Space.NEAR

    /** From one row to the next, and from one key to the next. */
    private const val ROWS = 10
    private const val BETWEEN = 9
}
