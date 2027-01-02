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
    override val help = "/geode look"
    override val commands = listOf("look")
    override val screen = { parent: Screen? -> LookScreen(parent) }

    override fun Scope.start() {
        ItemLooks.isUsed = true
        switch("glint") { ItemLooks.hasGlint = it }.let { ItemLooks.hasGlint = it.value }
        ItemLooks.hasMoves = switch("moves") { ItemLooks.hasMoves = it }.value
        onStop {
            ItemLooks.isUsed = false
            ItemLooks.hasGlint = true
            ItemLooks.hasMoves = true
        }
        command("look", "change how your held item looks", ::complete) {
            if (it.isEmpty()) open() else change(it)
        }
    }

    private fun open(): String {
        val game = Minecraft.getInstance()
        if (Wardrobe.items().isEmpty()) return "§cWear a SkyBlock item or put one in your hotbar first"
        game.schedule { game.gui.setScreen(LookScreen(null)) }
        return "§7Opening item appearance"
    }

    private fun change(line: String): String {
        val stack = Minecraft.getInstance().player?.mainHandItem ?: return "§cNot in a world"
        if (stack.isEmpty) return "§cHold the item first"
        if (stack.uuid.isEmpty()) return "§cThis item has no unique ID"
        val word = line.substringBefore(' ')
        val value = line.substringAfter(' ', "").trim()
        val old = ItemLooks.of(stack) ?: ItemLook()
        val isReset = value.isEmpty() || value == "reset"
        val new = when (word) {
            "name" -> {
                old.copy(name = if (isReset) null else Theme.paint(value.replace('&', '§')).letters)
            }

            "dye" -> {
                old.copy(dye = if (isReset) null else Theme.named(value) ?: return "§cWrite a color as #FF88CC")
            }

            "trim" -> {
                val trim = if (isReset) null else trim(value) ?: return "§cName a trim pattern and material"
                old.copy(trim = trim, trimColors = null, trimFile = null, trimMoves = null)
            }

            "glint" -> {
                old.copy(glint = if (isReset) null else value == "on")
            }

            "model" -> {
                old.copy(model = if (isReset) null else model(value) ?: return "§cNo item named $value")
            }

            "clear" -> {
                ItemLook()
            }

            else -> {
                return "§7name, dye, trim, glint, model or clear. No value resets it"
            }
        }
        ItemLooks.set(stack, new)
        ItemLooks.save()
        return "§f${stack.hoverName.string}§7: " +
            if (new == ItemLook()) "vanilla" else "only you see this"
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
