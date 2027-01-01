package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.game.plainName
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext

/** A shop with as much in it as a list takes: a click on a line buys, and your own slots stand beside the list. */
class ShopTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            for ((width, height) in listOf(1920 to 1053, 1440 to 792)) {
                context.window(width, height, 3)
                fake.menu(SHOP, FullMenus.all.getValue(SHOP).mapValues { it.value.copy() })
                context.settle()
                context.hover(FIRST)
                context.settle()
                context.takeScreenshot("shop ${width / 3}x${height / 3}")
                Fits.screen(context, "a shop in a window of ${width / 3}x${height / 3}")
                check("You have" in Fits.all(context)) { "not how many you have: ${Fits.all(context)}" }
                context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
                context.settle()
                val taken = context.on {
                    it.player!!
                        .containerMenu.carried.plainName
                }
                check(taken == "Oak Log") { "a click on the first line took '$taken'" }
                fake.closeMenu()
            }
            context.setScreen { null }
        }
    }

    private companion object {
        const val SHOP = "Lumber Merchant"
        const val FIRST = 10
    }
}
