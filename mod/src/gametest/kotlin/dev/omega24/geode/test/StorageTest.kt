package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Perf
import dev.omega24.geode.core.dataDir
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.Stock
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import kotlin.io.path.exists

/** Pages are remembered for each profile, all stand on one screen, and the open one works as any menu. */
class StorageTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        val sent = ArrayList<String>()
        ClientSendMessageEvents.COMMAND.register { sent += it }
        context.input.resizeWindow(2576, 1415)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(4) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §aYour Island", "Purse: §61,204,551", "Bits: §b26,923")
            fake.chat("§aYou are playing on profile: §eCoconut§b (Co-op)")
            for (slot in 0 until 5) fake.give(slot, gem("ruby", "§9", 3 + slot))
            fake
                .give(
                    12,
                    FakeSkyBlock.item(Items.PRISMARINE_SHARD, "DIVAN_DRILL", "§6Divan's Drill", "§6§lLEGENDARY DRILL"),
                )

            fake.menu("Storage", overview())
            context.waitTicks(3)
            context.takeScreenshot("storage-new")
            check(context.on { Stock.shelves.size } == 7) { "not all pages of the storage menu are known" }

            for (page in 1..4) fake.menu("Ender Chest ($page/4)", page(page))
            for (page in 1..2) fake.menu("Jumbo Backpack (Slot #$page)", page(page + 4))
            fake.menu("Large Gemstone Sack", mapOf(10 to sack("ruby"), 11 to sack("jade")))
            context.waitTicks(3)
            check(context.on { Sacks.count("ROUGH_RUBY_GEM") } == 12_480L) { "the sack was not read" }

            fake.menu("Ender Chest (2/4)", page(2))
            context.waitTicks(3)
            context.takeScreenshot("storage-page")
            speed(context)
            // The first item of the page goes into the first free slot of the inventory, as in any other menu.
            val moved = context.on { slot(9).item.copy() }
            context.click(9)
            context.click(INVENTORY)
            context.waitTicks(4)
            val own = context.on { game ->
                game.player!!
                    .inventory
                    .getItem(9)
                    .copy()
            }
            check(ItemStack.matches(own, moved)) { "$moved should be in the inventory, there is $own" }
            check(context.on { shelf("ender_2").items[0].isEmpty }) { "the page was not read again after the click" }

            // A click on another page asks for it, once.
            sent.clear()
            context.at(40, 45)
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.waitTicks(2)
            check(sent == listOf("enderchest 1")) { "a click on the first page sent $sent" }

            context.at(40, 18)
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.input.typeChars("ruby")
            context.waitTicks(3)
            context.takeScreenshot("storage-search")
            context.input.pressKey(InputConstants.KEY_ESCAPE)
            context.waitTicks(3)
            check(context.on { it.gui.screen() == null }) { "escape did not close the storage" }

            otherProfile(context, fake)

            context.runOnClient<RuntimeException> { Chats.tell(Commands.run("find 3*160+1.2k")) }
            context.waitTicks(3)
            context.takeScreenshot("storage-anywhere")
            context.setScreen { null }

            // Without the module the menu is Hypixel's.
            context.runOnClient<RuntimeException> { Modules.set("storage", false) }
            fake.menu("Ender Chest (2/4)", page(2))
            check(context.on { it.gui.screen()!!.javaClass == ContainerScreen::class.java })
            context.setScreen { null }
            context.runOnClient<RuntimeException> { Modules.set("storage", true) }
        }
    }

    /** The pages of one profile are gone on the other one, and come back from the disk. */
    private fun otherProfile(context: ClientGameTestContext, fake: FakeSkyBlock) {
        val before = context.on { Stock.shelves }
        fake.chat("§aYou are playing on profile: §eApple")
        context.waitTicks(3)
        check(context.on { Stock.profile == "Apple" && Stock.shelves.isEmpty() }) {
            "the pages are those of another profile"
        }
        fake.chat("§aYou are playing on profile: §eCoconut")
        waitFor(context) { Stock.shelves.isNotEmpty() }
        check(dataDir.resolve("stock/Coconut/ender_2.nbt").exists())
        val after = context.on { Stock.shelves }
        check(before.map { it.key } == after.map { it.key }) { "${after.map { it.key }}" }
        before.zip(after).forEach { (a, b) ->
            check(a.items.indices.all { ItemStack.matches(a.items[it], b.items[it]) }) { "${a.key} came back changed" }
        }
    }

    private fun shelf(key: String) = Stock.shelves.first { it.key == key }

    private fun slot(index: Int) =
        (
            net.minecraft.client.Minecraft
                .getInstance()
                .gui
                .screen() as AbstractContainerScreen<*>
        ).menu.slots[index]

    private fun ClientGameTestContext.click(index: Int) {
        val (x, y) = on { slot(index).let { it.x + 8 to it.y + 8 } }
        at(x, y)
        input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
    }

    private fun ClientGameTestContext.at(x: Int, y: Int) {
        input.setCursorPos(x * 4.0, y * 4.0)
        waitTicks(2)
    }

    private fun <T> ClientGameTestContext.on(run: (net.minecraft.client.Minecraft) -> T): T =
        computeOnClient<T, RuntimeException> { run(it) }

    /** All pages in sight, for some seconds. */
    private fun speed(context: ClientGameTestContext) {
        context.waitTicks(40)
        context.runOnClient<RuntimeException> { Perf.restart() }
        val end = System.nanoTime() + 4_000_000_000
        while (System.nanoTime() < end) context.waitTick()
        println(
            context.on {
                "STORAGE %.3f ms a frame, 1 of 100 %.3f".format(Perf.geode.millis(0.5), Perf.geode.millis(0.99))
            },
        )
        check(context.on { Perf.geode.millis(0.5) } < MOST_MS) { "the storage is too slow" }
    }

    private companion object {
        const val MOST_MS = 1.0

        /** The first slot behind the six rows of the menu. */
        const val INVENTORY = 54
    }

    private fun overview() = buildMap {
        for (page in 1..4) {
            val lore = arrayOf("", "§7Also accessible via §e/enderchest $page", "", "§eLeft-click to open!")
            put(8 + page, FakeSkyBlock.item(Items.PAPER, "", "§aEnder Chest Page $page", *lore))
        }
        for (page in 1..3) {
            val lore = arrayOf("§6Jumbo Backpack", "§7This backpack has §a45 §7slots.")
            put(26 + page, FakeSkyBlock.item(Items.PLAYER_HEAD, "", "§aBackpack Slot $page", *lore))
        }
        put(30, FakeSkyBlock.item(Items.GUNPOWDER, "", "§cLocked Backpack Slot 4", "§7Talk to Tia the Fairy"))
    }

    /** The buttons of Hypixel in the first row, and below them a mix that is the same in each run. */
    private fun page(number: Int) = buildMap {
        put(0, FakeSkyBlock.item(Items.BARRIER, "", "§cClose"))
        val things = listOf(
            gem("ruby", "§9", 64),
            gem("jade", "§9", 12),
            gem("opal", "§5", 40),
            FakeSkyBlock.item(Items.EGG, "GOBLIN_EGG", "§9Goblin Egg", "§9§lRARE").copyWithCount(9),
            FakeSkyBlock.item(Items.IRON_INGOT, "REFINED_MITHRIL", "§5Refined Mithril", "§5§lEPIC").copyWithCount(21),
            FakeSkyBlock.item(Items.DIAMOND_SWORD, "ASPECT_OF_THE_END", "§9Aspect of the End", "§9§lRARE SWORD"),
            FakeSkyBlock.item(Items.GOLDEN_APPLE, "TREASURITE", "§6Treasurite", "§6§lLEGENDARY").copyWithCount(3),
        )
        for (slot in 0 until 45) {
            val pick = (slot * 7 + number * 5 + slot / 4) % 11
            if (slot == 0) {
                put(9, things[number % 7])
            } else if (pick < 7) {
                put(9 + slot, things[(pick + number) % 7].copy())
            }
        }
    }

    private fun gem(kind: String, color: String, count: Int) = FakeSkyBlock
        .item(
            if (kind == "ruby") {
                Items.REDSTONE
            } else if (kind == "jade") {
                Items.EMERALD
            } else {
                Items.QUARTZ
            },
            "FLAWLESS_${kind.uppercase()}_GEM",
            "${color}Flawless ${kind.replaceFirstChar { it.uppercase() }} Gemstone",
            "$color§l${if (color == "§5") "EPIC" else "RARE"}",
        ).copyWithCount(count)

    private fun sack(kind: String) = FakeSkyBlock.item(
        Items.PLAYER_HEAD,
        "ROUGH_${kind.uppercase()}_GEM",
        "§a${kind.replaceFirstChar { it.uppercase() }} Gemstones",
        " §fRough: §a12,480",
        " §aFlawed: §a51",
        " §9Fine: §a3",
        "",
        "§7Stored: §e13,040§7/60k",
    )
}
