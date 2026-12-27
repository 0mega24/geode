package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Goal
import dev.omega24.geode.game.Goals
import dev.omega24.geode.game.Owned
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.Stock
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** From "what does it need" over a goal to taking the parts out of the sacks, with one command for each click. */
class CraftTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        writeItemData()
        val sent = ArrayList<String>()
        ClientSendMessageEvents.COMMAND.register { sent += it }
        context.input.resizeWindow(2576, 1415)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(4) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            context.runOnClient<RuntimeException> { listOf("recipes off", "recipes on").forEach(Commands::run) }
            waitFor(context) { SkyItems.catalog != null }
            fake.sidebar(" §7⏣ §aYour Island", "Purse: §61,204,551", "Bits: §b26,923")
            fake.tab("§b§lInfo", "Area: §bPrivate Island", "")
            fake.chat("§aYou are playing on profile: §eMango")
            context.waitTicks(25)
            fake.give(0, item("ENCHANTED_DIAMOND", Items.DIAMOND, "§aEnchanted Diamond", 1))
            fake.menu("Large Enchanted Sack", mapOf(10 to item("ENCHANTED_EYE_OF_ENDER", "§7Stored: §e40§7/20k")))
            fake.menu("Ender Chest (1/9)", mapOf(9 to eyes(8)))
            context.waitTicks(3)
            context.setScreen { null }
            chest(context, fake, world)

            // Two swords take 64 eyes: 40 in the sack, 8 in the ender chest, 20 in a chest on the island.
            run(context, "craft 2 Aspect of the End")
            context.takeScreenshot("craft")
            check(context.on { Owned.count("ENCHANTED_EYE_OF_ENDER") } == 68L) {
                "eyes: ${Owned.places("ENCHANTED_EYE_OF_ENDER").map { "${it.name} ${it.count}" }}"
            }
            context.click(440, 249)
            check(context.on { Goals.all } == listOf(Goal("Aspect of the End", 2))) { "the goals are ${Goals.all}" }
            context.takeScreenshot("craft-goal")
            context.setScreen { null }

            run(context, "pull")
            context.takeScreenshot("pull")
            sent.clear()
            context.click(180, 137)
            check(sent == listOf("gfs ENCHANTED_EYE_OF_ENDER 40")) { "a click on the first item sent $sent" }
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT)
            fake.chat("§aMoved §r§e24 Enchanted Eye of Ender§r§a from your Sacks to your inventory.")
            context.waitTicks(3)
            check(Sacks.count("ENCHANTED_EYE_OF_ENDER") == 16L) { "${Sacks.count("ENCHANTED_EYE_OF_ENDER")} are left" }
            context.setScreen { null }
            context.waitTicks(5)
            context.takeScreenshot("sacks-hud")

            // The key works on any item that you point at.
            context.input.pressKey { it.keyInventory }
            context.waitTicks(5)
            context.input.setCursorPos(1000.0, 975.0)
            context.waitTicks(2)
            context.input.pressKey(InputConstants.KEY_C)
            context.waitTicks(5)
            context.takeScreenshot("craft-key")
            context.setScreen { null }
            if (System.getProperty("geode.neu") != null) {
                run(context, "craft 3 Large Gemstone Sack")
                context.takeScreenshot("craft-deep")
                context.setScreen { null }
            }
            run(context, "goals remove Aspect of the End")
        }
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
        context.input.resizeWindow(1920, 1056)
    }

    /** Opens a real chest with twenty eyes in it, as you would on your island. */
    private fun chest(
        context: ClientGameTestContext,
        fake: FakeSkyBlock,
        world: net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext,
    ) {
        world.server.runCommand("execute as @p at @s run tp @s ~ ~ ~ 0 25")
        world.server.runCommand("execute at @p run setblock ~ ~ ~2 minecraft:chest")
        fake.fillChest(eyes(20))
        context.waitTicks(5)
        context.input.pressKey { it.keyUse }
        waitFor(context) { Stock.shelves.any { it.at != null } }
        context.setScreen { null }
        context.waitTicks(3)
    }

    private fun run(context: ClientGameTestContext, line: String) {
        val answer = context.on { Commands.run(line) }
        check(!answer.startsWith("§c")) { "$line: $answer" }
        context.waitTicks(5)
    }

    private fun eyes(count: Int) = item("ENCHANTED_EYE_OF_ENDER").copyWithCount(count)

    private fun item(id: String, vararg lore: String) =
        FakeSkyBlock.item(Items.ENDER_EYE, id, "§aEnchanted Eye of Ender", *lore)

    private fun item(id: String, base: net.minecraft.world.level.ItemLike, name: String, count: Int): ItemStack =
        FakeSkyBlock.item(base, id, name).copyWithCount(count)

    private fun ClientGameTestContext.click(x: Int, y: Int) {
        input.setCursorPos(x * 4.0, y * 4.0)
        waitTicks(2)
        input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        waitTicks(3)
    }

    private fun <T> ClientGameTestContext.on(run: (Minecraft) -> T): T =
        computeOnClient<T, RuntimeException> { run(it) }
}
