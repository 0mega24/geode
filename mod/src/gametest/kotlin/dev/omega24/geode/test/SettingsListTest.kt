package dev.omega24.geode.test

import com.google.gson.JsonParser
import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.configDir
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import kotlin.io.path.readText

/** Settings that hold a list, and names of colours, in the window of the player and in a small one. */
class SettingsListTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bJungle Temple", PURSE, BITS)
            fill(context)
            editing(context)
            fill(context)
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

    private fun fill(context: ClientGameTestContext) = context.runOnClient<RuntimeException> {
        for ((line) in LISTS) {
            Commands.run("${line.substringBefore(' ')} on")
            val answer = Commands.run(line)
            check(!answer.startsWith("§c")) { answer }
        }
    }

    /** Adds, changes and takes out rows as a player does; what stood there stays word for word. */
    private fun editing(context: ClientGameTestContext) {
        fun click(words: String) {
            val (x, y) = Fits.find(context, words)
            context.input.setCursorPos(x, y)
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.waitTicks(2)
        }

        fun type(words: String) {
            context.input.typeChars(words)
            context.input.pressKey(InputConstants.KEY_RETURN)
            context.waitTicks(2)
        }

        fun show(line: String, page: Page) {
            context.runOnClient<RuntimeException> {
                Commands.run(line)
                SettingsScreen.page = page
                SettingsScreen.module = line.substringBefore(' ')
            }
            context.setScreen(::SettingsScreen)
            context.waitTicks(2)
        }

        fun saved(key: String, value: String) {
            val now = JsonParser.parseString(configDir.resolve("settings.json").readText()).asJsonObject[key]?.asString
            check(now == value) { "$key is $now and not $value" }
        }
        context.input.resizeWindow(1920, 1056)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }

        show("highlights names What?! is this, ghost #FF88CC", Page.WORLD)
        click("Add a mob")
        context.shot("list-writing")
        type("zealot")
        saved("highlights.names", "What?! is this, ghost #FF88CC, zealot pink")
        click("zealot")
        type(" old, one")
        saved("highlights.names", "What?! is this, ghost #FF88CC, zealot old one pink")
        // The window ends in the middle of the row: the page goes there, or it would take no letters.
        val (_, middle) = Fits.find(context, "Add a mob")
        context.input.resizeWindow(1920, middle.toInt() + 3 * BELOW)
        context.waitTicks(3)
        click("Add a mob")
        // Another size of the window builds the screen again, and you still write in the same cell.
        context.input.typeChars("lur")
        context.input.resizeWindow(1900, middle.toInt() + 3 * BELOW)
        context.waitTicks(3)
        type("ker red")
        saved("highlights.names", "What?! is this, ghost #FF88CC, zealot old one pink, lurker red")
        context.input.resizeWindow(1920, 1056)
        context.waitTicks(3)
        // A click beside the cell keeps what you wrote, Escape does not, and neither closes the screen.
        click("lurker")
        context.input.typeChars("s")
        click("What?! is this")
        context.input.typeChars("nothing")
        context.input.pressKey(InputConstants.KEY_ESCAPE)
        context.waitTicks(2)
        saved("highlights.names", "What?! is this, ghost #FF88CC, zealot old one pink, lurkers red")
        click("x")
        saved("highlights.names", "What?! is this, ghost #FF88CC, zealot old one pink")

        show("wheel entries Sacks = /sacks, no command", Page.KEYS)
        click("Add an entry")
        type("Hub")
        type("/hub")
        saved("wheel.entries", "Sacks = /sacks, no command, Hub = /hub")
        click("Reset")
        saved("wheel.entries", "Sacks = /sacks, no command, Hub = /hub")
        click("Sure?")
        check("\"wheel.entries\"" !in configDir.resolve("settings.json").readText()) { "it is not as it came" }

        show("keys picks 1 2", Page.KEYS)
        click("2")
        context.input.pressKey(InputConstants.KEY_B)
        context.waitTicks(2)
        saved("keys.picks", "1 b")

        show("menu jumps Pets, Nothing", Page.ITEMS)
        context.input.setCursorPos(1400.0, 600.0)
        context.input.scroll(-100.0)
        context.waitTicks(2)
        click("Storage")
        saved("menu.jumps", "Pets, Nothing, Storage")
        context.runOnClient<RuntimeException> { Commands.run("menu jumps reset") }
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
        /** What the window has below the settings, with a bit of the row, at GUI scale 3. */
        const val BELOW = 29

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
