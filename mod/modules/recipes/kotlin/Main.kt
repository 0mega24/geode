package dev.omega24.geode.module.recipes

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.data.MissingIngredients
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Owned
import dev.omega24.geode.game.RecipePageOpener
import dev.omega24.geode.rei.ListLook
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen

/** SkyBlock items, recipes and uses in REI, and what a craft still needs. Off, REI shows vanilla again. */
class Main : Module() {
    override val page = SettingsPage.ITEMS
    override val title = "Recipes and crafting"
    override val help = "R recipe, U uses, C crafting helper. Open: the settings of the item list (REI)"
    override val screen get() = SkyItems.listSettings

    override fun Scope.start() {
        if (FabricLoader.getInstance().isModLoaded("roughlyenoughitems")) SkyItems.open(this)
        val look = setting("listLook", "Item list (REI) looks like Geode", true, Kind.Switch) { ListLook.isOurs = it }
        ListLook.isOurs = look.value
        onStop { ListLook.isOurs = false }
        val button = switch("table", "Button to the crafting table in recipes") { RecipePageOpener.hasButton = it }
        RecipePageOpener.hasButton = button.value
        val key by setting("key", "Crafting helper key", "key.keyboard.c", Kind.Key.MENU)

        /** Returns whether there is a way to craft it. */
        fun open(id: String, amount: Long): Boolean {
            val catalog = SkyItems.catalog ?: return false
            if (MissingIngredients(catalog, Owned::count).recipe(id) == null) return false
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
