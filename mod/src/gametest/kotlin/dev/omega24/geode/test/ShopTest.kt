package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.game.plainName
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext

/**
 * A shop with as much in it as a list takes: a click on a line buys, and your own slots stand beside the list. The purse
 * is on the page only when the line at the bottom does not have it.
 */
class ShopTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            for ((width, height) in listOf(1920 to 1053, 1440 to 792)) {
                context.window(width, height, 3)
                fake.menu(SHOP, FullMenus.of(SHOP))
                context.settle()
                context.hover(FIRST)
                context.settle()
                context.takeScreenshot("shop ${width / 3}x${height / 3}")
                Fits.screen(context, "a shop in a window of ${width / 3}x${height / 3}")
                check(COUNT in Fits.frame(context)) { "not how many you have: ${Fits.all(context)}" }
                context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
                context.settle()
                val taken = context.on {
                    it.player!!
                        .containerMenu.carried.plainName
                }
                check(taken == "Oak Log") { "a click on the first line took '$taken'" }
                fake.closeMenu()
            }
            for ((strip, isOnPage) in listOf("on" to false, "off" to true)) {
                context.command("strip $strip")
                fake.menu(SHOP, FullMenus.of(SHOP))
                context.hover(FIRST)
                val words = Fits.frame(context)
                check(COUNT in words && ("Purse" in words) == isOnPage) { "the purse with strip $strip: $words" }
                fake.closeMenu()
            }
            context.command("strip on")
            context.setScreen { null }
        }
    }

    private companion object {
        const val SHOP = "Lumber Merchant"
        const val FIRST = 10

        /** Of the thing that the mouse is on; without one there is only a dash. */
        val COUNT = Regex("You have\n\\d")
    }
}
