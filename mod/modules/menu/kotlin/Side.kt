package dev.omega24.geode.module.menu

import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.MenuTips
import dev.omega24.geode.game.Owned
import dev.omega24.geode.game.coded
import dev.omega24.geode.game.lore
import dev.omega24.geode.hud.Canvas
import dev.omega24.geode.hud.CardRow
import dev.omega24.geode.hud.CardRows
import dev.omega24.geode.hud.MenuTheme
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack

/** A small card at the left of a menu: where you have more of an item, or what the anvil takes. */
class Side(private val style: Style, private val menu: GeodeMenu? = null) {
    private var stack: ItemStack? = null
    private var card: CardRows? = null

    fun changed() {
        stack = null
    }

    fun Canvas.draw(right: Int, top: Int, pointed: ItemStack?) {
        val new = pointed ?: ItemStack.EMPTY
        if (new !== stack) {
            stack = new
            card = (anvil() + where(new)).takeIf { it.isNotEmpty() }?.let { CardRows(it, WIDTH) }
        }
        val rows = card ?: return
        // On a narrow screen there is no room for it, and it must not lie on the menu.
        val x = right - WIDTH - 2 * PAD - GAP
        if (x < 0) return
        at(x.toFloat(), top.toFloat()) {
            tile(WIDTH + 2 * PAD, rows.height + 2 * PAD - 2, MenuTheme.panel)
            rows.draw(this, PAD, PAD)
        }
    }

    private fun where(stack: ItemStack): List<CardRow> {
        if (!MenuTips.hasWhere() || stack.isEmpty) return emptyList()
        val id = SkyItems.id(stack).ifEmpty { return emptyList() }
        val places = Owned.places(id).ifEmpty { return emptyList() }
        // What you have in front of you needs no card.
        if (places.singleOrNull()?.let { it.shelf == null && it.name == "here" } == true) return emptyList()
        return listOf(CardRow(stack.hoverName.coded)) +
            places.take(MOST).map {
                CardRow("§f${it.name.replaceFirstChar(Char::uppercase)}", "§f${number(it.count)}")
            } +
            if (places.size > 1) listOf(CardRow("§fAll", "§e${number(places.sumOf { it.count })}")) else emptyList()
    }

    private fun anvil(): List<CardRow> {
        if (menu?.name != "Anvil" || menu.hasOwnLook) return emptyList()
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
        private const val MOST = 8
        private const val COMBINE = 22

        fun number(count: Long) = "%,d".format(count)
    }
}
