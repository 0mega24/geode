package dev.omega24.geode.test

import com.google.gson.JsonParser
import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.configDir
import dev.omega24.geode.game.WorldRenderTweaks
import dev.omega24.geode.hud.ChatBox
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.client.sounds.SoundEventListener
import kotlin.io.path.readText

/** Settings that hold a list, and names of colours, in the window of the player and in a small one. */
class SettingsListTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bJungle Temple", PURSE, BITS)
            sounds(context, world)
            fill(context)
            editing(context)
            fill(context)
            for ((name, size) in SIZES) {
                val (width, height, scale) = size
                context.window(width, height, scale)
                for (line in LISTS) open(context, key(line), name)
            }
            context.setScreen { null }
            Fits.checkScreens()
            particles(context, world)
        }
    }

    /** You see one that you do not know by name, and a click on its line hides it. */
    private fun particles(context: ClientGameTestContext, world: TestSingleplayerContext) {
        context.window(1920, 1056, 3)
        context.command("particles others campfire_cosy_smoke")
        for (name in listOf("campfire_cosy_smoke", "happy_villager")) {
            world.server.runCommand("execute at @p run particle minecraft:$name ~ ~1 ~3 1 1 1 0 20 force")
            context.settle()
        }
        context.command("last-particles")
        val wanted = listOf("happy_villager [hide]", "campfire_cosy_smoke [show]")
        waitFor(context, { "not the last particles: ${(0..5).map(ChatBox::line)}" }) {
            (0..5).mapNotNull(ChatBox::line).containsAll(wanted)
        }
        context.takeScreenshot("last-particles")
        context.command("last-particles happy_villager")
        context.command("last-particles campfire_cosy_smoke")
        val hidden = context.command("particles others")
        check("happy_villager" in hidden && "campfire" !in hidden) { hidden }
        context.command("particles others reset")
    }

    /** One that you mute is still told to others, and the list of the last ones says what made it. */
    private fun sounds(context: ClientGameTestContext, world: TestSingleplayerContext) {
        val name = "block.note_block.pling"
        val heard = ArrayList<SoundInstance>()
        val ear = SoundEventListener { sound, _, _ -> if (sound.identifier.path == name) heard += sound }
        context.on { it.soundManager.addListener(ear) }
        context.command("sounds on")

        fun volume(percent: Int): Float {
            context.command("volume $name $percent")
            context.on { heard.clear() }
            world.server.runCommand("execute at @p run setblock ~ ~-1 ~ minecraft:note_block")
            world.server.runCommand("execute at @p run playsound minecraft:$name master @p ~ ~-1 ~")
            waitFor(context, { "at $percent % nobody hears of it" }) { heard.isNotEmpty() }
            return context.on { WorldRenderTweaks.loudness(heard.first()) }
        }
        val volumes = listOf(0, 30, 200, 100).map(::volume)
        check(volumes == listOf(0f, .3f, 2f, 1f)) { "it plays at $volumes" }
        check(name !in context.command("sounds muted")) { "100 % still has a row" }
        context.command("last-sounds")
        waitFor(context, { "no list of sounds" }) {
            (0..12).any { ChatBox.line(it).orEmpty().startsWith("$name Note Block [mute]") }
        }
        context.takeScreenshot("last-sounds")
        context.on { it.soundManager.removeListener(ear) }
    }

    private fun fill(context: ClientGameTestContext) = context.runOnClient<RuntimeException> {
        for (line in LISTS) {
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
            context.settle()
        }

        fun type(words: String) {
            context.input.typeChars(words)
            context.input.pressKey(InputConstants.KEY_RETURN)
            context.settle()
        }

        fun show(line: String) {
            context.runOnClient<RuntimeException> {
                Commands.run(line)
                SettingsScreen.show(key(line))
            }
            context.setScreen(::SettingsScreen)
            context.settle()
        }

        /** To the end of a long page. */
        fun end() {
            context.input.setCursorPos(1400.0, 600.0)
            context.input.scroll(-100.0)
            context.settle()
        }

        fun saved(key: String, value: String) {
            val now = JsonParser.parseString(configDir.resolve("settings.json").readText()).asJsonObject[key]?.asString
            check(now == value) { "$key is $now and not $value" }
        }
        context.window(1920, 1056, 3)

        show("highlights names What?! is this, ghost #FF88CC")
        end()
        click("Add a mob")
        Fits.screen(context, "list-writing")
        type("zealot")
        saved("highlights.names", "What?! is this, ghost #FF88CC, zealot pink")
        click("zealot")
        type(" old, one")
        saved("highlights.names", "What?! is this, ghost #FF88CC, zealot old one pink")
        end()
        // The window ends in the middle of the row: the page goes there, or it would take no letters.
        val (_, middle) = Fits.find(context, "Add a mob")
        context.input.resizeWindow(1920, middle.toInt() + 3 * BELOW)
        context.settle()
        click("Add a mob")
        // Another size of the window builds the screen again, and you still write in the same cell.
        context.input.typeChars("lur")
        context.input.resizeWindow(1900, middle.toInt() + 3 * BELOW)
        context.settle()
        type("ker red")
        saved("highlights.names", "What?! is this, ghost #FF88CC, zealot old one pink, lurker red")
        context.input.resizeWindow(1920, 1056)
        context.settle()
        // A click beside the cell keeps what you wrote, Escape does not, and neither closes the screen.
        click("lurker")
        context.input.typeChars("s")
        click("What?! is this")
        context.input.typeChars("nothing")
        context.input.pressKey(InputConstants.KEY_ESCAPE)
        context.settle()
        saved("highlights.names", "What?! is this, ghost #FF88CC, zealot old one pink, lurkers red")
        click("x")
        saved("highlights.names", "What?! is this, ghost #FF88CC, zealot old one pink")

        show("wheel entries Sacks = /sacks, no command")
        click("Add an entry")
        type("Hub")
        type("/hub")
        saved("wheel.entries", "Sacks = /sacks, no command, Hub = /hub")
        click("Reset")
        saved("wheel.entries", "Sacks = /sacks, no command, Hub = /hub")
        click("Sure?")
        check("\"wheel.entries\"" !in configDir.resolve("settings.json").readText()) { "it is not as it came" }

        // An empty row shows how a whole one looks.
        show("rules tabs Waves = wave")
        click("Add a tab")
        Fits.screen(context, "list-example")
        context.takeScreenshot("list-example")
        Fits.find(context, "Trades = /lowball|selling/ public > /ac")
        type("Trades")
        Fits.screen(context, "list-example-second")
        type("selling > /ac")
        saved("rules.tabs", "Waves = wave, Trades = selling > /ac")
        context.runOnClient<RuntimeException> { Commands.run("rules tabs reset") }

        show("keys picks 1 2")
        click("2")
        context.input.pressKey(InputConstants.KEY_B)
        context.settle()
        saved("keys.picks", "1 b")

        show("menu jumps Pets, Nothing")
        end()
        click("Storage")
        saved("menu.jumps", "Pets, Nothing, Storage")
        context.runOnClient<RuntimeException> { Commands.run("menu jumps reset") }
    }

    private fun open(context: ClientGameTestContext, key: String, size: String) {
        context.runOnClient<RuntimeException> {
            SettingsScreen.show(key)
        }
        context.setScreen(::SettingsScreen)
        Fits.screen(context, "list-$key-$size")
        // The end of a long page.
        context.input
            .setCursorPos(context.computeOnClient<Double, RuntimeException> { it.window.screenWidth * 0.7 }, 400.0)
        context.input.scroll(-100.0)
        Fits.screen(context, "list-$key-$size-end")
    }

    /** `keys picks 1 2` is about `keys.picks`. */
    private fun key(line: String) = line.split(' ').take(2).joinToString(".")

    private companion object {
        /** What the window has below the settings, with a bit of the row, at GUI scale 3. */
        const val BELOW = 29

        /** What a player can have written, also what no reader takes. */
        val LISTS = listOf(
            "highlights names zealot aqua, ghost #FF88CC, Automaton, lurker rainbow, bruiser red, " +
                "a very long mob name of 40 letters gold",
            "particles others flame, minecraft:smoke, happy_villager",
            "sounds muted entity.phantom, block.anvil.land 30%, What is this?",
            "menu buttons Craft = /craft, no command, Pets = /pets",
            "keys picks 1 2 3 4 5 6 minus alt+q",
            "wheel entries Sacks = /sacks, Loadouts = loadouts, Bazaar = /bz, Wiki = /geode wiki-page",
        )
    }
}
