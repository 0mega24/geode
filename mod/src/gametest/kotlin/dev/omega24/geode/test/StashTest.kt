package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.game.StandsFor
import dev.omega24.geode.game.plainName
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** A stash with many kinds is a grid, with the number of all stacks of a kind, and its buttons are not items. */
class StashTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            val stacks = KINDS.map { ItemStack(it) } + List(2) { ItemStack(Items.DIAMOND, 64) }
            val buttons = mapOf(
                48 to FakeSkyBlock.item(Items.EMERALD, "", "§aFill Inventory"),
                50 to FakeSkyBlock.item(Items.CHEST, "", "§aInsert Into Sacks"),
                53 to FakeSkyBlock.item(Items.ARROW, "", "§aNext Page"),
            )
            for ((width, height) in listOf(1920 to 1053, 1440 to 792)) {
                context.window(width, height, 3)
                fake.menu("View Stash", stacks.withIndex().associate { it.index to it.value } + buttons)
                waitFor(context, { "the stash does not come" }) {
                    Minecraft.getInstance().gui.screen() is StandsFor
                }
                context.input.setCursorPos(1.0, 1.0)
                context.settle()
                check(Fits.says(context, "${128 + KINDS.size} items")) { "the number is wrong: ${Fits.all(context)}" }
                check(Fits.says(context, "128 ")) { "two stacks of one kind are not one" }
                context.takeScreenshot("stash with many kinds ${width / 3}x${height / 3}")
            }
            Fits.find(context, "Put into sacks").let { (x, y) -> context.input.setCursorPos(x, y) }
            context.settle()
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.settle()
            val taken = context.on {
                it.player!!
                    .containerMenu.carried.plainName
            }
            check(taken == "Insert Into Sacks") { "the button took '$taken'" }
            context.setScreen { null }
        }
    }

    private companion object {
        val KINDS = listOf(
            Items.COAL,
            Items.IRON_INGOT,
            Items.GOLD_INGOT,
            Items.EMERALD,
            Items.REDSTONE,
            Items.LAPIS_LAZULI,
            Items.QUARTZ,
            Items.OAK_LOG,
            Items.STRING,
            Items.BONE,
        )
    }
}
