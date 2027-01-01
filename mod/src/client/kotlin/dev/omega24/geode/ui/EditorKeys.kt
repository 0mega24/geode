package dev.omega24.geode.ui

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Setting
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.EditedHud
import dev.omega24.geode.hud.HudPositions
import dev.omega24.geode.hud.PartKind
import dev.omega24.geode.hud.Samples
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import net.minecraft.client.gui.navigation.ScreenRectangle

/** What the Move HUD screen helps you with, each with a key. The module of the helpers keeps what you choose. */
object EditorKeys {
    const val LINES = 's'
    const val GRID = 'g'
    const val BLUR = 'b'
    const val SAMPLES = 'v'
    const val GROUND = 'c'
    const val LIST = 'h'
    private const val KIND = 'k'

    /** What can be behind the HUD, to see whether you can read it there. */
    const val WORLD = "world"
    const val SNOW = "snow"
    const val CAVE = "cave"
    const val SKY = "sky"
    val GROUNDS = listOf(WORLD, SNOW, CAVE, SKY)

    private var settings = emptyMap<Char, Setting<*>>()
    val hasLines get() = isOn(LINES)
    val hasGrid get() = isOn(GRID)
    val isBlurred get() = isOn(BLUR)
    val hasList get() = isOn(LIST)
    val ground get() = settings[GROUND]?.value as? String ?: WORLD
    val canSnap get() = LINES in settings

    private fun isOn(key: Char) = settings[key]?.value == true

    private class HelpKey(val key: String, val isOn: () -> Boolean = { true }, val words: () -> String)

    private val hints = listOf(
        HelpKey("Arrows") { "move, with Shift by 10" },
        HelpKey("+ -") { "size" },
        HelpKey("Ctrl click") { "several" },
        HelpKey("Alt") { "free" },
        HelpKey("S", ::hasLines) { "snap" },
        HelpKey("G", ::hasGrid) { "grid" },
        HelpKey("B", ::isBlurred) { "blur" },
        HelpKey("V", { isOn(SAMPLES) }) { "values" },
        HelpKey("C", { ground != WORLD }) { "background: $ground" },
        HelpKey("K", { EditedHud.only != null }) { "only ${EditedHud.only?.title?.lowercase() ?: "one kind"}" },
        HelpKey("Ctrl Z") { "undo" },
        HelpKey("Ctrl Y") { "redo" },
        HelpKey("H") { "hide this" },
    )

    /** When the screen is full: what makes room again. */
    private val few = hints.filter { it.key == "V" || it.key == "H" }

    /** The module has them, and without it there are no helpers. */
    fun own(scope: Scope, settings: Map<Char, Setting<*>>) {
        this.settings = settings
        Samples.isOn = { isOn(SAMPLES) }
        scope.onStop {
            this.settings = emptyMap()
            Samples.isOn = { false }
        }
    }

    /** True when [letter] is one of the keys. */
    fun press(letter: Char): Boolean {
        if (letter == KIND) {
            EditedHud.only = (listOf(null) + PartKind.entries).let { it[(it.indexOf(EditedHud.only) + 1) % it.size] }
            return true
        }
        val setting = settings[letter] ?: return false
        val kind = setting.kind
        if (kind is Kind.Choice) {
            setting.set(kind.choices[(kind.choices.indexOf(setting.shown) + 1) % kind.choices.size])
        } else {
            setting.set(if (setting.value == true) "off" else "on")
        }
        return true
    }

    private class KeyCard(val rows: List<List<HelpKey>>, val at: ScreenRectangle)

    /** Right above the [panel], or as near to that as nothing of [taken] is; nowhere without room. */
    fun Canvas.draw(limit: ScreenRectangle, panel: ScreenRectangle, taken: List<ScreenRectangle>) {
        if (!hasList) return
        val card = place(limit, panel, taken + panel) ?: return
        val (left, top) = card.at.left() to card.at.top()
        fill(left, top, card.at.width(), card.at.height(), Theme.strip)
        card.rows.forEachIndexed { i, row ->
            var x = left + SIDE
            for (hint in row) {
                val y = top + Space.NEAR + i * ROWS
                text(hint.key, x, y, if (hint.isOn()) Theme.title else Theme.quiet)
                text(hint.words(), x + font.width(hint.key) + NEAR, y, Theme.quiet)
                x += wide(hint)
            }
        }
    }

    private fun Canvas.place(limit: ScreenRectangle, panel: ScreenRectangle, taken: List<ScreenRectangle>): KeyCard? {
        val all = (1..MOST).map { card(limit, limit.width() / it, hints) } + card(limit, limit.width(), few)
        return all.firstNotNullOfOrNull { card ->
            val top = panel.top() - Space.APART - card.at.height()
            val want = ScreenRectangle(card.at.left(), top, card.at.width(), card.at.height())
            HudPositions.beside(want, taken, limit)?.let { KeyCard(card.rows, it) }
        }
    }

    /** In the middle, in as many rows as it takes for this [width]. */
    private fun Canvas.card(limit: ScreenRectangle, width: Int, hints: List<HelpKey>): KeyCard {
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
        return KeyCard(rows, ScreenRectangle((limit.width() - most) / 2, 0, most, rows.size * ROWS + Space.NEAR))
    }

    private fun Canvas.wide(hint: HelpKey) = font.width(hint.key) + NEAR + font.width(hint.words()) + BETWEEN

    private fun Canvas.wide(row: List<HelpKey>) = row.sumOf { wide(it) } - BETWEEN

    private const val SIDE = 6

    /** As narrow as this part of the screen. */
    private const val MOST = 4

    /** From a key to its words. The last pixel of a text is empty, so it counts for the gap. */
    private const val NEAR = Space.APART - 1

    /** From one row to the next, and from one key to the next. */
    private const val ROWS = 10
    private const val BETWEEN = 9
}
