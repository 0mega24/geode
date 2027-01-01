package dev.omega24.geode.module.menu

import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.ui.components.Box
import dev.omega24.geode.ui.components.Placed
import dev.omega24.geode.ui.components.Press
import dev.omega24.geode.ui.components.StyledComponents
import dev.omega24.geode.ui.components.centred
import dev.omega24.geode.ui.components.middle
import dev.omega24.geode.ui.components.placed
import dev.omega24.geode.ui.components.plate
import net.minecraft.client.Minecraft
import net.minecraft.world.item.Items

/** Left and right make the result; below it stands what is new on it and what it costs. */
class Anvil private constructor(screen: GeodeMenu) : PagePlan(screen) {
    private val hasResult = screen.stack(RESULT).let { !it.isEmpty && it.item != Items.BARRIER }
    private val cost = Costs.of(screen.stack(COMBINE).lore)
    override val away = emptyList<Int>()

    /** The lines of the result that the item at the left does not have. */
    private fun news(): List<String> {
        val old = screen.stack(LEFT).lore.toSet()
        return screen
            .stack(RESULT)
            .lore
            .takeWhile { !it.startsWith("Cost") }
            .filter { it.isNotBlank() && it !in old }
            .take(NEWS)
    }

    override fun StyledComponents.content(): Box {
        val news = if (hasResult) news() else emptyList()
        val combine = plate(centred(row(screen.stack(COMBINE).plainName)), press = Press(slot = COMBINE))
        return groups(
            headline(screen.name, price()),
            places(),
            rows(List(NEWS) { i -> centred(row(news.getOrNull(i)?.let { "§a+ $it" }.orEmpty(), isSmall = true)) }),
            middle(combine),
            middle(yours()),
        )
    }

    private fun StyledComponents.place(name: String, slot: Int) =
        centred(live(listOf(slot), 1) { it == RESULT && !hasResult }, row("§7$name", isSmall = true))

    private fun StyledComponents.places(): Box {
        val places = listOf(place("Item", LEFT), place("Sacrifice", RIGHT), place("Result", RESULT))
            .mapIndexed { i, place -> Placed(i * WIDE, 0, WIDE, place) }
        val signs = listOf("+", "=")
            .mapIndexed { i, sign -> Placed(i * WIDE + WIDE / 2, SIGN, WIDE, centred(row("§7$sign"))) }
        return middle(placed(places.size * WIDE, places + signs))
    }

    private fun price(): String {
        val levels = Minecraft.getInstance().player?.experienceLevel ?: 0
        val isEnough = cost == null || (cost.substringBefore(' ').toIntOrNull() ?: 0) <= levels
        return cost?.let { "${if (isEnough) "§a" else "§c"}$it §7of $levels" }.orEmpty()
    }

    companion object {
        /** As many rows, also without any news, so that the button stays where it is. */
        private const val NEWS = 2

        /** Three places are as wide as nine slots. */
        private const val WIDE = 54

        /** So far below the top of a slot a word is in its middle. */
        private const val SIGN = 5
        private const val RESULT = 13
        private const val COMBINE = 22
        private const val LEFT = 29
        private const val RIGHT = 33

        fun of(screen: GeodeMenu) =
            if (screen.name == "Anvil" && screen.size == 54 && !screen.stack(COMBINE).isEmpty) Anvil(screen) else null
    }
}
