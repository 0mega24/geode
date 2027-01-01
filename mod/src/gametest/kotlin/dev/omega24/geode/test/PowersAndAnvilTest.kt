package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.game.plainName
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext

/** The card of the powers tells about the one under the mouse; the anvil says what is new and takes items as the chest. */
class PowersAndAnvilTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            for ((width, height) in listOf(1920 to 1053, 1440 to 792)) {
                context.window(width, height, 3)
                for (title in listOf("(1/2) $POWERS", POWERS)) {
                    powers(
                        context,
                        fake,
                        title,
                        "${width / 3}x${height / 3}",
                    )
                }
                anvil(context, fake, "${width / 3}x${height / 3}")
            }
            context.setScreen { null }
        }
    }

    private fun powers(context: ClientGameTestContext, fake: FakeSkyBlock, title: String, size: String) {
        fake.menu(title, FullMenus.of(POWERS))
        context.hover(CHOSEN)
        context.settle()
        check(LAST in Fits.all(context)) { "'$title' is not a list: ${Fits.all(context)}" }
        check("+12 Ferocity" in Fits.all(context)) { "not what the chosen power gives: ${Fits.all(context)}" }
        context.hover(OTHER)
        context.settle()
        context.takeScreenshot("powers $size")
        Fits.screen(context, "the powers in a window of $size")
        check("+15 Ferocity" in Fits.all(context)) { "not what the power under the mouse gives: ${Fits.all(context)}" }
        fake.closeMenu()
    }

    private fun anvil(context: ClientGameTestContext, fake: FakeSkyBlock, size: String) {
        fake.level(LEVELS, 0f)
        fake.menu(ANVIL, FullMenus.of(ANVIL))
        context.input.setCursorPos(1.0, 1.0)
        context.settle()
        context.takeScreenshot("anvil $size")
        Fits.screen(context, "the anvil in a window of $size")
        val words = Fits.all(context)
        check("42 Exp Levels of $LEVELS" in words && "+ Sharpness VI" in words) { "not the cost or the news: $words" }
        context.hover(SACRIFICE)
        context.settle()
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
        val taken = context.on {
            it.player!!
                .containerMenu.carried.plainName
        }
        check(taken == "Enchanted Book") { "a click on the sacrifice took '$taken'" }
        fake.closeMenu()
    }

    private companion object {
        const val POWERS = "Accessory Bag Thaumaturgy"
        const val LAST = "Strong Mind"
        const val CHOSEN = 10
        const val OTHER = 13
        const val ANVIL = "Anvil"
        const val SACRIFICE = 33
        const val LEVELS = 50
    }
}
