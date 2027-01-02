package dev.omega24.geode.module.menu

import dev.omega24.geode.game.lore
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.CardRows
import dev.omega24.geode.hud.MenuTheme
import net.minecraft.client.Minecraft

/** A small card at the left of the anvil of the server: what it takes. */
class Side(private val menu: GeodeMenu) {
    private var card: CardRows? = null

    fun changed() {
        card = anvil().takeIf { it.isNotEmpty() }?.let { CardRows(it, WIDTH) }
    }

    fun Canvas.draw(right: Int, top: Int) {
        val rows = card ?: return
        // On a narrow screen there is no room for it, and it must not lie on the menu.
        val x = right - WIDTH - 2 * PAD - GAP
        if (x < 0) return
        at(x.toFloat(), top.toFloat()) {
            tile(WIDTH + 2 * PAD, rows.height + 2 * PAD - 2, MenuTheme.panel)
            rows.draw(this, PAD, PAD)
        }
    }

    private fun anvil(): List<CardRow> {
        if (menu.name != "Anvil" || menu.hasOwnLook) return emptyList()
        val cost = Costs.of(menu.stack(COMBINE).lore) ?: return emptyList()
        val levels = Minecraft.getInstance().player?.experienceLevel ?: 0
        val isEnough = (cost.substringBefore(' ').toIntOrNull() ?: 0) <= levels
        return listOf(
            CardRow("§fCost", (if (isEnough) "§a" else "§c") + cost),
            CardRow("§fYou have", "§f$levels levels"),
        )
    }

    companion object {
        private const val WIDTH = 116
        private const val PAD = 5
        private const val GAP = 4
        private const val COMBINE = 22
    }
}
