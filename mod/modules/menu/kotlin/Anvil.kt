package dev.omega24.geode.module.menu

import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.back
import dev.omega24.geode.hud.cell
import dev.omega24.geode.hud.row
import net.minecraft.client.Minecraft
import net.minecraft.world.item.Items

/** Left and right make the result; below it stands what is new on it and what it costs. */
class Anvil private constructor(screen: GeodeMenu) : Plan(screen) {
    private val hasResult = screen.stack(RESULT).let { !it.isEmpty && it.item != Items.BARRIER }
    private val combine = Tile(COMBINE_X, 72, COMBINE_X, 72, COMBINE_WIDTH, 16)
    private val news = if (hasResult) news() else emptyList()
    private val cost = Costs.of(screen.stack(COMBINE).lore)

    override val isWhole get() = true
    override val width = 176
    override val height = BAG + 76 + PAD

    /** The lines of the result that the item at the left does not have. */
    private fun news(): List<String> {
        val old = screen.stack(LEFT).lore.toSet()
        return screen
            .stack(RESULT)
            .lore
            .takeWhile { !it.startsWith("Cost") }
            .filter { it.isNotBlank() && it !in old }
            .take(2)
    }

    override fun place(move: (Int, Int, Int) -> Unit) {
        move(LEFT, FIRST, ITEMS)
        move(RIGHT, SECOND, ITEMS)
        if (hasResult) move(RESULT, THIRD, ITEMS)
        tiles += combine
        move(COMBINE, combine.x, combine.y)
        yours(PAD + 1, BAG, move)
    }

    override fun Canvas.draw() {
        back(width, height)
        text(screen.name, PAD, PAD)
        for ((x, name) in listOf(FIRST to "Item", SECOND to "Sacrifice", THIRD to "Result")) {
            cell(x, ITEMS)
            small(name, x - 17, ITEMS + 19, 50, isCentered = true)
        }
        fitted("+", (FIRST + SECOND) / 2 - 2, ITEMS + 4, 20, Theme.quiet)
        fitted("=", (SECOND + THIRD) / 2 - 2, ITEMS + 4, 20, Theme.quiet)
        price()
        at(combine.x.toFloat(), combine.y.toFloat()) {
            row(combine.width, combine.height, screen.isOver(combine))
            fitted(screen.stack(COMBINE).plainName, 2, 4, combine.width - 4, isCentered = true)
        }
        drawYours()
        screen.drawSlots(graphics, listOfNotNull(LEFT, RIGHT, RESULT.takeIf { hasResult }))
    }

    private fun Canvas.price() {
        // What it costs first, or a long list of news would push it away.
        val levels = Minecraft.getInstance().player?.experienceLevel ?: 0
        val isEnough = cost == null || (cost.substringBefore(' ').toIntOrNull() ?: 0) <= levels
        cost?.let { textRight(Theme.paint("${if (isEnough) "§a" else "§c"}$it §7of $levels"), width - PAD, PAD) }
        news.forEachIndexed { i, line ->
            small("+ $line", PAD, NEWS + i * 8, width - 2 * PAD, Theme.green, isCentered = true)
        }
    }

    companion object {
        private const val PAD = 7
        private const val ITEMS = 23
        private const val NEWS = 53
        private const val BAG = 95
        private const val FIRST = 30
        private const val SECOND = 80
        private const val THIRD = 130
        private const val COMBINE_WIDTH = 84
        private const val COMBINE_X = (176 - COMBINE_WIDTH) / 2
        private const val RESULT = 13
        private const val COMBINE = 22
        private const val LEFT = 29
        private const val RIGHT = 33

        fun of(screen: GeodeMenu) =
            if (screen.name == "Anvil" && screen.size == 54 && !screen.stack(COMBINE).isEmpty) Anvil(screen) else null
    }
}
