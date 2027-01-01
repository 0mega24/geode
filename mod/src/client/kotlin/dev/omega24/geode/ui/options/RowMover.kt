package dev.omega24.geode.ui.options

import dev.omega24.geode.core.Setting
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import net.minecraft.client.input.KeyEvent

/** The rows of an order or a list, which you take to another place with the mouse, or with up and down. */
internal class RowMover(private val values: RowValues) {
    /** The row that you picked last. It follows the mouse until you let it go. */
    private class Held(val setting: Setting<*>, var at: Int) {
        var isMoving = true
    }

    private var held: Held? = null

    /** The setting of the row that you picked last. */
    val setting get() = held?.setting

    /** Whether a row follows the mouse now. */
    val isMoving get() = held?.isMoving == true

    fun drop() {
        held = null
    }

    /** The row stays where it is now, and the keys can still move it. */
    fun release() {
        held?.isMoving = false
    }

    /** [picked] is called when you take a row, and [row] draws what stands in one. */
    fun Canvas.rows(
        clicks: Clickable,
        setting: Setting<*>,
        place: OptionPlace,
        picked: () -> Unit,
        row: (at: Int, item: String, y: Int, isLit: Boolean) -> Unit,
    ) {
        val own = held?.takeIf { it.setting === setting }
        if (own?.isMoving == true) move(own, (clicks.mouseY - place.below).floorDiv(ROW))
        values.of(setting).forEachIndexed { i, item ->
            val y = place.below + i * ROW
            val isLit = own?.at == i || (!isMoving && clicks.over(place.x, y, place.width, ROW - Space.NEAR))
            fill(place.x, y, place.width, ROW - Space.NEAR, if (isLit) Theme.selected else Theme.slot)
            for (line in 0..2) fill(place.x + 4, y + 3 + 2 * line, 6, 1, if (isLit) Theme.text else Theme.dark)
            clicks.spot(place.x, y, place.width, ROW) {
                picked()
                held = Held(setting, i)
            }
            row(i, item, y, isLit)
        }
    }

    private fun move(held: Held, to: Int) {
        val rows = values.of(held.setting).toMutableList()
        val at = to.coerceIn(rows.indices)
        if (at == held.at) return
        rows.add(at, rows.removeAt(held.at))
        held.at = at
        values.set(held.setting, rows)
    }

    /** True when a row that you picked went up or down. */
    fun keyPressed(event: KeyEvent): Boolean {
        val by = when {
            event.isUp -> -1
            event.isDown -> 1
            else -> return false
        }
        val row = held ?: return false
        move(row, row.at + by)
        return true
    }

    companion object {
        /** A row: its grip, and what stands in it. */
        const val ROW = 14
        const val GRIP = 14
    }
}
