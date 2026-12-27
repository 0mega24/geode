package dev.omega24.geode.module.menu

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Look.look
import dev.omega24.geode.game.Menus
import net.minecraft.client.Minecraft

/** The menus of Hypixel and your inventory in the look of the rest. The slots stay the real ones. */
class Main : Module() {
    override val page = Page.ITEMS
    override val title = "Menus"
    override val help = "Chests, shops, the SkyBlock menu and your inventory in one look, and how large they are"

    override fun Scope.start() {
        // After InventoryScale of Devonian (GPL-3.0).
        val size by setting(
            "size",
            "GUI scale in menus",
            "game",
            Kind.Choice(listOf("game", "1", "2", "3", "4", "5", "6")),
        ) {
            Minecraft.getInstance().resizeGui()
        }
        look(Look::menuScale) { size.toIntOrNull() }

        val look by switch("look", "Menus as cards")
        val panes by switch("panes", "Leave out the empty glass panes")
        val sky by switch("sky", "The SkyBlock menu as a page")
        val shops by switch("shops", "Shops as a list with prices")
        val lists by switch("lists", "Commissions, slayers, quests and the like as a list with details")
        val bag by setting(
            "inventory",
            "Your inventory, with equipment",
            "dark",
            Kind.Choice(listOf("game", "light", "dark")),
        )
        val craft by switch("craft", "The crafting grid in your inventory, in place of your stats", false)
        val where by switch("where", "Where you have more of the item that you point at")
        val links by setting("buttons", "Buttons in your inventory: name = command", BUTTONS, Kind.Text)
        val cursor by switch("cursor", "The mouse stays where it is from one menu to the next")
        val style = Style({ panes }, { sky }, { shops }, { lists }, { where }, { craft }, { links })

        Menus.skin(this, any = true) { menu, inventory, title ->
            if (look) GeodeMenu(style, menu, inventory, title) else null
        }
        Menus.skinBag(this) { player -> if (bag == "game") null else Bag(style, bag == "light", player) }
        Menus.filled.listen { (Minecraft.getInstance().gui.screen() as? GeodeMenu)?.changed() }
        Menus.slotUsed.listen { if (cursor && Boards.place.inSkyBlock) Menus.keepCursor() }
    }

    private companion object {
        const val BUTTONS = "Craft = /craft, Storage = /storage, Sacks = /sacks, Pets = /pets"
    }
}

/** What you chose; read again whenever something is drawn. */
class Style(
    val hidesPanes: () -> Boolean,
    val hasSky: () -> Boolean,
    val hasShops: () -> Boolean,
    val hasLists: () -> Boolean,
    val hasWhere: () -> Boolean,
    val hasCraft: () -> Boolean,
    val buttons: () -> String,
)
