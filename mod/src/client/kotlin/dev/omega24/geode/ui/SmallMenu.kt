package dev.omega24.geode.ui

import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Clickable
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.util.ARGB

/** What a right click can do, one below the other. */
internal class SmallMenu(val x: Int, val y: Int, private val choices: List<Pair<String, () -> Unit>>) {
    val width = width(choices)

    /** In front of all that is drawn already. */
    fun Canvas.draw(clicks: Clickable) = with(clicks) {
        at(x - 2f, y - 2f) { tile(width + 4, height(choices.size), ARGB.opaque(Theme.panel)) }
        choices.forEachIndexed { i, (title, run) -> button(title, x, y + i * ROW, width, ROW, click = run) }
    }

    companion object {
        const val ROW = 13

        fun width(choices: List<Pair<String, () -> Unit>>) =
            Minecraft.getInstance().font.run { choices.maxOf { width(it.first) } } + 12

        fun height(rows: Int) = rows * ROW + 4

        /** Its first row is under the mouse when there is room below. */
        fun top(mouseY: Int, rows: Int, height: Int) = minOf(mouseY - ROW / 2, height - height(rows))
    }
}
