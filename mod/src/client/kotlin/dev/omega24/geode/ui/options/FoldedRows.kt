package dev.omega24.geode.ui.options

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Setting
import dev.omega24.geode.game.Boards
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.short
import dev.omega24.geode.ui.options.OptionList.Companion.LINE

/** A setting that opens: its own rows stand below it, one setting at a time. */
internal class FoldedRows {
    /** The row whose own rows you see, by its key, and whether those are the ones for this island. */
    private var open = ""
    private var isHereOnly = false

    /** The rows below [setting] while it is open. */
    fun inside(setting: Setting<*>): List<Setting<*>> {
        val fold = setting.kind as? Kind.Fold ?: return emptyList()
        if (setting.key != open) return emptyList()
        return here(fold)?.invoke(Boards.place.island) ?: fold.all
    }

    private fun here(fold: Kind.Fold) = fold.on?.takeIf { isHereOnly && Boards.place.island.isNotEmpty() }

    /** Its button, and while it is open the line with what counts for all of its rows. */
    fun Canvas.fold(clicks: Clickable, setting: Setting<*>, kind: Kind.Fold, place: OptionPlace) {
        val rows = inside(setting)
        val isOpen = rows.isNotEmpty()
        with(clicks) {
            button(setting.shown, place.right - WIDTH, place.line + 1, WIDTH, 14, isOpen) {
                open = if (isOpen) "" else setting.key
                isHereOnly = false
            }
        }
        if (isOpen) places(clicks, rows, kind, place)
    }

    /** What is in it is bright when it is its own, and as everywhere else when it is not. */
    private fun Canvas.places(clicks: Clickable, rows: List<Setting<*>>, kind: Kind.Fold, place: OptionPlace) {
        val left = place.x + INSIDE
        val half = (place.width - INSIDE - Space.NEAR) / 2
        val y = place.line + LINE + 1
        val island = Boards.place.island
        with(clicks) {
            button("As everywhere", left, y, half, 14, rows.none { it.isChanged }) { rows.forEach { it.set("reset") } }
            if (kind.on != null && island.isNotEmpty()) {
                val name = font.short("Only: $island", half - 8)
                button(name, left + half + Space.NEAR, y, half, 14, here(kind) != null) { isHereOnly = !isHereOnly }
            }
        }
    }

    companion object {
        const val WIDTH = 90

        /** How far to the right its rows stand. */
        const val INSIDE = 2 * Space.APART
    }
}
