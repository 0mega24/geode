package dev.omega24.geode.module.menu

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Look.look
import net.minecraft.client.Minecraft

/** After InventoryScale of Devonian (GPL-3.0). */
class Main : Module() {
    override val page = Page.ITEMS
    override val title = "Size of menus"
    override val help = "Chests and your inventory larger or smaller than the rest of the game"

    override fun Scope.start() {
        val size by setting(
            "size",
            "GUI scale in menus",
            "game",
            Kind.Choice(listOf("game", "1", "2", "3", "4", "5", "6")),
        ) {
            Minecraft.getInstance().resizeGui()
        }
        look(Look::menuScale) { size.toIntOrNull() }
    }
}
