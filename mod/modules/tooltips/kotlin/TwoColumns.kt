package dev.omega24.geode.module.tooltips

import dev.omega24.geode.game.plain
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/** Puts the stats of an item in two columns. Every line of the text stays; only stats move, two into one line. */
object TwoColumns {
    private const val APART = 12

    /** Nothing changes when the rows would be wider than [widest]. */
    fun lay(lines: List<Component>, widest: Int): List<Component> {
        val rows = Rows.of(lines.map { it.plain })
        val pairs = rows.filter { it.size == 2 }
        if (pairs.isEmpty()) return lines
        val font = Minecraft.getInstance().font
        val left = pairs.maxOf { font.width(lines[it[0]]) } + APART
        val right = pairs.maxOf { font.width(lines[it[1]]) }
        if (left + right > widest) return lines
        return rows.map { row ->
            val first = lines[row[0]]
            if (row.size == 1) return@map first
            Component
                .empty()
                .append(first)
                .append(gap(left - font.width(first)))
                .append(lines[row[1]])
        }
    }

    /** A space is 4 pixels wide and a bold one 5, so together they make every width from 12 on. */
    private fun gap(width: Int): Component {
        val bold = width % 4
        return Component
            .empty()
            .append(Component.literal(" ".repeat(maxOf(0, (width - 5 * bold) / 4))))
            .append(Component.literal(" ".repeat(bold)).withStyle { it.withBold(true) })
    }
}
