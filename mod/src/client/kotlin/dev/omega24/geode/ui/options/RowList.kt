package dev.omega24.geode.ui.options

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Setting
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.short
import dev.omega24.geode.ui.dropDown
import dev.omega24.geode.ui.options.CellWriter.ListCell
import dev.omega24.geode.ui.options.RowMover.Companion.GRIP
import dev.omega24.geode.ui.options.RowMover.Companion.ROW
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/** An order or a list: its rows, what you can do to each of them, and the way back to how it came. */
internal class RowList(private val keys: KeyPicker, private val picked: (change: () -> Unit) -> Unit) {
    /** A row that is there: [at] is its place, [y] where it is drawn. */
    private class Row(val cell: ListCell, val read: ListSetting.SettingRow, val y: Int, val color: Int) {
        val setting get() = cell.setting
        val kind get() = cell.kind
        val at get() = cell.at
    }

    private val values = RowValues()
    private val mover = RowMover(values)
    private val cells = CellWriter(values) {
        mover.drop()
        keys.stopWaiting()
    }

    val isWriting get() = cells.setting != null
    val field get() = cells.field
    val isMoving get() = mover.isMoving

    /** What the rows of [setting] need; null when it is no order and no list. */
    fun height(setting: Setting<*>): Int? {
        val kind = setting.kind
        val count = if (kind is ListSetting) {
            values.of(setting).size + more(kind, setting.shown).size
        } else {
            (kind as? Kind.Order)?.items?.size ?: return null
        }
        return count * ROW + 3
    }

    fun keep(isGone: (Setting<*>?) -> Boolean) {
        if (isGone(mover.setting)) mover.drop()
        if (isGone(cells.setting)) cells.stopWriting()
    }

    fun canReset(setting: Setting<*>) = setting.isChanged &&
        (setting.kind is Kind.Order || (setting.kind is ListSetting && setting.default != ""))

    fun Canvas.order(clicks: Clickable, setting: Setting<*>, kind: Kind.Order, place: OptionPlace) {
        if (canReset(setting)) {
            with(clicks) { button("Reset", place.right - RESET, place.y + 1, RESET, 14) { reset(setting) } }
        }
        with(mover) {
            rows(clicks, setting, place, cells::drop) { _, id, top, isLit ->
                val name = font.short(kind.items.getValue(id), place.width - GRIP - 2)
                text(name, place.x + GRIP, top + 2, if (isLit) Theme.text else Theme.quiet)
            }
        }
    }

    fun Canvas.list(clicks: Clickable, setting: Setting<*>, kind: ListSetting, place: OptionPlace) {
        if (canReset(setting)) resetOfList(clicks, setting, place)
        val left = place.x + GRIP
        val end = place.right - CROSS
        val half = secondWidth(setting, kind, end - left)
        with(mover) {
            rows(clicks, setting, place, cells::drop) { i, item, y, isLit ->
                val read = kind.read(item)
                val row = Row(ListCell(setting, kind, i), read, y, color(read, i < kind.most, isLit))
                first(clicks, row, left, end - half - left - 2)
                if (kind.isPair) {
                    val cell = ListCell(setting, kind, i, isSecond = true)
                    cell(
                        clicks,
                        cell,
                        read.second,
                        ScreenRectangle(end - half, y, half - 2, ROW),
                        Theme.readable(Theme.aqua),
                    )
                } else if (kind.second != null && read.isRead) {
                    second(clicks, row, kind.second, end - half, half)
                }
                cross(clicks, row, end)
            }
        }
        ends(clicks, setting, kind, place)
    }

    private fun color(read: ListSetting.SettingRow, counts: Boolean, isLit: Boolean) = when {
        !read.isRead -> Theme.readable(Theme.red)
        !counts -> Theme.dark
        isLit -> Theme.text
        else -> Theme.quiet
    }

    /** Narrow pages leave more to the name, but a value never runs over its steps. */
    private fun Canvas.secondWidth(setting: Setting<*>, kind: ListSetting, room: Int): Int {
        if (kind.isPair) return room * 3 / 5
        if (kind.second == null) return 0
        val widest = values.of(setting).maxOfOrNull { font.width(kind.read(it).second) + 2 * STEP } ?: 0
        return minOf(SECOND, maxOf(room / 2, widest))
    }

    /** The name in a row: written, a key, or one of what is known, which you can only take out. */
    private fun Canvas.first(clicks: Clickable, row: Row, x: Int, width: Int) {
        val (kind, read) = row.kind to row.read
        if (kind.key == null && (kind.known.isEmpty() || !read.isRead)) {
            return cell(clicks, row.cell, read.first, ScreenRectangle(x, row.y, width, ROW), row.color)
        }
        val name = when {
            kind.key == null -> {
                read.first
            }

            keys.isWaiting(row.setting, row.at) -> {
                KeyPicker.WAITS
            }

            else -> {
                Kind.Key
                    .find(kind.key.invoke(read.first))
                    ?.displayName
                    ?.string ?: read.first
            }
        }
        text(font.short(name, width), x, row.y + 2, row.color)
        if (kind.key != null) clicks.spot(x, row.y, font.width(name), ROW) { waitForKey(row.cell) }
    }

    /** A text that you click to write in it. */
    private fun Canvas.cell(clicks: Clickable, cell: ListCell, value: String, at: ScreenRectangle, color: Int) =
        with(cells) { cell(clicks, cell, value, at, color) }

    /** What belongs to the name: a colour or a word from a list, or a number with a step to both sides of it. */
    private fun Canvas.second(clicks: Clickable, row: Row, of: Kind<*>, x: Int, width: Int) {
        val (y, value) = row.y to row.read.second

        fun set(new: String) = values.change(row.setting, row.at, row.kind.write(row.read.first, new))
        if (of is Kind.Choice) {
            val at = ScreenRectangle(x, y, width - Space.NEAR, ROW - Space.NEAR)
            return dropDown(clicks, at, choiceName(of, value)) { picks(of, value) { new -> picked { set(new) } } }
        }
        val name = Component.literal(value)
        text(name, x + (width - font.width(name)) / 2, y + 2)
        for ((sign, by, left) in listOf(Triple("-", -1, x), Triple("+", 1, x + width - STEP))) {
            text(sign, left + 3, y + 2, if (clicks.over(left, y, STEP, ROW - Space.NEAR)) Theme.text else Theme.quiet)
            clicks.spot(left, y, STEP, ROW) { set(stepped(of, value, by)) }
        }
    }

    private fun stepped(of: Kind<*>, value: String, by: Int): String {
        if (of !is Kind.Number) return value
        return "${((of.parse(value) ?: 0) + by * of.step).coerceIn(of.range)}${of.unit}"
    }

    private fun Canvas.cross(clicks: Clickable, row: Row, x: Int) {
        val isOver = clicks.over(x, row.y, CROSS, ROW - Space.NEAR)
        text("x", x + 3, row.y + 2, if (isOver) Theme.readable(Theme.red) else Theme.quiet)
        clicks.spot(x, row.y, CROSS, ROW) {
            mover.drop()
            cells.drop()
            values.set(row.setting, values.of(row.setting).filterIndexed { at, _ -> at != row.at })
        }
    }

    /** What stands below the rows of a list: what is known and not in it, or a + for a new one. */
    private fun more(kind: ListSetting, text: String) = when {
        kind.known.isNotEmpty() -> kind.missing(text)
        kind.split(text).size < kind.most -> listOf(kind.add)
        else -> emptyList()
    }

    private fun Canvas.ends(clicks: Clickable, setting: Setting<*>, kind: ListSetting, place: OptionPlace) {
        val count = values.of(setting).size
        val new = ListCell(setting, kind, count)
        more(kind, setting.shown).forEachIndexed { i, name ->
            val y = place.below + (count + i) * ROW
            if (kind.known.isEmpty() && cells.isOpen(new)) {
                val width = place.width - CROSS - GRIP
                return@forEachIndexed cell(clicks, new, "", ScreenRectangle(place.x + GRIP, y, width, ROW), Theme.text)
            }
            end(clicks, new, name, place, y)
        }
    }

    private fun Canvas.end(clicks: Clickable, new: ListCell, name: String, place: OptionPlace, y: Int) {
        val isWaiting = keys.isWaiting(new.setting, new.at)
        val isLit = isWaiting || clicks.over(place.x, y, place.width, ROW - Space.NEAR)
        text("+", place.x + 4, y + 2, if (isLit) Theme.readable(Theme.green) else Theme.quiet)
        val words = font.short(if (isWaiting) KeyPicker.WAITS else name, place.width - GRIP)
        text(words, place.x + GRIP, y + 2, if (isLit) Theme.text else Theme.dark)
        clicks.spot(place.x, y, place.width, ROW) {
            when {
                new.kind.known.isNotEmpty() -> {
                    mover.drop()
                    values.set(new.setting, values.of(new.setting) + name)
                }

                new.kind.key != null -> {
                    waitForKey(new)
                }

                else -> {
                    cells.write(new, "")
                }
            }
        }
    }

    private fun waitForKey(cell: ListCell) {
        mover.drop()
        keys.waitFor(cell.setting, cell.at) { key ->
            if (key.isNotEmpty()) values.change(cell.setting, cell.at, key.removePrefix("key.keyboard."))
        }
    }

    private fun Canvas.resetOfList(clicks: Clickable, setting: Setting<*>, place: OptionPlace) {
        val isSure = values.asks === setting
        with(clicks) {
            button(if (isSure) "Sure?" else "Reset", place.right - RESET, place.y + 1, RESET, 14, isSure) {
                if (isSure) reset(setting) else values.asks = setting
            }
        }
    }

    private fun reset(setting: Setting<*>) {
        setting.set("reset")
        mover.drop()
        cells.drop()
        values.asks = null
    }

    fun stopWriting() = cells.stopWriting()

    fun keyPressed(event: KeyEvent) = if (isWriting) cells.keyPressed(event) else mover.keyPressed(event)

    fun release() = mover.release()

    fun mouseClicked(event: MouseButtonEvent) = cells.mouseClicked(event)

    companion object {
        const val RESET = 40

        /** What takes a row out. */
        private const val CROSS = 12

        /** The colour or number of a row, with a step to both sides. */
        private const val SECOND = 70
        private const val STEP = 12
    }
}
