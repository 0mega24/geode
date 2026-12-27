package dev.omega24.geode.module.storage

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Stock
import dev.omega24.geode.game.Waypoint
import dev.omega24.geode.game.Waypoints.waypoints
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft

/** Ender chest and backpacks on one screen, and a search in all that you own. */
class Main : Module() {
    override val page = Page.ITEMS
    override val title = "Storage and search"
    override val help = "All ender chest pages and backpacks on one screen; right click on a name to change it"

    override fun Scope.start() {
        val inMenus by switch("menus", "In place of Hypixel's storage menus")
        val key by setting("key", "Key that opens it anywhere", "", Kind.Key)
        val lore by switch("lore", "Search the text below the name too", false)
        val ideas by switch("ideas", "Sort ideas")
        val pages by setting("pages", "Size of the pages", "fit", Kind.Choice(listOf("fit", "small", "full")))
        var marked: Waypoint? = null
        val view = View({ lore }, { ideas }, { pages }) { shelf ->
            marked = Waypoint("Chest", shelf.at!!, Theme.aqua)
            Minecraft.getInstance().gui.setScreen(null)
        }

        fun open(search: String) {
            if (search.isNotEmpty()) view.search = search
            Stock.tidy()
            // After a command the chat closes first, and would take the screen with it.
            Minecraft.getInstance().let { it.schedule { it.gui.setScreen(StorageScreen(view)) } }
        }
        Menus.skin(this) { menu, inventory, title ->
            val name = title.string
            val page = Stock.page(name)
            if (!inMenus || menu.containerId == view.plain || (page == null && name != "Storage")) return@skin null
            StorageMenu(view, menu, inventory, title, page)
        }
        Stock.changed.listen {
            when (val screen = Minecraft.getInstance().gui.screen()) {
                is StorageMenu -> screen.changed()
                is StorageScreen -> screen.changed()
            }
        }
        Incoming.key.listen { if (key.isNotEmpty() && it == key && Boards.place.inSkyBlock) open("") }
        // The mark has done its work when you open the chest.
        Incoming.usedBlock.listen { at -> if (marked?.at?.closerThan(at, 2.0) == true) marked = null }
        waypoints { if (Boards.place.area == Stock.ISLAND) listOfNotNull(marked) else emptyList() }
        command("find", "all that you own on one screen, and where the words behind it are") { words ->
            open(words)
            ""
        }
        command("calc", "works out a sum such as 3*160+1.2k") { sum ->
            Sums.of(sum)?.let { "§7$sum = §a" + "%,.2f".format(it).removeSuffix(".00") } ?: "§cThat is no sum: $sum"
        }
    }
}
