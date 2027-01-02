package dev.omega24.geode.test

import com.google.gson.JsonObject
import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.game.plainName
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack

/** The tree has all tiers on one page: those that the chest shows, and the others as they were when you saw them. */
class TreeTest : FabricClientGameTest {
    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            fake.tab("Area: §bHub", "Profile: §aApple")
            val replay = Replay(context, world, fake, recorded("menus.jsonl"))
            val recorded = (0 until SIZE).associateWith { slot -> replay.item(at(slot)) }
            show(recorded, top = 10)
            show(recorded, top = 5)
            for (perks in listOf("names", "hover", "side")) {
                context.command("menu perks $perks")
                WINDOWS.forEach { (width, height) -> looks(perks, width, height, recorded) }
            }
            context.command("menu perks reset")
            numbers()
            check("click to look at it once" !in Fits.all(context)) { "a tier that was seen is not there" }
            Fits.find(context, "Tier 10").let { (x, y) -> context.input.setCursorPos(x, y) }
            context.settle()
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.settle()
            val taken = context.on {
                it.player!!
                    .containerMenu.carried.plainName
            }
            check(taken == "Scroll Up") { "a tier out of the chest took '$taken'" }
            context.setScreen { null }
        }
    }

    /** The tree is what you look at: its tiers are as wide as their text. And a short number says the whole one. */
    private fun numbers() {
        val tier = Fits.find(context, "Tier 5").first
        val perk = context.on {
            val screen = it.gui.screen() as AbstractContainerScreen<*>
            (field(screen, "leftPos") + screen.menu.slots[PERK].x) * it.window.guiScale
        }
        val away = (perk - tier) / context.on { it.window.guiScale }
        check(away < AWAY) { "the middle of the tree is $away from the middle of the tiers" }
        val (x, y) = Fits.find(context, "1M")
        context.input.setCursorPos(x, y)
        check(Fits.says(context, "1,000,000 Glacite Powder")) {
            "a short number does not say what it is: ${Fits.all(context)}"
        }
        context.takeScreenshot("tree number")
    }

    private fun looks(perks: String, width: Int, height: Int, recorded: Map<Int, ItemStack>) {
        context.window(width, height, 3)
        show(recorded, top = 5)
        context.hover(PERK)
        context.settle()
        check(Fits.says(context, "more Powder")) { "with perks $perks the text of a perk is nowhere" }
        // Only the larger window has room for the names.
        val hasNames = perks == "names" && width == WINDOWS[0].first
        check(Fits.says(context, "Unturned", hasNames)) { "a name is cut in two, or it is where there is no room" }
        context.takeScreenshot("tree with perks $perks ${width / 3}x${height / 3}")
    }

    private fun at(slot: Int) = JsonObject().apply {
        addProperty("m", TREE)
        addProperty("s", slot)
    }

    /** The recorded chest, with [top] as its first tier. */
    private fun show(recorded: Map<Int, ItemStack>, top: Int) {
        val items = recorded.mapValues { (slot, stack) ->
            if (slot % WIDE != 0 || slot >= FOOT) return@mapValues stack
            stack.copy().apply { set(DataComponents.CUSTOM_NAME, Component.literal("Tier ${top - slot / WIDE}")) }
        }
        fake.menu(TREE, items)
        waitFor(context, { "tier $top does not come" }) {
            Minecraft
                .getInstance()
                .player!!
                .containerMenu.slots[0]
                .item.plainName == "Tier $top"
        }
        context.settle()
    }

    private companion object {
        const val TREE = "Heart of the Mountain"
        const val SIZE = 54
        const val WIDE = 9
        const val FOOT = 45
        const val PERK = 13

        /** Half of "Tier 10" with its frame, and three perks. */
        const val AWAY = 90
        val WINDOWS = listOf(1920 to 1053, 1440 to 792)
    }
}
