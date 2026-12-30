package dev.omega24.geode.test

import dev.omega24.geode.core.Commands
import dev.omega24.geode.game.Session
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** Every place with coins or bits has room for all their digits, in the window of the player and in a small one. */
class MoneyTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted()) return

        fun run(line: String) = context.runOnClient<RuntimeException> {
            val answer = Commands.run(line)
            check(!answer.startsWith("§c")) { "$line: $answer" }
        }
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows", " Gems: §a12,345", "")
            fake.actionBar("§61,900/1,700\uE010     §a336\uE008     §b312/848\uE003")
            fake.sidebar(*lines(PURSE))
            context.waitTicks(110)
            fake.sidebar(*lines("$PURSE §e(+123,456)"))
            run("rates shown on")
            run("rates coins both")
            run("rates view both")
            context.runOnClient<RuntimeException> {
                // An hour with this much is as long as a rate gets.
                Session.coins.add("Coins", 123_456_789.0, System.currentTimeMillis())
                Session.coins.add("Coins", 0.0, System.currentTimeMillis() + 50_000)
                Session.changed.send(Unit)
            }
            for ((size, window) in SIZES) {
                val (width, height, scale) = window
                context.input.resizeWindow(width, height)
                context.runOnClient<RuntimeException> { it.options.guiScale().set(scale) }
                hud(context, fake, size, ::run)
                menus(context, fake, size)
            }
            for (name in listOf("shown", "coins", "view")) run("rates $name reset")
            context.runOnClient<RuntimeException> { Session.clear() }
            Fits.checkScreens()
        }
    }

    private fun hud(context: ClientGameTestContext, fake: FakeSkyBlock, size: String, run: (String) -> Unit) {
        fake.actionBar("§61,900/1,700\uE010     §a336\uE008     §b312/848\uE003")
        fake.sidebar(*lines(PURSE))
        context.waitTicks(5)
        Fits.start()
        context.waitTicks(3)
        context.takeScreenshot("money-$size-hud")
        Fits.check(context)
        val coins = Fits.find(context, COINS)
        val area = Fits.find(context, AREA)
        // What you just got stands behind the purse, and powder stands in its place while you gather.
        for (other in listOf("$PURSE §e(+123,456)", "§2᠅ §fMithril: §24,012,554")) {
            fake.sidebar(*lines(other))
            context.waitTicks(3)
            check(Fits.find(context, COINS) == coins && Fits.find(context, AREA) == area) { "$size: it jumps: $other" }
        }
        fake.sidebar(*lines(PURSE))
        // Without the strip both stand on the card.
        run("strip off")
        context.waitTicks(5)
        context.takeScreenshot("money-$size-card")
        Fits.check(context)
        for (text in listOf(COINS, BITS.substringAfter("§b"))) Fits.find(context, text)
        run("strip on")
        Fits.stop()
    }

    private fun menus(context: ClientGameTestContext, fake: FakeSkyBlock, size: String) {
        fun offer(name: String, vararg cost: String): ItemStack =
            item(Items.COMPASS, "WISHING_COMPASS", name, "", "§7Cost", *cost, "", "§eClick to trade!")
        fake.menu(
            "Gemstone Trader",
            mapOf(
                10 to offer("§aDrill Fuel", "§6$COINS Coins"),
                11 to offer("§dPerfectly Refined Wishing Compass", "§6$COINS Coins", "§aEnchanted Jungle Key §8x64"),
                12 to offer("§5Superlite Motor", "§b123,456 Bits"),
                49 to item(Items.HOPPER, "", "§aSell Item", "§7Click items in your inventory to sell"),
            ),
        )
        context.waitTicks(5)
        context.shot("money-$size-shop")
        for (text in listOf(COINS, "123,456 Bits")) Fits.find(context, text)
        fake.closeMenu()
        context.waitTicks(3)

        fake.menu("Auction View", mapOf(13 to offer("§dDivan's Drill", "§6$COINS Coins", "§b123,456 Bits")))
        context.waitTicks(5)
        context.hover(13)
        context.shot("money-$size-tooltip")
        fake.closeMenu()
        context.waitTicks(3)

        context.runOnClient<RuntimeException> { it.gui.setScreen(InventoryScreen(it.player!!)) }
        context.waitTicks(3)
        context.shot("money-$size-inventory")
        Fits.find(context, "$COINS coins")
        // So many digits leave the bars no room in the strip of a small window, and above it is the menu.
        val isOnMenu = context.computeOnClient<Boolean, RuntimeException> { game ->
            val top = game.window.guiScaledHeight - Hud.STRIP_HEIGHT
            Hud.drawn.any { (part, at) -> part.name == "bars" && at.top() < top }
        }
        check(!isOnMenu) { "$size: the bars lie on the inventory" }
        context.setScreen { null }
        context.waitTicks(3)
    }

    private companion object {
        const val AREA = "Goblin Queen's Den"

        fun lines(purse: String) = arrayOf(
            "§712/26/26 §8m123AB",
            " ",
            " §fLate Winter 16th",
            " §710:50am §e☀",
            " §7⏣ §6$AREA",
            "  ",
            purse,
            BITS,
            "   ",
            "§2᠅ §fGemstone: §d158,790",
        )
    }
}
