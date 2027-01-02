package dev.omega24.geode.module.storage

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.Calculator
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GameEvents
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.StorageContents
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.hud.show
import net.minecraft.client.Minecraft

/** Ender chest and backpacks on one screen, and a search in all that you own. */
class Main : Module() {
    override val help = "Right-click a name to rename"
    override val commands = listOf("find", "calc")

    override fun Scope.start() {
        val inMenus by switch("menus")
        val key by setting("key", "", Kind.Key)
        val lore by switch("lore", false)
        val ideas by switch("ideas", false)
        val pages by setting("pages", "fit", Kind.Choice(listOf("fit", "small", "full")))
        val all by switch("all", false)
        val view = View({ lore }, { ideas }, { pages }, { all }) { shelf ->
            Waypoints.mark("Chest", shelf.at!!, StorageContents.ISLAND)
            val game = Minecraft.getInstance()
            // The server has to hear that its menu is closed, or it ignores the next clicks in your inventory.
            if (game.gui.screen() is StorageMenu) game.player?.closeContainer() else game.gui.setScreen(null)
        }
        show(Bar())

        fun open(search: String) {
            if (search.isNotEmpty()) view.search = search
            StorageContents.tidy()
            // After a command the chat closes first, and would take the screen with it.
            Minecraft.getInstance().let { it.schedule { it.gui.setScreen(StorageScreen(view)) } }
        }
        Menus.skin(this) { menu, inventory, title ->
            val name = title.string
            val page = StorageContents.page(name)
            if (!inMenus || (page == null && name != "Storage")) return@skin null
            StorageMenu(view, menu, inventory, title, page)
        }
        Menus.slotUsed.listen { (Minecraft.getInstance().gui.screen() as? StorageMenu)?.guard(it) }
        Chats.commanding.listen {
            (Minecraft.getInstance().gui.screen() as? HasBoard)?.board?.asked("/${it.line}")
        }
        StorageContents.changed.listen {
            (Minecraft.getInstance().gui.screen() as? HasBoard)?.board?.changed()
        }
        GameEvents.key.listen { if (key.isNotEmpty() && it == key && Boards.place.inSkyBlock) open("") }
        command("find", "search everything you own on one screen") { words ->
            open(words)
            ""
        }
        command("calc", "calculate a sum, e.g. 3*160+1.2k") { sum ->
            Calculator.of(sum)?.let { "§7$sum = §a" + "%,.2f".format(it).removeSuffix(".00") }
                ?: "§cNot a valid sum: $sum"
        }
    }
}
