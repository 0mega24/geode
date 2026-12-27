package dev.omega24.geode.module.wiki

import com.mojang.blaze3d.Blaze3D
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.plainName
import dev.omega24.geode.game.skyId
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.world.item.ItemStack
import java.net.URI

/** Pages of the SkyBlock Wiki inside the game. */
class Main : Module() {
    override val page = Page.KEYS
    override val title = "Wiki"
    override val help = "Point at an item in a menu and press the key to read about it"

    override fun Scope.start() {
        val key by setting("key", "Key that opens the page", "key.keyboard.w", Kind.Key)
        val reader by setting("reader", "Where it opens", "game", Kind.Choice(listOf("game", "browser")))

        fun open(what: String) {
            val game = Minecraft.getInstance()
            // After a command the chat closes first, and would take the page with it.
            if (reader == "game") {
                val parent = game.gui.screen().takeIf { it !is ChatScreen }
                game.schedule { game.gui.setScreen(WikiScreen(what, parent)) }
            } else {
                Blaze3D.openUri(URI(Wiki.address(what)))
            }
        }
        Menus.key.listen { press ->
            val stack = press.stack
            if (press.key != key || stack.skyId.isEmpty()) return@listen
            press.isUsed = true
            open(name(stack))
        }
        command("wiki-page", "opens the wiki page of what you write, or of the item in your hand") { words ->
            val held = Minecraft.getInstance().player?.mainHandItem
            val what = words.ifEmpty { held?.takeIf { it.skyId.isNotEmpty() }?.let(::name) }
                ?: return@command "§cWrite what to look for, such as /geode wiki-page Hyperion, or hold an item"
            open(what)
            "§7Opening the wiki"
        }
    }

    private fun name(stack: ItemStack) =
        Wiki.name(
            SkyItems.catalog
                ?.items
                ?.get(SkyItems.id(stack))
                ?.name ?: stack.plainName,
            stack.skyId == "PET",
        )
}
