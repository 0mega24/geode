package dev.omega24.geode.module.itemlook

import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.ItemLook
import dev.omega24.geode.game.ItemLooks
import dev.omega24.geode.game.letters
import dev.omega24.geode.game.uuid
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier

/** Nothing of this reaches the server, and other players see your real item. */
class Main : Module() {
    override val title = "Item appearance"
    override val help = "/geode look"
    override val screen = { parent: Screen? -> LookScreen(parent) }

    override fun Scope.start() {
        ItemLooks.isUsed = true
        switch("glint", "Enchantment glint") { ItemLooks.hasGlint = it }.let { ItemLooks.hasGlint = it.value }
        onStop {
            ItemLooks.isUsed = false
            ItemLooks.hasGlint = true
        }
        command("look", "another name, dye, trim, shine or model for the item in your hand", ::complete) {
            if (it.isEmpty()) open() else change(it)
        }
    }

    private fun open(): String {
        val game = Minecraft.getInstance()
        if (Wardrobe.items().isEmpty()) return "§cWear an item of SkyBlock or put one in your hotbar first"
        game.schedule { game.gui.setScreen(LookScreen(null)) }
        return "§7Opening the look of your items"
    }

    private fun change(line: String): String {
        val stack = Minecraft.getInstance().player?.mainHandItem ?: return "§cYou are nowhere"
        if (stack.isEmpty) return "§cHold the item first"
        if (stack.uuid.isEmpty()) return "§cThis item has no number of its own, so it cannot be told from others"
        val word = line.substringBefore(' ')
        val value = line.substringAfter(' ', "").trim()
        val old = ItemLooks.of(stack) ?: ItemLook()
        val isReset = value.isEmpty() || value == "reset"
        val new = when (word) {
            "name" -> old.copy(name = if (isReset) null else Theme.paint(value.replace('&', '§')).letters)
            "dye" -> old.copy(dye = if (isReset) null else Theme.named(value) ?: return "§cWrite a colour as #FF88CC")
            "trim" -> old.copy(trim = if (isReset) null else trim(value) ?: return "§cWrite a pattern and a material")
            "glint" -> old.copy(glint = if (isReset) null else value == "on")
            "model" -> old.copy(model = if (isReset) null else model(value) ?: return "§cThere is no item $value")
            "clear" -> ItemLook()
            else -> return "§7name, dye, trim, glint, model or clear. Without a value it is as before"
        }
        ItemLooks.set(stack, new)
        ItemLooks.save()
        return "§f${stack.hoverName.string}§7: " +
            if (new == ItemLook()) "as Hypixel sends it" else "changed, for you only"
    }

    private fun trim(value: String) =
        value.takeIf { ItemLook(trim = it).trim() != null }

    private fun model(value: String) =
        value.takeIf { Identifier.tryParse(it)?.let(BuiltInRegistries.ITEM::containsKey) == true }

    private fun complete(typed: List<String>): List<String> {
        val all = Minecraft.getInstance().level?.registryAccess()
        return when (typed.size to typed.firstOrNull()) {
            0 to null -> {
                listOf("name", "dye", "trim", "glint", "model", "clear")
            }

            1 to "dye" -> {
                Theme.names + "reset"
            }

            1 to "glint" -> {
                listOf("on", "off", "reset")
            }

            1 to "model" -> {
                BuiltInRegistries.ITEM.keySet().map { it.path }
            }

            1 to "trim" -> {
                all
                    ?.lookupOrThrow(Registries.TRIM_PATTERN)
                    ?.keySet()
                    .orEmpty()
                    .map { it.path } + "reset"
            }

            2 to "trim" -> {
                all
                    ?.lookupOrThrow(Registries.TRIM_MATERIAL)
                    ?.keySet()
                    .orEmpty()
                    .map { it.path }
            }

            else -> {
                emptyList()
            }
        }
    }
}
