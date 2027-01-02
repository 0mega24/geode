package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.ui.SettingsScreen
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext

/** A world with a sidebar and a tab list, for the tests that go through the settings. */
abstract class SettingsPages : FabricClientGameTest {
    protected lateinit var context: ClientGameTestContext

    protected abstract fun uses(world: TestSingleplayerContext)

    /** Without a world. */
    protected open fun after() {}

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            context.window(1920, 1056, 3)
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bJungle Temple", PURSE, BITS, "§2᠅ §fMithril: §24,012,554")
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows", "", "§9§lCommissions:", " §fRuby Collector: §e64%", "")
            uses(world)
            context.setScreen { null }
            Fits.checkScreens()
        }
        after()
    }

    protected fun click(words: String, button: Int = InputConstants.MOUSE_BUTTON_LEFT) {
        val (x, y) = Fits.find(context, words)
        press(x, y, button)
    }

    protected fun press(x: Double, y: Double, button: Int = InputConstants.MOUSE_BUTTON_LEFT) {
        context.input.setCursorPos(x, y)
        context.settle()
        context.input.pressMouse(button)
        context.settle()
    }

    protected fun sees(words: String) = Fits.all(context).let { check(words in it) { "'$words' is not in: $it" } }

    protected fun open(key: String?) {
        context.on { if (key == null) SettingsScreen.home() else SettingsScreen.show(key) }
        context.setScreen(::SettingsScreen)
        context.settle()
    }
}
