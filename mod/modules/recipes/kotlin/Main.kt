package dev.omega24.geode.module.recipes

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.Crafts
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Owned
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen

/** SkyBlock items, recipes and uses in REI, and what a craft still needs. Off, REI shows vanilla again. */
class Main : Module() {
    override val page = Page.ITEMS
    override val title = "Recipes and craft helper"
    override val help = "SkyBlock items in REI: R recipe, U uses, C what a craft needs and where you have it"

    override fun Scope.start() {
        if (FabricLoader.getInstance().isModLoaded("roughlyenoughitems")) SkyItems.open(this)
        val key by setting("key", "Key for the craft helper of an item", "key.keyboard.c", Kind.Key)

        /** Returns whether there is a way to craft it. */
        fun open(id: String, amount: Long): Boolean {
            val catalog = SkyItems.catalog ?: return false
            if (Crafts(catalog, Owned::count).recipe(id) == null) return false
            val game = Minecraft.getInstance()
            val parent = game.gui.screen().takeIf { it !is ChatScreen }
            // After a command the chat closes first, and would take the screen with it.
            game.schedule { game.gui.setScreen(CraftScreen(catalog, id, amount, parent)) }
            return true
        }
        Menus.key.listen { press ->
            if (press.key == key && open(SkyItems.id(press.stack), 1)) press.isUsed = true
        }
        command("craft", "what a craft needs and where you have it, such as 3 Large Gemstone Sack") { line ->
            val goal = Goals.read(line) ?: return@command "§cWrite what to craft, such as 3 Large Gemstone Sack"
            if (SkyItems.catalog == null) return@command "§cThe item data is not there yet"
            val id = Goals.id(goal) ?: return@command "§cNo item has this name: ${goal.item}"
            if (open(id, goal.amount.coerceAtLeast(1))) "" else "§cThere is no crafting recipe for ${goal.item}"
        }
    }
}
