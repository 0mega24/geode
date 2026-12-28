package dev.omega24.geode.module.menu

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Setting
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Look
import dev.omega24.geode.game.Look.look
import dev.omega24.geode.game.Menus
import dev.omega24.geode.hud.Parts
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
        val card = setting("card", "The dark card behind a menu", true, Kind.Switch) { Parts.hasCard = it }
        Parts.hasCard = card.value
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
        val bagStats by setting(
            "bagStats",
            "Stats and buttons: in a column beside your items, or where the crafting grid was",
            "beside",
            Kind.Choice(listOf("beside", "inside")),
        )
        val craft by switch("craft", "The crafting grid in your inventory, in place of your stats", false)
        val outfits by switch("outfits", "Wardrobe and loadouts as cards, with you in each set")
        val empty = setting("emptySets", "Empty slots of the wardrobe too, each in its place", false, Kind.Switch)
        val view = setting("sets", "Sets and loadouts that show first", "pinned", Kind.Choice(listOf("pinned", "all")))
        val edit by setting(
            "edit",
            "Sets while you change them: one at a time, in columns, as models, or the chest",
            "one",
            Kind.Choice(listOf("one", "columns", "models", "chest")),
        )
        val pen by switch("pen", "A small + on each set opens it to change, in place of the word Edit", false)
        val other by setting("otherSets", "Command that leads from armor to equipment and back", "/loadouts", Kind.Text)
        val pets by setting(
            "pets",
            "Pets as a grid, or as a list with the way to the next level",
            "grid",
            Kind.Choice(listOf("grid", "list", "chest")),
        )
        val tips by switch("shift", "Whole text of a set only while you hold Shift")
        val trees by switch("trees", "Heart of the Mountain and of the Forest with all tiers at once")
        val perks by setting(
            "perks",
            "What a perk does: beside the tree, or at the mouse with the names in the tree or without them",
            "side",
            Kind.Choice(listOf("side", "names", "mouse")),
        )
        val powers by switch("powers", "Powers of your accessories as a list with what they give")
        val minions by switch("minions", "Minions with their storage, one large button and the upgrades beside it")
        val anvil by switch("anvil", "The anvil with what is new on the result")
        val stash by switch("stash", "The stash with the same things together")
        val seen = Outfits()
        val details = setting("details", "Menus with the whole text at the side of the list", "", Kind.Text)
        val rewards by setting(
            "rewards",
            "Rewards of a commission: in the chat when you claim it, or beside the list",
            "chat",
            Kind.Choice(listOf("chat", "beside", "both", "off")),
        )
        val list by setting(
            "itemList",
            "The item list of REI: only where you handle items, or in all menus",
            "items",
            Kind.Choice(listOf("items", "all")),
        )
        val where by switch("where", "Where you have more of the item that you point at")
        val warps by setting("warps", "Warps in your inventory, as you type them behind /warp", WARPS, Kind.Text)
        val links by setting("buttons", "Buttons in your inventory: name = command", BUTTONS, Kind.Text)
        val cursor by switch("cursor", "The mouse stays where it is from one menu to the next")
        val style = Style(
            { panes },
            { sky },
            { shops },
            { lists },
            { outfits },
            { !tips || Minecraft.getInstance().hasShiftDown() },
            { trees },
            { perks },
            { powers },
            { minions },
            { anvil },
            { stash },
            seen,
            details,
            { rewards == "beside" || rewards == "both" },
            { where },
            { craft },
            { bagStats },
            { warps },
            { links },
            view,
            empty,
            { edit },
            { pen },
            { other },
            { pets },
        )

        Menus.skin(this, any = true) { menu, inventory, title ->
            if (look) GeodeMenu(style, menu, inventory, title) else null
        }
        Menus.skinBag(this) { player -> if (bag == "game") null else Bag(style, bag == "light", player) }
        Menus.listBeside(this) { list == "all" || WITH_ITEMS.matches(it) }
        // Before the menu is laid out, which needs what is read here.
        Menus.filled.listen(seen::read)
        val claims = Claims()
        Menus.slotUsed.listen(claims::used)
        Menus.slotUsed.listen { use ->
            if (!WITH_ITEMS.matches(use.menu)) (Minecraft.getInstance().gui.screen() as? GeodeMenu)?.used(use)
        }
        Menus.filled.listen { menu ->
            claims.filled(menu)?.takeIf { rewards == "chat" || rewards == "both" }?.let(Chats::tell)
        }
        Menus.filled.listen { (Minecraft.getInstance().gui.screen() as? GeodeMenu)?.changed() }
        Menus.slotUsed.listen { if (cursor && Boards.place.inSkyBlock) Menus.keepCursor() }
    }

    private companion object {
        const val WARPS = "home, hub, garden, dwarves, forge, crystals, nucleus, nether, dungeon_hub"
        const val BUTTONS = "Craft = /craft, Storage = /storage, Sacks = /sacks, Pets = /pets, " +
            "Loadouts = /loadout, Skills = /skills, HotM = /hotm, HotF = /hotf"

        /** Your inventory, what holds items, and what makes new ones of them. */
        val WITH_ITEMS = Regex(
            """^(?:Crafting|Storage|Ender Chest.*|(?:Large )?Chest|.*Backpack.*|.*Sacks?|.*Accessory Bag|.*Quiver""" +
                """|.*Compactor.*|.*Minion .*|View Stash|Craft Item|Anvil|Reforge.*|Enchant.*|.*Forge.*|.* Recipes?)$""",
        )
    }
}

/** What you chose; read again whenever something is drawn. */
class Style(
    val hidesPanes: () -> Boolean,
    val hasSky: () -> Boolean,
    val hasShops: () -> Boolean,
    val hasLists: () -> Boolean,
    val hasOutfits: () -> Boolean,
    val hasTips: () -> Boolean,
    val hasTrees: () -> Boolean,
    val perks: () -> String,
    val hasPowers: () -> Boolean,
    val hasMinions: () -> Boolean,
    val hasAnvil: () -> Boolean,
    val hasStash: () -> Boolean,
    val outfits: Outfits,
    private val details: Setting<String>,
    val hasRewards: () -> Boolean,
    val hasWhere: () -> Boolean,
    val hasCraft: () -> Boolean,
    val bagStats: () -> String,
    val warps: () -> String,
    val buttons: () -> String,
    val view: Setting<String>,
    val empty: Setting<Boolean>,
    val edit: () -> String,
    val hasPen: () -> Boolean,
    val otherSets: () -> String,
    val pets: () -> String,
) {
    val pins = Pins()
    private val withDetails get() = details.value
        .split(',')
        .map(String::trim)
        .filter(String::isNotEmpty)

    fun hasDetails(kind: String) = kind in withDetails

    fun turnDetails(kind: String) {
        val old = withDetails
        details.value = (if (kind in old) old - kind else old + kind).joinToString(", ")
    }
}
