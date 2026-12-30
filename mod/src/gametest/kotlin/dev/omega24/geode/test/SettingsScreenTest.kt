package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Commands
import dev.omega24.geode.core.Modules
import dev.omega24.geode.core.Page
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext

/** `/geode` opens the settings, a click there switches a module, and the command says the same. */
class SettingsScreenTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return
        context.input.resizeWindow(1920, 1056)
        context.runOnClient<RuntimeException> { it.options.guiScale().set(3) }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake
                .sidebar(
                    " §7⏣ §bJungle Temple",
                    "Purse: §6123,456,789",
                    "Bits: §b123,456",
                    "§2᠅ §fMithril: §24,012,554",
                )
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows", "", "§9§lCommissions:", " §fRuby Collector: §e64%", "")
            context.input.pressKey { it.keyChat }
            context.waitTicks(2)
            context.input.typeChars("/geode")
            context.input.pressKey(InputConstants.KEY_RETURN)
            context.waitForScreen(SettingsScreen::class.java)
            context.shot("settings-hud")
            // The switch of the first module of the page.
            context.input.setCursorPos(1020.0, 132.0)
            context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
            context.waitTicks(2)
            check(!Modules.isRunning("bars")) { "the click did not reach the switch" }
            context.input.typeChars("card")
            context.waitTicks(2)
            context.shot("settings-search")
            for (page in Page.entries.filter { p -> Modules.all().any { it.module.page == p } }) {
                context.runOnClient<RuntimeException> { SettingsScreen.page = page }
                context.setScreen(::SettingsScreen)
                context.waitTicks(2)
                context.shot("settings-${page.name.lowercase()}")
            }
            context.runOnClient<RuntimeException> {
                SettingsScreen.page = Page.HUD
                SettingsScreen.module = "scoreboard"
            }
            context.setScreen(::SettingsScreen)
            context.shot("settings-picture")
            for (module in listOf("highlights", "outline")) {
                context.runOnClient<RuntimeException> {
                    Commands.run("$module on")
                }
            }
            // The modules with the longest names of settings, on a large and on a small screen.
            for ((name, width, scale) in listOf(
                Triple("scale3", 2560, 3),
                Triple("scale6", 2560, 6),
                Triple("small", 1280, 3),
            )) {
                context.input.resizeWindow(width, width * 9 / 16)
                context.runOnClient<RuntimeException> { it.options.guiScale().set(scale) }
                for ((module, page) in listOf(
                    "paths" to Page.WAYPOINTS,
                    "highlights" to Page.WORLD,
                    "outline" to Page.LOOK,
                    "chat" to Page.CHAT,
                )) {
                    context.runOnClient<RuntimeException> {
                        SettingsScreen.page = page
                        SettingsScreen.module = module
                    }
                    context.setScreen(::SettingsScreen)
                    context.waitTicks(2)
                    context.shot("settings-$module-$name")
                }
            }
            for (module in listOf("highlights", "outline")) {
                context.runOnClient<RuntimeException> {
                    Commands.run("$module off")
                }
            }
            context.setScreen { null }
            Fits.checkScreens()
        }

        fun run(line: String) = context.computeOnClient<String, RuntimeException> { Commands.run(line) }
        check("off" in run("bars")) { run("bars") }
        check(run("bars on") == "§fbars is now set to §aon") { run("bars on") }
        run("scoreboard card off")
        check("off" in run("scoreboard card"))
        run("scoreboard card on")
        check(run("scoreboard card 7").startsWith("§c"))
        check(Commands.complete("scoreboard ca") == listOf("card"))
        check(Commands.complete("scoreboard card o") == listOf("on", "off"))
    }
}
