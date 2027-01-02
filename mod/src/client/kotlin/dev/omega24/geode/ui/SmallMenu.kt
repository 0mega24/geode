package dev.omega24.geode.ui

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.key
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.util.ARGB

/** A line of a [SmallMenu]; a colour in its [name] stays. A [picture] draws itself from its corner. */
internal class MenuRow(
    val name: Component,
    val isChosen: Boolean = false,
    val picture: (Canvas.() -> Unit)? = null,
    val run: () -> Unit,
) {
    constructor(name: String, run: () -> Unit) : this(Component.literal(name), run = run)
}

/** Lines one below the other, in front of all else: what a right click can do, and what a [DropDown] has. */
internal class SmallMenu(val x: Int, val y: Int, private val rows: List<MenuRow>, val width: Int = width(rows)) {
    private val high = high(rows)

    /** In front of all that is drawn already. */
    fun Canvas.draw(clicks: Clickable) {
        at(x - 2f, y - 2f) { tile(width + 4, height(rows), ARGB.opaque(Theme.panel)) }
        rows(clicks, null)
    }

    /** Without a ground. [lit] is the one that the keys went to; without it the mouse says which. */
    fun Canvas.rows(clicks: Clickable, lit: Int?) = rows.forEachIndexed { i, row ->
        val top = y + i * high
        row(clicks, row, top, if (lit == null) clicks.over(x, top, width, high) else i == lit)
    }

    private fun Canvas.row(clicks: Clickable, row: MenuRow, top: Int, isLit: Boolean) {
        at(x.toFloat(), top.toFloat()) {
            key(width, high, isLit, row.isChosen)
            row.picture?.let { at(1f, 1f) { it() } }
            val left = if (high == ROW) SIDE else PICTURE + 4
            text(row.name, left, (high - 8) / 2, if (isLit || row.isChosen) Theme.text else Theme.quiet)
        }
        clicks.spot(x, top, width, high, row.run)
    }

    companion object {
        const val ROW = 13
        private const val PICTURE = 18
        private const val SIDE = 6

        fun high(rows: List<MenuRow>) = if (rows.any { it.picture != null }) PICTURE else ROW

        fun width(rows: List<MenuRow>) = Minecraft.getInstance().font.run { rows.maxOfOrNull { width(it.name) } ?: 0 } +
            if (high(rows) == ROW) 2 * SIDE else PICTURE + 8

        fun height(rows: List<MenuRow>) = rows.size * high(rows) + 4

        /** Its first row is under the mouse when there is room below. */
        fun top(mouseY: Int, rows: List<MenuRow>, height: Int) = minOf(mouseY - ROW / 2, height - height(rows))
    }
}
