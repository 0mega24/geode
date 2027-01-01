package dev.omega24.geode.test

import dev.omega24.geode.core.Dates
import dev.omega24.geode.game.Session
import dev.omega24.geode.hud.Hud
import dev.omega24.geode.hud.Texts
import dev.omega24.geode.test.FakeSkyBlock.Companion.item
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** Every place with coins or bits has room for all their digits, in the window of the player and in a small one. */
class MoneyTest : FabricClientGameTest {
    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return

        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            fake.tab("§b§lInfo", "Area: §bCrystal Hollows", " Gems: §a12,345", "")
            fake.actionBar("§61,900/1,700\uE010     §a336\uE008     §b312/848\uE003")
            fake.sidebar(*lines(PURSE))
            fake.sidebar(*lines("$PURSE §e(+123,456)"))
            context.command("rates shown on")
            context.command("rates coins both")
            context.command("rates view both")
            context.runOnClient<RuntimeException> {
                // An hour with this much is as long as a rate gets.
                Session.coins.add("Coins", 123_456_789.0, Dates.now())
                Session.coins.add("Coins", 0.0, Dates.now() + 50_000)
                Session.changed.send(Unit)
            }
            for ((size, window) in SIZES) {
                val (width, height, scale) = window
                context.window(width, height, scale)
                hud(context, fake, size)
                menus(context, fake, size)
            }
            for (name in listOf("shown", "coins", "view")) context.command("rates $name reset")
            context.command("strip off")
            context.runOnClient<RuntimeException> { Session.clear() }
            Fits.checkScreens()
        }
    }

    private fun hud(context: ClientGameTestContext, fake: FakeSkyBlock, size: String) {
        fake.actionBar("§61,900/1,700\uE010     §a336\uE008     §b312/848\uE003")
        fake.sidebar(*lines(PURSE))
        context.command("strip on")
        Fits.start()
        context.settle()
        Fits.check(context)
        val coins = Fits.find(context, COINS)
        val area = Fits.find(context, AREA)
        // What you just got stands behind the purse, and powder stands in its place while you gather.
        for (other in listOf("$PURSE §e(+123,456)", "§2᠅ §fMithril: §24,012,554")) {
            fake.sidebar(*lines(other))
            check(Fits.find(context, COINS) == coins && Fits.find(context, AREA) == area) { "$size: it jumps: $other" }
        }
        fake.sidebar(*lines(PURSE))
        // Without the strip both stand on the card, and the coins stay there too.
        context.command("strip off")
        context.settle()
        Fits.check(context)
        val onCard = listOf(COINS, BITS.substringAfter("§b")).map { Fits.find(context, it) }
        fake.sidebar(*lines("§2᠅ §fMithril: §24,012,554"))
        context.settle()
        Fits.check(context)
        check(listOf(COINS, BITS.substringAfter("§b")).map { Fits.find(context, it) } == onCard) {
            "$size: the card"
        }
        fake.sidebar(*lines(PURSE))
        context.command("strip on")
        Fits.stop()
    }

    private fun menus(context: ClientGameTestContext, fake: FakeSkyBlock, size: String) {
        fun offer(name: String, vararg cost: String): ItemStack =
            item(Items.COMPASS, "WISHING_COMPASS", name, "", "§7Cost", *cost, "", "§eClick to trade!")
        // While you gather, powder stands in the place of the purse; the menus still tell what you have. The shop leaves
        // that to the strip when it is there.
        fake.sidebar(*lines("§2᠅ §fMithril: §24,012,554"))
        context.command("strip off")
        fake.menu(
            "Gemstone Trader",
            mapOf(
                10 to offer("§aDrill Fuel", "§6$COINS Coins"),
                11 to offer("§dPerfectly Refined Wishing Compass", "§6$COINS Coins", "§aEnchanted Jungle Key §8x64"),
                12 to offer("§5Superlite Motor", "§b123,456 Bits"),
                49 to item(Items.HOPPER, "", "§aSell Item", "§7Click items in your inventory to sell"),
            ),
        )
        // It opens with the mouse in the middle, and the text of a thing there would lie over the others.
        context.input.setCursorPos(1.0, 1.0)
        Fits.screen(context, "money-$size-shop")
        for (text in listOf(COINS, "123,456 Bits")) Fits.find(context, text)
        check(tops(context, "Purse").any { it in tops(context, COINS) }) { "$size: no purse in the shop" }
        fake.closeMenu()
        context.command("strip on")

        fake.menu("Auction View", mapOf(13 to offer("§dDivan's Drill", "§6$COINS Coins", "§b123,456 Bits")))
        context.hover(13)
        Fits.screen(context, "money-$size-tooltip")
        fake.closeMenu()

        context.runOnClient<RuntimeException> { it.gui.setScreen(InventoryScreen(it.player!!)) }
        context.settle()
        Fits.screen(context, "money-$size-inventory")
        // The strip has them already.
        val (_, coins) = Fits.find(context, COINS)
        val strip = context.on { (it.window.guiScaledHeight - Hud.STRIP_HEIGHT) * it.window.guiScale }
        check(Fits.all(context).split(COINS).size == 2 && coins > strip) { "$size: coins in the inventory" }
        // So many digits leave the bars no room in the strip of a small window, and above it is the menu.
        val isOnMenu = context.computeOnClient<Boolean, RuntimeException> { game ->
            val top = game.window.guiScaledHeight - Hud.STRIP_HEIGHT
            Hud.drawn.any { (part, at) -> part.name == "bars" && at.top() < top }
        }
        check(!isOnMenu) { "$size: the bars lie on the inventory" }
        context.setScreen { null }
        context.settle()
    }

    /** How high each text with these [words] begins; the coins stand on the strip as well. */
    private fun tops(context: ClientGameTestContext, words: String): Set<Int> {
        val out = HashSet<Int>()
        Texts.seen = { text, state -> if (Fits.words(text) == words) state.bounds()?.let { out += it.top() } }
        context.settle()
        Texts.seen = null
        return out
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
