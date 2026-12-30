package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Page
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext

/** Settings that hold a list, and names of colours, in the window of the player and in a small one. */
class SettingsListTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bJungle Temple", "Purse: §6123,456,789", "Bits: §b123,456")
            context.runOnClient<RuntimeException> {
                for ((line) in LISTS) {
                    Commands.run("${line.substringBefore(' ')} on")
                    val answer = Commands.run(line)
                    check(!answer.startsWith("§c")) { answer }
                }
            }
            for ((name, size) in SIZES) {
                val (width, height, scale) = size
                context.input.resizeWindow(width, height)
                context.runOnClient<RuntimeException> { it.options.guiScale().set(scale) }
                for ((line, page) in LISTS) open(context, line.substringBefore(' '), page, name)
            }
            context.setScreen { null }
            Fits.checkScreens()
        }
    }

    private fun open(context: ClientGameTestContext, module: String, page: Page, size: String) {
        context.runOnClient<RuntimeException> {
            SettingsScreen.page = page
            SettingsScreen.module = module
        }
        context.setScreen(::SettingsScreen)
        context.waitTicks(2)
        context.shot("list-$module-$size")
        // The end of a long page.
        context.input
            .setCursorPos(context.computeOnClient<Double, RuntimeException> { it.window.screenWidth * 0.7 }, 400.0)
        context.input.scroll(-100.0)
        context.waitTicks(2)
        context.shot("list-$module-$size-end")
    }

    private companion object {
        val SIZES = mapOf(
            "6" to Triple(3840, 2109, 6),
            "3" to Triple(1920, 1056, 3),
            "small" to Triple(854, 480, 2),
        )

        /** What a player can have written, also what no reader takes. */
        val LISTS = listOf(
            "highlights names zealot aqua, ghost #FF88CC, Automaton, lurker rainbow, bruiser red, " +
                "a very long mob name of 40 letters gold" to Page.WORLD,
            "particles others flame, minecraft:smoke, happy_villager" to Page.LOOK,
            "sounds muted entity.phantom, block.anvil.land 30%, What is this?" to Page.ALERTS,
            "menu buttons Craft = /craft, no command, Pets = /pets" to Page.ITEMS,
            "keys picks 1 2 3 4 5 6 minus alt+q" to Page.KEYS,
            "wheel entries Sacks = /sacks, Loadouts = loadouts, Bazaar = /bz, Wiki = /geode wiki-page" to Page.KEYS,
        )
    }
}
