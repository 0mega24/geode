package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.game.Kept
import dev.omega24.geode.game.Press
import dev.omega24.geode.game.ProfileFile
import dev.omega24.geode.game.plainName
import dev.omega24.geode.mixin.MenuSizeAccessor
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.input.MouseButtonInfo
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.ItemLike

/** Menus of the server and the inventory in our look. A click must reach the slot that it reached before. */
class StyleTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        context.input.resizeWindow(1920, 1056)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bVillage", "Purse: §6336,742", "Bits: §b26,923")
            fake
                .tab(
                    "Area: §bHub",
                    "Profile: §aApple",
                    " ",
                    "§6§lStats:",
                    *STATS,
                    " ",
                    "§6§lPet:",
                    " §7[Lvl 100] §6Bal",
                    " §b§lMAX LEVEL",
                )
            OWN.forEach(fake::give)
            fake.select(0)
            context.waitTicks(5)
            skyBlockMenu(context, fake)
            late(context, fake)
            shop(context, fake)
            commissions(context, fake)
            wardrobe(context, fake)
            tree(context, fake)
            picks(context, fake)
            carry(context, fake)
            bag(context, fake)
            Fits.checkScreens()
        }
    }

    private fun skyBlockMenu(context: ClientGameTestContext, fake: FakeSkyBlock) {
        val pane = item(Items.STAINED_GLASS_PANE.black(), "", " ")
        fake.menu("SkyBlock Menu", (0..53).associateWith { SKY[it] ?: pane })
        context.waitTicks(5)
        hover(context, 30)
        context.shot("style-skyblock-menu")
        speed(context, "SKYBLOCK MENU", 0.6)
        for (look in listOf("map", "list", "you")) {
            context.runOnClient<RuntimeException> { Commands.run("menu skyLook $look") }
            context.waitTicks(2)
            if (look != "you") context.shot("style-skyblock-menu-$look")
        }
        context.runOnClient<RuntimeException> { Commands.run("menu pictures drawn") }
        fake.menu("SkyBlock Menu", (0..53).associateWith { SKY[it] ?: pane })
        context.waitTicks(5)
        context.shot("style-skyblock-menu-drawn")
        context.runOnClient<RuntimeException> { Commands.run("menu pictures reset") }
        fake.menu("SkyBlock Menu", (0..53).associateWith { SKY[it] ?: pane })
        context.waitTicks(5)
        // The right edge of the button "Bags", far from its picture.
        context.runOnClient<RuntimeException> { game ->
            val screen = game.gui.screen() as AbstractContainerScreen<*>
            check(screen.menu.slots.count { it.x > -100 } == SKY.size - 1) { "slots are missing" }
        }
        hover(context, 29, 95.0)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(3)
        context.runOnClient<RuntimeException> { game ->
            val taken = game.player!!.containerMenu.carried
            check(taken.plainName == "Your Bags") { "the click on Bags reached ${taken.plainName}" }
        }
        // The next menu would come as here: the server closes this one with the item still on the mouse.
        fake.closeMenu()
        context.waitTicks(3)
    }

    /** Between two menus there is never an empty one, and what you pressed stays in its place. */
    private fun late(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun menu(name: String) = (0..53).associateWith { SKY[it] ?: item(Items.PAPER, "", "$name $it") }
        val seen = ArrayList<String>()

        fun look() = context.runOnClient<RuntimeException> { game ->
            val screen = game.gui.screen() as? AbstractContainerScreen<*>
            val items = screen
                ?.menu
                ?.slots
                ?.take(54)
                ?.count { !it.item.isEmpty } ?: 0
            seen += "${screen?.title?.string} ${if (items == 0) "empty" else "full"}"
        }
        fake.menu("SkyBlock Menu", menu("a"))
        context.waitTicks(3)
        hover(context, 29)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        fake.lateMenu("Your Bags", menu("b"), 3, ::look)
        fake.closeMenu()
        context.waitTicks(3)
        check(seen.distinct() == listOf("SkyBlock Menu full", "Your Bags full")) { "you saw $seen" }
    }

    private fun shop(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fake.menu(
            "Gemstone Trader",
            mapOf(
                10 to offer(Items.DYE.green(), "§aDrill Fuel", "25,000"),
                11 to offer(Items.COMPASS, "§9Wishing Compass", "50,000", "WISHING_COMPASS"),
                12 to offer(Items.TRIPWIRE_HOOK, "§aJungle Key", "120,000"),
                13 to offer(Items.BARREL, "§5Oil Barrel", "18,000"),
                14 to offer(Items.IRON_BLOCK, "§5Superlite Motor", "850,000"),
                15 to offer(Items.FISHING_ROD, "§aGrappling Hook", "5,000"),
                49 to item(Items.HOPPER, "", "§aSell Item", "§7Click items in your inventory to sell"),
            ),
        )
        context.waitTicks(5)
        hover(context, 11, 80.0)
        context.shot("style-shop")
        fake.closeMenu()
        context.waitTicks(3)
    }

    private fun commissions(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun commission(name: String, vararg end: String) =
            item(Items.WRITABLE_BOOK, "", name, "§7Commissions are tasks", "", *end)
        val pane = item(Items.STAINED_GLASS_PANE.black(), "", " ")
        fake.menu(
            "Commissions",
            (0..35).associateWith { pane } +
                mapOf(
                    11 to commission("§aCommission #1", "§a§lCOMPLETED", "", "§eClick to claim rewards!"),
                    12 to commission("§6Commission #2 §e§lNEW", "§9Progress", "§b0%"),
                    14 to commission("§6Commission #3", "§9Progress", "§b40%"),
                    15 to item(Items.DIAMOND_PICKAXE, "", "§aMining LX", "§7Max Skill level reached!"),
                    22 to item(Items.WOOL.lime(), "", "§aSlot 2", "§aSlot 2: Equipped"),
                    23 to item(Items.PAPER, "", "§cMilestone", "§cLocked"),
                    31 to item(Items.BARRIER, "", "§cClose"),
                ),
            4,
        )
        context.waitTicks(5)
        // The right end of the row: all of it takes the click.
        hover(context, 12, 150.0)
        context.shot("style-commissions")
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(3)
        context.runOnClient<RuntimeException> { game ->
            val taken = game.player!!.containerMenu.carried
            check("Commission #2" in taken.plainName) { "the click on a commission reached ${taken.plainName}" }
        }
        fake.closeMenu()
        context.waitTicks(3)
        claim(context, fake)
    }

    /** The rewards are told once the server has put the next commission in the place of the one you claimed. */
    private fun claim(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun menu(vararg end: String) = fake.menu(
            "Commissions",
            mapOf(11 to item(Items.WRITABLE_BOOK, "", "§aCommission #1", "§7Tasks", "", "§9Titanium", *end)),
            4,
        )
        val heard = mutableListOf<String>()
        ClientReceiveMessageEvents.GAME.register { text, _ -> heard += text.string }
        menu("§7Mine 10", "", "§9Rewards", "§7- §a1,000 Mithril Powder", "", "§eClick to claim rewards!")
        context.waitTicks(3)
        hover(context, 11)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(3)

        fun told() = heard.count { "Titanium: 1,000 Mithril Powder" in it }
        check(told() == 0) { "told before the server answered" }
        menu("§7Mine 20", "", "§9Progress", "§b0%")
        context.waitTicks(3)
        check(told() == 1) { "the rewards were not told: $heard" }
        fake.closeMenu()
        context.waitTicks(3)
    }

    private fun wardrobe(context: ClientGameTestContext, fake: FakeSkyBlock) {
        val worn = listOf(Items.DIAMOND_HELMET, Items.GOLDEN_CHESTPLATE, Items.IRON_LEGGINGS, Items.DIAMOND_BOOTS)

        fun page(number: Int) = fake.menu(
            "($number/2) Armor Sets",
            (0..35).associateWith { item(worn[it / 9], "", "§5Piece $it") } +
                (0..8).associate { 36 + it to item(Items.DYE.gray(), "", "§aSlot ${it + 1}: Ready") } +
                mapOf(
                    38 to item(Items.DYE.lime(), "", "§aSlot 3: Equipped"),
                    45 to item(Items.ARROW, "", "§aPrevious Page"),
                    53 to item(Items.ARROW, "", "§aNext Page"),
                ),
        )

        fun click(slot: Int, down: Double, wanted: String) {
            hover(context, slot, 30.0, down)
            context.shot("style-wardrobe-$slot")
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.waitTicks(3)
            context.runOnClient<RuntimeException> { game ->
                val taken = game.player!!
                    .containerMenu.carried.plainName
                check(taken == wanted) { "the click on a set reached $taken" }
            }
            fake.closeMenu()
            context.waitTicks(3)
        }
        page(1)
        context.waitTicks(3)
        speed(context, "WARDROBE", 1.0)
        click(41, 40.0, "Slot 6: Ready")
        // The first page is remembered and stands above the second one; a click on it turns the page.
        page(2)
        context.waitTicks(3)
        click(41, -40.0, "Previous Page")
        page(1)
        context.waitTicks(3)
        pinned(context)
        fake.closeMenu()
        context.waitTicks(3)
        // Another page stays in its place, and its key turns to it.
        page(2)
        context.waitTicks(3)
        context.input.pressKey(InputConstants.KEY_1)
        context.waitTicks(3)
        check(carried(context) == "Previous Page") { "the key of a set on page 1 took ${carried(context)}" }
        fake.closeMenu()
        context.waitTicks(3)
        page(1)
        context.waitTicks(3)
        edited(context)
        fake.closeMenu()
        context.waitTicks(3)
    }

    private fun carried(context: ClientGameTestContext) = context.computeOnClient<String, RuntimeException> {
        val stack = it.player!!.containerMenu.carried
        if (stack.isEmpty) "" else stack.plainName
    }

    /** A click on the dot of the fourth set pins it. Then it is the first one, for the key as well. */
    private fun pinned(context: ClientGameTestContext) {
        val width = context.computeOnClient<Double, RuntimeException> { game ->
            val slots = (game.gui.screen() as AbstractContainerScreen<*>).menu.slots
            (slots[40].x - slots[39].x).toDouble()
        }
        hover(context, 39, width - 8, 5.0)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(3)
        check(carried(context).isEmpty()) { "the dot took ${carried(context)}" }
        context.shot("style-wardrobe-pinned")
        context.input.pressKey(InputConstants.KEY_1)
        context.waitTicks(3)
        check(carried(context) == "Slot 4: Ready") { "the first pinned set is ${carried(context)}" }
    }

    /** The slots of the set that is open are the real ones, and a name is typed in its place. */
    private fun edited(context: ClientGameTestContext) {
        fun click(right: Double, top: Double) {
            context.runOnClient<RuntimeException> { game ->
                val screen = game.gui.screen() as AbstractContainerScreen<*>
                val at = field(screen, "leftPos") + right to field(screen, "topPos") + top
                val click = MouseButtonEvent(at.first, at.second, MouseButtonInfo(1, 0))
                screen.mouseClicked(click, false)
                screen.mouseReleased(click)
            }
            context.waitTicks(3)
        }

        fun width() = context.computeOnClient<Double, RuntimeException> {
            field(it.gui.screen() as AbstractContainerScreen<*>, "imageWidth").toDouble()
        }
        click(width() - 20, 10.0)
        // The third line of the list, then "Rename" on its card.
        click(60.0, 20.0 + 2 * 19 + 5)
        click(width() - 30, 50.0)
        repeat(20) { context.input.pressKey(InputConstants.KEY_BACKSPACE) }
        context.input.typeChars("Eel")
        context.input.pressKey(InputConstants.KEY_RETURN)
        context.waitTicks(3)
        context.shot("style-wardrobe-edit")
        val saved = context.computeOnClient<String, RuntimeException> { ProfileFile("sets.json").json.toString() }
        check(""""3":{"name":"Eel"}""" in saved && """"4":{"pin":true}""" in saved) { saved }
        hover(context, 2)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(3)
        check(carried(context) == "Piece 2") { "the helmet of the third set is ${carried(context)}" }
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(3)
        context.runOnClient<RuntimeException> { ProfileFile("sets.json").change { remove("Armor Sets") } }
    }

    private fun tree(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun tiers(top: Int) = fake.menu(
            "Heart of the Mountain",
            (0..4).associate { it * 9 to item(Items.STAINED_GLASS_PANE.lime(), "", "§aTier ${top - it}") } +
                (0..4).associate {
                    val text = arrayOf("§7Level 1§8/50", "", "§7Cost", "§228 Mithril Powder", "", "§aENABLED")
                    it * 9 + 4 to item(Items.EMERALD, "", "§aMining Fortune ${top - it}", *text)
                } +
                mapOf(
                    8 to item(Items.ARROW, "", "§aScroll Up"),
                    49 to item(Items.DIAMOND, "", "§5Heart of the Mountain", "§7Mithril Powder: §2300,000"),
                    53 to item(Items.ARROW, "", "§aScroll Down"),
                ),
        )

        fun click(slot: Int, down: Double, wanted: String) {
            hover(context, slot, 8.0, down)
            context.shot("style-tree-$slot-$down")
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.waitTicks(3)
            context.runOnClient<RuntimeException> { game ->
                val taken = game.player!!
                    .containerMenu.carried.plainName
                check(taken == wanted) { "the click on a perk reached $taken" }
            }
            fake.closeMenu()
            context.waitTicks(3)
        }
        // Tiers that were never seen are one click away as well.
        tiers(5)
        context.waitTicks(3)
        click(4, -40.0, "Scroll Up")
        tiers(10)
        context.waitTicks(3)
        speed(context, "TREE", 1.0)
        click(13, 8.0, "Mining Fortune 9")
        // One notch of the wheel is one click on the arrow.
        tiers(10)
        context.waitTicks(3)
        hover(context, 13)
        context.input.scroll(-1.0)
        context.waitTicks(3)
        check(carried(context) == "Scroll Down") { "the wheel reached ${carried(context)}" }
        fake.closeMenu()
        context.waitTicks(3)
        tiers(10)
        context.waitTicks(3)
        click(40, 40.0, "Scroll Down")
        // The button beside the card.
        tiers(10)
        context.waitTicks(3)
        click(53, 8.0, "Scroll Down")
    }

    /** The key on a slot of the bag and on the second one of the hotbar; then a shift click swaps them, and back. */
    private fun pair(context: ClientGameTestContext) {
        fun item(
            slot: Int,
        ) = context.computeOnClient<Any, RuntimeException> {
            it.player!!
                .inventory
                .getItem(slot)
                .item
        }
        val before = item(1)
        for (slot in listOf(10, 37)) {
            hover(context, slot)
            context.input.pressKey(InputConstants.KEY_B)
        }
        context.waitTicks(2)
        context.shot("style-pair")

        fun swap(slot: Int) {
            hover(context, slot)
            // A click of the test input never has Shift in it.
            context.runOnClient<RuntimeException> { game ->
                val mouse = game.mouseHandler
                val scale = game.window.guiScale.toDouble()
                val click = MouseButtonEvent(mouse.xpos() / scale, mouse.ypos() / scale, MouseButtonInfo(1, 1))
                Press.begin()
                game.gui.screen()!!.mouseClicked(click, false)
                game.gui.screen()!!.mouseReleased(click)
                Press.end()
            }
            context.waitTicks(3)
        }
        swap(10)
        check(item(1) == Items.COMPASS && item(10) == before) { "the pair did not swap: ${item(1)}, ${item(10)}" }
        swap(37)
        check(item(10) == Items.COMPASS && item(1) == before) { "it did not swap back: ${item(10)}, ${item(1)}" }
        // The key on one of them ends it.
        context.input.pressKey(InputConstants.KEY_B)
        context.waitTicks(2)
        check(Kept.partner(10) == null) { "it is still a pair" }
    }

    /** The number keys pick a pet. */
    private fun picks(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun pets(page: Int) = fake.menu(
            "($page/2) Pets",
            mapOf(
                10 to item(Items.BONE, "PET", "§7[Lvl 100] §6Bal", "", "§cClick to despawn!"),
                12 to item(Items.EGG, "PET", "§7[Lvl 90] §6Bee", "", "§eClick to summon!"),
                53 to item(Items.ARROW, "", "§aNext Page"),
            ),
        )

        fun press(key: Int, wanted: String) {
            pets(1)
            context.waitTicks(3)
            context.input.pressKey(key)
            context.waitTicks(3)
            context.runOnClient<RuntimeException> { game ->
                val taken = game.player!!
                    .containerMenu.carried
                check(if (wanted.isEmpty()) taken.isEmpty else wanted in taken.plainName) { "a key took $taken" }
            }
            fake.closeMenu()
            context.waitTicks(3)
        }
        press(InputConstants.KEY_2, "Bee")
        press(InputConstants.KEY_RIGHT, "Next Page")
        press(InputConstants.KEY_BACKSPACE, "Bal")
        // It is out already, and a click would put it away.
        press(InputConstants.KEY_1, "")
    }

    /** The minion and the stash: the large button and a stack that stands for many must be the real slots. */
    private fun carry(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun click(slot: Int, right: Double, wanted: String) {
            hover(context, slot, right)
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.waitTicks(3)
            context.runOnClient<RuntimeException> { game ->
                val taken = game.player!!.containerMenu.carried
                check(taken.plainName == wanted) { "the click reached ${taken.plainName}, not $wanted" }
            }
            fake.closeMenu()
            context.waitTicks(3)
        }
        fake.menu(
            "Cow Minion X",
            mapOf(
                4 to item(Items.LEATHER, "", "§aCow Minion X", "§7Time Between Actions: §a13.6s"),
                19 to item(Items.LAVA_BUCKET, "", "§5Enchanted Lava Bucket", "§7Minion Fuel"),
                21 to item(Items.LEATHER, "", "§fLeather").copyWithCount(64),
                48 to item(Items.CHEST, "", "§aCollect All"),
                50 to item(Items.DIAMOND, "", "§aQuick-Upgrade Minion", "§cYou need §6348 §cmore", "§cLeather."),
            ),
        )
        context.waitTicks(5)
        context.shot("style-minion")
        click(48, 60.0, "Collect All")

        fun trap(name: String) = item(Items.PAPER, "", name)
        fake.menu(
            "View Stash",
            mapOf(0 to trap("§6Trap"), 1 to trap("§6Trap"), 2 to trap("§aRope"), 12 to trap("§aFill Inventory")),
        )
        context.waitTicks(5)
        context.shot("style-stash")
        click(0, 120.0, "Trap")
    }

    private fun bag(context: ClientGameTestContext, fake: FakeSkyBlock) {
        fun set(icon: ItemLike, name: String, isWorn: Boolean = false) = item(
            icon,
            "",
            name,
            "Helmet: Some Helmet",
            "Pet: [Lvl 100] Bal",
            if (isWorn) "Equipped" else "Left-click to equip!",
        )
        val sets = mapOf(
            14 to set(Items.DIAMOND_PICKAXE, "Mining", isWorn = true),
            15 to set(Items.DIAMOND_SWORD, "Combat"),
            16 to set(Items.GOLDEN_HOE, "A loadout with a very long name"),
            23 to set(Items.FISHING_ROD, "Fishing"),
        )
        fake.menu("(1/3) Loadouts", sets)
        context.waitTicks(3)
        fake.closeMenu()
        context.waitTicks(3)
        context.input.pressKey { it.keyInventory }
        context.waitTicks(5)
        hover(context, 9)
        context.shot("style-inventory")
        fold(context)
        speed(context, "INVENTORY", 0.6)
        val sent = mutableListOf<String>()
        ClientSendMessageEvents.ALLOW_COMMAND.register { line -> false.also { sent += line } }
        // The second loadout is where the crafting was, the first button below the hotbar.
        hover(context, 9, right = 116.0, down = -50.0)
        context.shot("style-inventory-loadout")
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(3)
        Thread.sleep(300)
        hover(context, 9, right = 8.0, down = 98.0)
        context.shot("style-inventory-button")
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(3)
        check(sent == listOf("loadout", "craft")) { "the buttons sent $sent" }
        aim(context, fake, sets)
        context.input.pressKey { it.keyInventory }
        context.waitTicks(5)
        // The first slot of the bag: the real item must be in the hand after a click.
        hover(context, 9)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(3)
        context.runOnClient<RuntimeException> { game ->
            check(
                game.player!!
                    .containerMenu.carried.item == Items.COMPASS,
            ) { "the click took something else" }
        }
        // Another slot, or it counts as a double click.
        hover(context, 10)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(3)
        context.runOnClient<RuntimeException> { game ->
            check(
                game.player!!
                    .inventory
                    .getItem(10)
                    .item == Items.COMPASS,
            ) { "it was not put down" }
        }
        // What lay there is on the mouse now.
        hover(context, 9)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(3)
        pair(context)
        context.setScreen { null }
        context.waitTicks(3)
        for ((name, command) in listOf(
            "no-strip" to "strip off",
            "folded" to "bagSide off",
            "light" to "inventory light",
        )) {
            context.runOnClient<RuntimeException> { Commands.run("menu $command") }
            context.input.pressKey { it.keyInventory }
            context.waitTicks(5)
            context.shot("style-inventory-$name")
            context.setScreen { null }
        }
        listOf("strip", "bagSide", "inventory").forEach { name ->
            context.runOnClient<RuntimeException> { Commands.run("menu $name reset") }
        }
        context.runOnClient<RuntimeException> { Commands.run("menu craft on") }
        context.input.pressKey { it.keyInventory }
        context.waitTicks(5)
        context.shot("style-inventory-craft")
        context.setScreen { null }
        context.runOnClient<RuntimeException> { Commands.run("menu craft reset") }
        // In a fight there is nothing to click by mistake.
        sent.clear()
        fake.sidebar(" §7⏣ §cKuudra's Hollow §8(T1)", "Purse: §61,204,551")
        context.waitTicks(5)
        context.input.pressKey { it.keyInventory }
        context.waitTicks(5)
        hover(context, 9, right = 8.0, down = 98.0)
        context.shot("style-inventory-fight")
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.waitTicks(3)
        check(sent.isEmpty()) { "a button in a fight sent $sent" }
    }

    /** Folding makes the next screen while this one is open; the slots must not wander down. */
    private fun fold(context: ClientGameTestContext) {
        fun places() = context.computeOnClient<List<Pair<Int, Int>>, RuntimeException> { game ->
            game.player!!
                .inventoryMenu.slots
                .map { it.x to it.y }
        }
        val before = places()
        repeat(4) {
            context.runOnClient<RuntimeException> { it.gui.setScreen(InventoryScreen(it.player!!)) }
            context.waitTick()
        }
        check(places() == before) { "the slots moved from $before to ${places()}" }
    }

    /** After a click on a loadout in the inventory the mouse stands on it in the menu, or on the way to its page. */
    private fun aim(context: ClientGameTestContext, fake: FakeSkyBlock, sets: Map<Int, ItemStack>) {
        fun slotUnder(title: String): Int? {
            val arrows = listOf(44 to "§aNext Page", 17 to "§aPrevious Page").associate { (slot, name) ->
                slot to item(Items.ARROW, "", name)
            }
            fake.menu(title, sets + arrows)
            context.waitTicks(5)
            context.shot("style-aim-${title.substring(1, 2)}")
            return context.computeOnClient<Int?, RuntimeException> {
                ((it.gui.screen() as AbstractContainerScreen<*>) as MenuSizeAccessor).`geode$pointed`()?.index
            }
        }
        check(slotUnder("(1/3) Loadouts") == 15) { "the mouse is not on the loadout" }
        check(slotUnder("(2/3) Loadouts") == 17) { "the mouse is not on the way back" }
        fake.closeMenu()
        context.waitTicks(3)
    }

    private fun hover(context: ClientGameTestContext, slot: Int, right: Double = 8.0, down: Double = 8.0) =
        context.hover(slot, right, down)

    private companion object {
        val STATS = arrayOf(
            " Speed: §f✦363",
            " Strength: §c❁370",
            " Crit Chance: §9☣171",
            " Crit Damage: §9☠277",
            " Attack Speed: §e⚔40",
        )

        fun offer(base: ItemLike, name: String, coins: String, id: String = "") =
            item(base, id, name, "", "§7Cost", "§6$coins Coins", "", "§eClick to trade!", "§eRight-click for more!")

        val OWN: Map<Int, ItemStack> by lazy {
            mapOf(
                0 to item(Items.DIAMOND_SWORD, "ASPECT_OF_THE_DRAGON", "§6Dragon Sword", "§6§lLEGENDARY SWORD"),
                1 to item(Items.PRISMARINE_SHARD, "DIVAN_DRILL", "§dDivan's Drill", "§d§lMYTHIC DRILL"),
                9 to item(Items.COMPASS, "WISHING_COMPASS", "§9Wishing Compass", "§9§lRARE").copyWithCount(3),
                12 to item(Items.TRIPWIRE_HOOK, "JUNGLE_KEY", "§aJungle Key", "§a§lUNCOMMON").copyWithCount(2),
                22 to item(Items.EMERALD, "FINE_JADE_GEM", "§9Fine Jade", "§9§lRARE GEMSTONE").copyWithCount(41),
                30 to item(Items.GOLDEN_APPLE, "GOLDEN_APPLE", "§5Apple", "§5§lEPIC").copyWithCount(16),
                36 to item(Items.DIAMOND_BOOTS, "B", "§6Boots", "§6§lLEGENDARY BOOTS"),
                37 to item(Items.DIAMOND_LEGGINGS, "L", "§6Leggings", "§6§lLEGENDARY LEGGINGS"),
                38 to item(Items.DIAMOND_CHESTPLATE, "C", "§6Chestplate", "§6§lLEGENDARY CHESTPLATE"),
                39 to item(Items.DIAMOND_HELMET, "H", "§6Helmet", "§6§lLEGENDARY HELMET"),
            )
        }

        /** The menu as it was recorded, without most of the text. */
        val SEEN = arrayOf(
            "  §f✦ Speed 349.9",
            "  §c❁ Strength 362.75",
            "  §a❈ Defense 320",
            "  §9☠ Crit Damage 489.31%",
            "  §9☣ Crit Chance 80.5%",
            "  §c❤ Health 2,150",
            "  §b✎ Intelligence 748",
            "§8and more...",
        )
        val SKY: Map<Int, ItemStack> by lazy {
            mapOf(
                13 to item(Items.PLAYER_HEAD, "", "§aStats & Equipment", *SEEN),
                19 to item(Items.DIAMOND_SWORD, "", "§aYour Skills", "§632.2 Skill Avg. §8(non-cosmetic)"),
                20 to item(Items.PAINTING, "", "§aCollections", "§7Collections Unlocked: §e81.3%", "      §e74§6/§e91"),
                21 to item(Items.BOOK, "", "§aRecipe Book", "§7Recipes Unlocked: §e71.1%", "       §e786§6/§e1.1k"),
                22 to item(
                    Items.PLAYER_HEAD,
                    "",
                    "§aSkyBlock Leveling",
                    "§7Your SkyBlock Level: §8[§b151§8]",
                    "",
                    "§7Progress to Level 152:",
                    "      §b52§3/§b100 §bXP",
                ),
                23 to item(Items.WRITABLE_BOOK, "", "§aQuests & Chapters", "§7Each island"),
                24 to item(
                    Items.CLOCK,
                    "",
                    "§aCalendar and Events",
                    "§7Next Event: §e447th Election Booth Opens",
                    "§7Starting in: §e18h 10m 10s",
                ),
                29 to item(Items.BUNDLE, "", "§aYour Bags", "§7Different bags"),
                30 to item(Items.BONE, "", "§aPets", "§7Selected pet: §6Sheep", "", "§eClick to view!"),
                31 to item(Items.CRAFTING_TABLE, "", "§aCrafting Table", "§7Opens the crafting grid."),
                32 to item(Items.BARREL, "", "§aLoadouts", "§7View and edit"),
                33 to item(Items.PLAYER_HEAD, "", "§aPersonal Bank", "§7Interest in: §b19 Hours"),
                45 to item(Items.PLAYER_HEAD, "", "§cAdvent Calendar 2026", "§7Unlock cool rewards"),
                47 to item(Items.ENDER_EYE, "", "§bFast Travel", "§eRight-click to warp home!"),
                48 to item(Items.NAME_TAG, "", "§aProfile Management", "§7Playing on: §aApple"),
                49 to item(Items.BARRIER, "", "§cClose"),
                50 to item(Items.REDSTONE_TORCH, "", "§aSettings", "§7View and edit"),
                51 to item(Items.COOKIE, "", "§6Booster Cookie", "§7Status: §cNot active!"),
            )
        }
    }
}
