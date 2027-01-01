package dev.omega24.geode.module.menu

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.ListSetting
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.Setting
import dev.omega24.geode.core.VANILLA
import dev.omega24.geode.data.HypixelValues
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.GeodeTextures
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.PetInfo
import dev.omega24.geode.game.RomanLevels
import dev.omega24.geode.game.ScreenTextReader
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.game.WorldRenderTweaks.look
import dev.omega24.geode.hud.ChatLines
import dev.omega24.geode.hud.Style
import dev.omega24.geode.hud.Theme
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component

/** The menus of Hypixel and your inventory in the look of the rest. The slots stay the real ones. */
class Main : Module() {
    override val title = "Menus"

    override fun Scope.start() {
        // After InventoryScale of Devonian (GPL-3.0).
        val size by setting(
            "size",
            "Menu size",
            VANILLA,
            Kind.Choice(listOf(VANILLA, "1", "2", "3", "4", "5", "6"), OLD),
        ) {
            Minecraft.getInstance().resizeGui()
        }
        look(WorldRenderTweaks::menuScale) { size.toIntOrNull() }

        val look by switch("look", "Menus as cards")
        Style.menus(this, settings)
        val panes by switch("panes", "Hide glass panes")
        val numbers = setting("numbers", "Roman numerals as numbers", true, Kind.Switch) { RomanLevels.isNumber = it }
        RomanLevels.isNumber = numbers.value
        onStop { RomanLevels.isNumber = false }
        val sky by setting(
            "skyLook",
            "SkyBlock menu",
            "you",
            Kind.Choice(listOf("you", "map", "list", VANILLA), OLD),
        ) { (Minecraft.getInstance().gui.screen() as? GeodeMenu)?.changed(isSure = true) }
        val shops by switch("shops", "Shops")
        val lists by switch("lists", "Commissions, slayer and quests")
        val claimKeys by switch("claimKeys", "1 to 4 claim a commission")
        val tips by switch("tips", "How to do a commission")
        val bag by setting(
            "inventory",
            "Inventory",
            "dark",
            Kind.Choice(listOf(VANILLA, "light", "dark"), OLD),
        )
        val bagSide = setting("bagSide", "Inventory side bar", true, Kind.Switch)
        val previewPet by switch("previewPet", "Pet in player preview")
        val previewOver by switch("previewOver", "Held item outside preview frame")
        val craft by switch("craft", "Crafting grid in the inventory", false)
        val outfits by switch("outfits", "Wardrobe and loadouts")
        val empty = setting("emptySets", "Show empty wardrobe slots", false, Kind.Switch)
        val view = setting("sets", "Show first", "pinned", Kind.Choice(listOf("pinned", "all")))
        val edit by setting(
            "edit",
            "Edit sets",
            "one",
            Kind.Choice(listOf("one", "columns", "models", VANILLA), OLD),
        )
        val pen by switch("pen", "+ in place of Edit", false)
        val other by setting("otherSets", "Armor and equipment command", "/loadouts", Kind.Text)
        val pets by setting(
            "pets",
            "Pets",
            "grid",
            Kind.Choice(listOf("grid", "list", VANILLA), OLD),
        )
        val petLevel = setting("petLevel", "Level of a pet or skill past its highest", PetInfo.TRUE, PetInfo.LEVEL)
        val trees by switch("trees", "Whole Heart of the Mountain and Forest")
        val perks by setting(
            "perks",
            "Perk details",
            "side",
            Kind.Choice(listOf("side", "names", "mouse")),
        )
        val powers by switch("powers", "Accessory powers")
        val minions by switch("minions", "Minions")
        val anvil by switch("anvil", "Anvil")
        val stash by switch("stash", "Stash")
        val seen = Outfits()
        val details = setting("details", "Side text in menus", "", ListSetting("", known = Lines.NAMES))
        val rewards by setting(
            "rewards",
            "Claimed rewards",
            "chat",
            Kind.Choice(listOf("chat", "beside", "both", "off")),
        )
        val list by setting(
            "itemList",
            "Item list (REI)",
            "items",
            Kind.Choice(listOf("items", "all")),
        )
        val beside by setting(
            "beside",
            "Right side of the inventory",
            "jumps",
            Kind.Choice(listOf("jumps", "loadouts", "off")),
        )
        val jumps by setting(
            "jumps",
            "Jumps at the right, in this order",
            Jump.ALL,
            ListSetting("", known = Jump.NAMES),
        )
        val links by setting("buttons", "Buttons in the inventory", BUTTONS, ListSetting("Add a button", isPair = true))
        val names by switch("buttonNames", "Names on the buttons", false)
        val strip = setting("strip", "Buttons below the inventory", true, Kind.Switch)
        val drawn = setting("pictures", "Pictures of buttons", "items", Kind.Choice(listOf("items", "drawn"))) {
            GeodeTextures.isDrawn = it == "drawn"
        }
        GeodeTextures.isDrawn = drawn.value == "drawn"
        val fights by switch("fightButtons", "Jumps, loadouts and buttons in dungeons and Kuudra", false)
        val cursor by switch("cursor", "Keep mouse position")
        val style = Style(
            { panes },
            { sky },
            { shops },
            { lists },
            { outfits },
            { trees },
            { perks },
            { powers },
            { minions },
            { anvil },
            { stash },
            seen,
            details,
            { rewards == "beside" || rewards == "both" },
            { craft },
            bagSide,
            { fights || Boards.place.run { !FIGHTS.containsMatchIn("$island $area") } },
            { beside },
            { jumps },
            { links },
            { names },
            strip,
            view,
            empty,
            { edit },
            { pen },
            { other },
            { pets },
            petLevel,
            { claimKeys },
            { tips },
            PlayerPreview({ previewPet }, { previewOver }),
        )

        Menus.skin(this, any = true) { menu, inventory, title ->
            if (look) GeodeMenu(style, menu, inventory, title) else null
        }
        Menus.skinBag(this) { player -> if (bag == VANILLA) null else Bag(style, bag == "light", player) }
        Menus.listBeside(this) { list == "all" || WITH_ITEMS.matches(it) }
        // Before the menu is laid out, which needs what is read here.
        Menus.filled.listen(seen::read)
        Menus.filled.listen { menu -> if (menu.title == "SkyBlock Menu") SeenStats.read(menu.slots) }
        ScreenTextReader.tabRead.listen(SeenStats::read)
        Menus.key.listen { if (claimKeys) Tasks.press(it) }
        Menus.tooltip.listen { tip ->
            if (Menus.title == PastSkill.MENU && tip.lines.isNotEmpty()) {
                PastSkill.of(tip.stack, petLevel.value)?.let {
                    tip.lines[0] = Component.literal(it.title(petLevel.value))
                }
            }
            if (tips && Menus.title == Tasks.MENU) Tasks.tip(tip.stack)?.let { tip.lines += Theme.paint("§b$it") }
        }
        val claims = Claims()
        Menus.slotUsed.listen(claims::used)
        Menus.slotUsed.listen { use ->
            if (!WITH_ITEMS.matches(use.menu)) (Minecraft.getInstance().gui.screen() as? GeodeMenu)?.used(use)
        }
        Menus.filled.listen { menu ->
            val line = claims.filled(menu) ?: return@listen
            ChatLines.drop(ChatLines.commission(line.head))
            if (line.things.isNotEmpty() && (rewards == "chat" || rewards == "both")) Chats.tell(line.component())
        }
        Menus.filled.listen { (Minecraft.getInstance().gui.screen() as? GeodeMenu)?.changed() }
        Menus.slotUsed.listen { if (cursor && Boards.place.inSkyBlock) Menus.keepCursor() }
    }

    private companion object {
        val OLD = mapOf("game" to VANILLA, "chest" to VANILLA)
        const val BUTTONS = "Craft = /craft, Storage = /storage, Sacks = /sacks, Pets = /pets, " +
            "Loadouts = /loadout, Skills = /skills, HotM = /hotm, HotF = /hotf"

        /** Where a click on a button would cost you the fight. */
        val FIGHTS by HypixelValues.pattern("menus.no_buttons")

        /** Your inventory, what holds items, and what makes new ones of them. */
        val WITH_ITEMS by HypixelValues.pattern("menus.with_items")
    }
}

/** What you chose; read again whenever something is drawn. */
class Style(
    val hidesPanes: () -> Boolean,
    val sky: () -> String,
    val hasShops: () -> Boolean,
    val hasLists: () -> Boolean,
    val hasOutfits: () -> Boolean,
    val hasTrees: () -> Boolean,
    val perks: () -> String,
    val hasPowers: () -> Boolean,
    val hasMinions: () -> Boolean,
    val hasAnvil: () -> Boolean,
    val hasStash: () -> Boolean,
    val outfits: Outfits,
    private val details: Setting<String>,
    val hasRewards: () -> Boolean,
    val hasCraft: () -> Boolean,
    val bagSide: Setting<Boolean>,
    val hasQuick: () -> Boolean,
    val beside: () -> String,
    val jumps: () -> String,
    val buttons: () -> String,
    val hasNames: () -> Boolean,
    val strip: Setting<Boolean>,
    val view: Setting<String>,
    val empty: Setting<Boolean>,
    val edit: () -> String,
    val hasPen: () -> Boolean,
    val otherSets: () -> String,
    val pets: () -> String,
    val petLevel: Setting<String>,
    val hasClaimKeys: () -> Boolean,
    val hasTips: () -> Boolean,
    val preview: PlayerPreview,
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
