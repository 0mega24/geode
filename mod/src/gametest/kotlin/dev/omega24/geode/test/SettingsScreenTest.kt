package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.SettingsPage
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext

/** `/geode` opens the settings, a click there switches a module, and the command says the same. */
class SettingsScreenTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            context.window(1920, 1056, 3)
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bJungle Temple", PURSE, BITS, "§2᠅ §fMithril: §24,012,554")
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows", "", "§9§lCommissions:", " §fRuby Collector: §e64%", "")
            // The chat keeps what the test before typed and did not send.
            context.on {
                it.gui.hud.chat
                    .discardDraft()
            }
            context.input.pressKey { it.keyChat }
            context.settle()
            context.input.typeChars("/geode")
            context.input.pressKey(InputConstants.KEY_RETURN)
            context.waitForScreen(SettingsScreen::class.java)
            Fits.screen(context, "settings-hud")
            // The switch of the first module of the page.
            context.input.setCursorPos(1020.0, 132.0)
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.settle()
            check(!Modules.isRunning("bars")) { "the click did not reach the switch" }
            context.input.typeChars("card")
            Fits.screen(context, "settings-search")
            look(context)
            for (page in SettingsPage.entries.filter { p -> Modules.all().any { it.module.page == p } }) {
                context.runOnClient<RuntimeException> { SettingsScreen.page = page }
                context.setScreen(::SettingsScreen)
                Fits.screen(context, "settings-${page.name.lowercase()}")
            }
            for (module in listOf("highlights", "outline")) context.command("$module on")
            // The modules with the longest names of settings, on a large and on a small screen.
            for ((name, width, scale) in listOf(
                Triple("scale3", 2560, 3),
                Triple("scale6", 2560, 6),
                Triple("small", 1280, 3),
            )) {
                context.window(width, width * 9 / 16, scale)
                for ((module, page) in listOf(
                    "paths" to SettingsPage.WAYPOINTS,
                    "highlights" to SettingsPage.WORLD,
                    "outline" to SettingsPage.LOOK,
                    "chat" to SettingsPage.CHAT,
                )) {
                    context.runOnClient<RuntimeException> {
                        SettingsScreen.page = page
                        SettingsScreen.module = module
                    }
                    context.setScreen(::SettingsScreen)
                    Fits.screen(context, "settings-$module-$name")
                }
            }
            for (module in listOf("highlights", "outline")) context.command("$module off")
            context.setScreen { null }
            Fits.checkScreens()
        }

        fun run(line: String) = context.on { Commands.run(line) }
        check("off" in run("bars")) { run("bars") }
        check(run("bars on") == "§fbars is now set to §aon") { run("bars on") }
        run("scoreboard card off")
        check("off" in run("scoreboard card"))
        run("scoreboard card on")
        check(run("scoreboard card 7").startsWith("§c"))
        check(Commands.complete("scoreboard ca") == listOf("card"))
        check(Commands.complete("scoreboard card o") == listOf("on", "off"))
    }

    /** One row for the look of a part: it opens, and its first button gives all of it back. */
    private fun look(context: ClientGameTestContext) {
        fun shown() = context.on { Commands.run("pickups card") }

        fun click(words: String) {
            val (x, y) = Fits.find(context, words)
            context.input.setCursorPos(x, y)
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.settle()
        }
        val before = shown()
        context.command("pickups card on")
        context.runOnClient<RuntimeException> {
            SettingsScreen.page = SettingsPage.HUD
            SettingsScreen.module = "pickups"
        }
        context.setScreen(::SettingsScreen)
        click("1 of its own")
        Fits.screen(context, "settings-look")
        context.shot("settings-look")
        click("As everywhere")
        check(shown() == before) { "after As everywhere the card is ${shown()}, not $before" }
        click("Only: Crystal Hollows")
        Fits.screen(context, "settings-look-island")
        context.shot("settings-look-island")
    }
}
