package dev.omega24.geode.module.wiki

import com.mojang.blaze3d.Blaze3D
import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.plainName
import dev.omega24.geode.game.skyId
import net.minecraft.world.item.ItemStack
import java.net.URI
import java.net.URLEncoder

/** shortcut: opens the browser; a reader inside the game comes with the wiki pages (geode-wiki-reader). */
class Main : Module() {
    override val page = Page.KEYS
    override val title = "Wiki"
    override val help = "Point at an item in a menu and press the key: its wiki page opens in your browser"

    override fun Scope.start() {
        val key by setting("key", "Key that opens the page", "key.keyboard.w", Kind.Key)
        Menus.key.listen { press ->
            val stack = press.slot?.item ?: return@listen
            if (press.key != key || stack.skyId.isEmpty()) return@listen
            press.isUsed = true
            open(name(stack))
        }
        command("wiki-page", "opens the wiki page of what you write") { words ->
            if (words.isEmpty()) return@command "§cWrite what to look for, such as /geode wiki-page Hyperion"
            open(words)
            "§7Opened in your browser"
        }
    }

    /** Stars, levels and the reforge are not a part of the page's name; the search of the wiki finds the rest. */
    private fun name(stack: ItemStack) = stack.plainName.replace(EXTRA, "").trim()

    private fun open(what: String) =
        Blaze3D.openUri(URI("https://wiki.hypixel.net/index.php?search=" + URLEncoder.encode(what, Charsets.UTF_8)))

    private companion object {
        val EXTRA = Regex("""\[Lvl \d+]|[^\p{L}\p{N}' -]""")
    }
}
