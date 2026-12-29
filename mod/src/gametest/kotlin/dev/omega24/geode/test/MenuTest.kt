package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.game.Kept
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.Tooltip
import dev.omega24.geode.game.lore
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** Rarity, levels and tooltips in a menu, and an item that is kept cannot be thrown or sold. */
class MenuTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        context.input.resizeWindow(1920, 1056)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bVillage", "Purse: §61,204,551")
            fake.give(0, SWORD)
            fake.select(0)
            context.waitTicks(5)

            // The key in the world, then the drop key.
            context.input.pressKey(InputConstants.KEY_V)
            context.waitTicks(2)
            context.input.pressKey { it.keyDrop }
            context.waitTicks(3)
            val held = context.computeOnClient<String, RuntimeException> {
                it.player!!
                    .mainHandItem.hoverName.string
            }
            check(held.contains("Aspect")) { "a kept item was dropped, the hand has: $held" }

            fake.menu(
                "Your Skills",
                mapOf(
                    20 to FakeSkyBlock.item(Items.DIAMOND_PICKAXE, "", "§aMining LX", "§7Max Skill level reached!"),
                    21 to FakeSkyBlock.item(Items.GOLDEN_HOE, "", "§aFarming XLVIII", "§7Progress to Level XLIX: 12%"),
                    23 to FakeSkyBlock.item(Items.PLAYER_HEAD, "PET", "§7[Lvl 87] §6Bal", "§6§lLEGENDARY"),
                    24 to SWORD,
                    49 to FakeSkyBlock.item(Items.HOPPER, "", "§aSell Item", "§7Click items to sell them!"),
                ),
            )
            context.waitTicks(3)
            context.runOnClient<RuntimeException> { Kept.toggleSlot(0) }
            context.takeScreenshot("menu")
            context.runOnClient<RuntimeException> { Kept.toggleSlot(0) }
            pointAt(context, SWORD)
            context.takeScreenshot("menu-tooltip")
            context.input.holdShift()
            context.waitTicks(2)
            context.takeScreenshot("menu-tooltip-shift")
            context.input.releaseShift()
            context.input.holdAlt()
            context.waitTicks(2)
            // Nothing of what Hypixel wrote may be lost when stats share a line; without Alt some of it is hidden.
            context.runOnClient<RuntimeException> {
                val lines = SWORD.lore
                val tip = Tooltip(SWORD, lines.mapTo(mutableListOf()) { Component.literal(it) })
                Menus.tooltip.send(tip)
                val shown = tip.lines.joinToString("\n") { it.string }

                // A row of names ends where the card does, not where Hypixel's does.
                fun squeeze(text: String) = text.filterNot(Char::isWhitespace)
                check(lines.all { squeeze(it) in squeeze(shown) }) { shown }
            }
            context.input.releaseAlt()
            // The sword in the hotbar, in a menu that buys it.
            hover(context, 81)
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.waitTicks(3)
            context.runOnClient<RuntimeException> { game ->
                check(
                    game.player!!
                        .containerMenu.carried.isEmpty,
                ) { "a kept item was picked up in a shop" }
                val sword = game.player!!.inventory.getItem(0)
                check(Kept.has(sword))
                Kept.toggle(sword)
                check(!Menus.use(null, sword, ContainerInput.PICKUP, 0)) { "an item that is not kept was stopped" }
            }
            context.setScreen { null }
        }
    }

    /** The menu is a list here, so the slots are not where the game puts them. */
    private fun pointAt(context: ClientGameTestContext, item: ItemStack) {
        val (x, height) = context.computeOnClient<Pair<Double, Int>, RuntimeException> {
            it.window.width / 2.0 to it.window.height
        }
        for (y in height / 4..height * 3 / 4 step 24) {
            shown = null
            context.input.setCursorPos(x, y.toDouble())
            context.waitTicks(2)
            if (shown?.hoverName?.string == item.hoverName.string) return
        }
        error("no tooltip of ${item.hoverName.string}")
    }

    private fun hover(context: ClientGameTestContext, index: Int) {
        val (x, y) = context.computeOnClient<Pair<Double, Double>, RuntimeException> { game ->
            val screen = game.gui.screen() as AbstractContainerScreen<*>
            val slot = screen.menu.slots[index]
            // The window of the menu is in the middle; six rows and the inventory are 222 high.
            val left = (game.window.guiScaledWidth - 176) / 2
            val top = (game.window.guiScaledHeight - 222) / 2
            (left + slot.x + 8.0) * game.window.guiScale to (top + slot.y + 8.0) * game.window.guiScale
        }
        context.input.setCursorPos(x, y)
        context.waitTicks(2)
    }

    private companion object {
        /** The item whose tooltip the game drew last. */
        @Volatile var shown: ItemStack? = null

        init {
            ItemTooltipCallback.EVENT.register { stack, _, _, _ -> shown = stack }
        }

        // Items do not exist yet when the test class loads.
        val SWORD by lazy {
            FakeSkyBlock.item(
                Items.DIAMOND_SWORD,
                "ASPECT_OF_THE_DRAGON",
                "§6Aspect of the Dragons",
                "§7Damage: §c+255 §e(+30)",
                "§7Strength: §c+182 §e(+30) §9(+40) §d(+12)",
                "§7Crit Damage: §c+75% §9(+75%)",
                "§7Attack Speed: §c+5%",
                "§7Bonus: text that is no stat",
                "§7Ferocity: §a+33",
                "",
                "§9Sharpness VII, Critical VI, Smite II",
                "§9§d§lChimera V§9, Looting III",
                "",
                "§6§lLEGENDARY SWORD",
            ) {
                putString("uuid", "00000000-0000-0000-0000-000000000001")
                putLong("timestamp", 1_700_000_000_000)
                put(
                    "enchantments",
                    CompoundTag().apply {
                        putInt("sharpness", 7)
                        putInt("critical", 6)
                        putInt("looting", 3)
                        putInt("ultimate_chimera", 5)
                        putInt("champion", 4)
                    },
                )
                putInt("champion_combat_xp", 312_000)
            }
        }
    }
}
