package dev.omega24.geode.ui.options

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Setting
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.short
import dev.omega24.geode.ui.components.field
import dev.omega24.geode.ui.options.RowMover.Companion.ROW
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component

/** The cells of a list that you click to write in them, one at a time. [opened] is called for each that opens. */
internal class CellWriter(private val values: RowValues, private val opened: () -> Unit) {
    /** A row behind the last one is a new one. */
    class ListCell(val setting: Setting<*>, val kind: ListSetting, val at: Int, val isSecond: Boolean = false) {
        fun isSame(other: ListCell?) =
            other != null && setting === other.setting && at == other.at && isSecond == other.isSecond
    }

    private val game = Minecraft.getInstance()
    private var open: ListCell? = null

    /** The setting whose cell is open. */
    val setting get() = open?.setting

    /** Whether the cell was just opened. The page has to go there. */
    private var isOpened = false

    /** Stands in the cell that you write in. */
    val field = EditBox(game.font, 0, 0, 10, ROW - 3, Component.literal("Row of a list")).apply {
        setBordered(false)
        setMaxLength(LONGEST)
    }

    /** Where [field] is on the screen. */
    private var fieldAt = ScreenRectangle.empty()

    fun isOpen(cell: ListCell) = cell.isSame(open)

    /** What you wrote goes. */
    fun drop() {
        open = null
    }

    fun write(cell: ListCell, text: String) {
        opened()
        open = cell
        isOpened = true
        field.value = text
        field.moveCursorToEnd(false)
        game.gui.screen()?.focused = field
    }

    /** [cell] with the field in it while it is open, else its [value], which you click to write in it. */
    fun Canvas.cell(clicks: Clickable, cell: ListCell, value: String, at: ScreenRectangle, color: Int) {
        val (x, y) = at.left() to at.top()
        val width = at.width()
        val example = cell.kind.example.let { if (cell.isSecond) cell.kind.read(it).second else it }
        if (isOpen(cell)) {
            fill(x - 2, y, width + 1, ROW - Space.NEAR, Theme.meter)
            field.setTextColor(Theme.text)
            field(field, x, y + 2, width - 2, clicks)
            if (field.value.isEmpty()) text(font.short(example, width - 6), x + 4, y + 2, Theme.dark)
            fieldAt = clicks.place(x, y + 2, width - 2, field.height)
            if (isOpened) clicks.reveal(y, ROW)
            isOpened = false
            return
        }
        val isExample = value.isEmpty() && example.isNotEmpty()
        val words = if (isExample) example else value.ifEmpty { ".." }
        text(font.short(words, width), x, y + 2, if (isExample) Theme.dark else color)
        clicks.spot(x, y, width, ROW) { write(cell, value) }
    }

    /** Keeps what you wrote; an empty cell is as it was. True when a cell was open. */
    fun stopWriting(): Boolean {
        val cell = open ?: return false
        open = null
        game.gui.screen()?.let { if (it.focused === field) it.focused = null }
        val text = field.value.replace(ROW_ENDS, " ").trim()
        val old = values.of(cell.setting).getOrNull(cell.at)
        val row = cell.kind.read(old.orEmpty())
        if (text.isEmpty() || text == if (cell.isSecond) row.second else row.first) return true
        val isWholeRow = cell.kind.read(text).first != text
        val new = when {
            cell.isSecond -> cell.kind.write(row.first, text)
            (old != null && row.isRead) || cell.kind.isPair -> cell.kind.write(text, row.second)
            isWholeRow -> text
            else -> cell.kind.write(text, cell.kind.start)
        }
        values.change(cell.setting, cell.at, new)
        return true
    }

    /** Enter keeps what you wrote, and goes on to the command of a new row. Escape does not keep it. */
    fun keyPressed(event: KeyEvent): Boolean {
        val cell = open ?: return false
        if (event.isEscape) {
            field.value = ""
            return stopWriting()
        } else if (event.key() != InputConstants.KEY_RETURN && event.key() != InputConstants.KEY_NUMPADENTER) {
            return false
        }
        stopWriting()
        val row = values.of(cell.setting).getOrNull(cell.at)?.let(cell.kind::read)
        if (cell.kind.isPair && row != null && row.second.isEmpty()) {
            write(ListCell(cell.setting, cell.kind, cell.at, isSecond = true), "")
        }
        return true
    }

    /** A click beside the field keeps what you wrote. */
    fun mouseClicked(event: MouseButtonEvent) {
        if (!fieldAt.containsPoint(event.x().toInt(), event.y().toInt())) stopWriting()
    }

    private companion object {
        const val LONGEST = 256

        /** A comma would make two rows of one. */
        val ROW_ENDS = Regex("""[,\s]+""")
    }
}
