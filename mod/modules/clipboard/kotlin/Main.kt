package dev.omega24.geode.module.clipboard

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Alerts
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.SavedItems
import dev.omega24.geode.game.Weight
import dev.omega24.geode.game.bossBars
import dev.omega24.geode.game.coded
import net.minecraft.client.Minecraft
import net.minecraft.world.phys.EntityHitResult

/** What the server really sent, for the clipboard. The parts are those of Firmament (GPL-3.0) and SkyHanni (LGPL-2.1). */
class Main : Module() {
    override val page = Page.SYSTEM
    override val title = "Copy game data"
    override val help = "For making rules and mods: item, menu, tab list, sidebar, sounds, mob. /geode copy item"
    override val onByDefault get() = false

    private val sources = linkedMapOf(
        "item" to { json(SavedItems.write(Menus.pointed?.item ?: game.player!!.mainHandItem)) },
        "menu" to {
            game.player!!
                .containerMenu.slots
                .joinToString("\n") { "${it.index}: ${SavedItems.write(it.item)}" }
        },
        "tab" to { Boards.tab.joinToString("\n") { it.coded } },
        "sidebar" to { Boards.sidebar.joinToString("\n") { it.coded } },
        "boss" to { game.bossBars.joinToString("\n") { it.coded } },
        "sounds" to { Look.lastSounds.joinToString("\n") },
        "mob" to {
            (game.hitResult as? EntityHitResult)
                ?.entity
                ?.let { mob ->
                    val near =
                        mob.level().getEntities(mob, mob.boundingBox.inflate(.5, 2.0, .5)).filter { it.hasCustomName() }
                    (listOf(mob) + near).joinToString("\n") { "${it.type.descriptionId} ${it.displayName.coded}" }
                }.orEmpty()
        },
    )
    private val game get() = Minecraft.getInstance()

    override fun Scope.start() {
        val key by setting("key", "Key that copies the item you hold or point at", "", Kind.Key)
        command("copy", "to the clipboard: ${sources.keys.joinToString()}", { sources.keys.toList() }, ::copy)
        Incoming.key.listen { if (it == key) Alerts.raise(copy("item"), Weight.SMALL) }
        Menus.key.listen {
            if (it.key != key) return@listen
            it.isUsed = true
            Alerts.raise(copy("item"), Weight.SMALL)
        }
    }

    private fun copy(what: String): String {
        val text = sources[what.ifEmpty { "item" }]?.invoke() ?: return "§cOne of: ${sources.keys.joinToString()}"
        if (text.isBlank() || text == "{}") return "§cNothing there"
        game.keyboardHandler.clipboard = text
        return "§7Copied §f${what.ifEmpty { "item" }}§7, ${text.length} letters"
    }

    private fun json(item: JsonElement): String = GSON.toJson(item)

    private companion object {
        val GSON = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()!!
    }
}
