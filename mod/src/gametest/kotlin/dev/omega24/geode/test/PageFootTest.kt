package dev.omega24.geode.test

import dev.omega24.geode.game.StandsFor
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Space
import dev.omega24.geode.hud.TallTooltip
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import kotlin.math.abs

/** The buttons of each menu stand in the middle of its foot, in one order, and say their name above themselves. */
class PageFootTest : FabricClientGameTest {
    private class Button(val slot: Int, val name: String, val at: ScreenRectangle)

    private lateinit var context: ClientGameTestContext

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            val fake = FakeSkyBlock(context, world)
            val replay = Replay(context, world, fake, recorded("menus.jsonl"))
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            for ((width, height, scale) in WINDOWS) {
                context.window(width, height, scale)
                for (menu in MENUS) {
                    check(replay.show("menu", menu)) { "$menu is not recorded" }
                    page("$menu $width $scale")
                    fake.closeMenu()
                }
                fake.menu("A chest", chest())
                page("A chest $width $scale")
                fake.closeMenu()
                context.on { it.gui.setScreen(InventoryScreen(it.player!!)) }
                page("Inventory $width $scale")
                context.setScreen { null }
            }
        }
    }

    private fun page(name: String) {
        waitFor(context, { "$name is not ours" }) { Minecraft.getInstance().gui.screen() is StandsFor }
        context.input.setCursorPos(1.0, 1.0)
        context.on { it.gui.toastManager().clear() }
        context.settle()
        context.takeScreenshot("foot ${name.replace('/', '-')}")
        val (window, card) = context.on { game ->
            ScreenRectangle(0, 0, game.window.guiScaledWidth, game.window.guiScaledHeight) to
                checkNotNull((game.gui.screen() as StandsFor).card)
        }
        val first = checkNotNull(context.on { (it.gui.screen() as StandsFor).spare }) { "$name: no first place" }
        val buttons = buttons(first)
        for (at in buttons.map { it.at } + first) {
            check(card.intersection(at) == at) { "$name: $at is not on the card $card" }
            check(window.intersection(at) == at) { "$name: $at is not in the window $window" }
        }
        for ((top, row) in (buttons.map { it.at } + first).groupBy { it.top() }) {
            val off = row.minOf { it.left() } - card.left() - (card.right() - row.maxOf { it.right() })
            // A button of ours has no slot, so this test does not see it.
            check(abs(off) <= 1 || hasOwn(name)) { "$name: the row at $top is $off out of the middle" }
        }
        val order =
            buttons.sortedWith(compareBy({ it.at.top() }, { it.at.left() })).map { it.name }.filter { it in ORDER }
        check(order == order.sortedBy(ORDER::indexOf)) { "$name: the order is $order" }
        check(buttons.none { it.at.top() == first.top() && it.at.left() < first.left() }) {
            "$name: $first is not first"
        }
        buttons.forEach { says(name, it) }
    }

    private fun hasOwn(name: String) = name.startsWith("Inventory") || name.startsWith("Commissions")

    /** Nothing else of a page stands as low as the first place. */
    private fun buttons(first: ScreenRectangle): List<Button> = context.on { game ->
        val screen = game.gui.screen() as AbstractContainerScreen<*>
        val (left, top) = listOf("leftPos", "topPos").map { name ->
            AbstractContainerScreen::class.java
                .getDeclaredField(name)
                .apply { isAccessible = true }
                .getInt(screen)
        }
        screen.menu.slots.filter { it.x >= 0 && top + it.y >= first.top() && !it.item.isEmpty }.map {
            Button(
                it.index,
                it.item.plainName,
                ScreenRectangle(left + it.x, top + it.y, first.width(), first.height()),
            )
        }
    }

    private fun says(page: String, button: Button) {
        context.hover(button.slot)
        var tip: TallTooltip.Seen? = null
        context.on { TallTooltip.seen = { tip = it } }
        context.settle()
        context.on { TallTooltip.seen = null }
        val (scale, width) = context.on { it.window.guiScale to it.window.width }
        val seen = checkNotNull(tip) { "$page: ${button.name} says nothing" }
        val top = button.at.top() * scale
        val isTooTall = seen.bottom - seen.top > top - 2 * Space.APART * scale
        check(seen.bottom <= top || isTooTall) { "$page: ${button.name} at $top is said at ${seen.top}-${seen.bottom}" }
        seen.sides?.let { check(it.first >= 0 && it.last <= width) { "$page: ${button.name} is said at $it" } }
    }

    /** Made late: no item can be made while the tests are only loaded. */
    private fun chest() = mapOf(
        10 to ItemStack(Items.DIAMOND),
        45 to FakeSkyBlock.item(Items.ARROW, "", "§aPrevious Page"),
        48 to FakeSkyBlock.item(Items.ARROW, "", "§aGo Back"),
        49 to FakeSkyBlock.item(Items.BARRIER, "", "§cClose"),
        53 to FakeSkyBlock.item(Items.ARROW, "", "§aNext Page"),
    )

    private companion object {
        val MENUS = listOf(
            "(1/2) Pets",
            "(2/3) Armor Sets",
            "(1/3) Loadouts",
            "Commissions",
            "Cow Minion X",
            "Heart of the Mountain",
            "SkyBlock Menu",
            "View Stash",
        )

        /** The window of a large screen, the same at the largest scale, and the smallest that the game has. */
        val WINDOWS = listOf(Triple(2576, 1415, 4), Triple(2576, 1415, 6), Triple(960, 720, 3))
        val ORDER =
            listOf(
                "Go Back",
                "Close",
                "First Page",
                "Previous Page",
                "Next Page",
                "Last Page",
                "Scroll Up",
                "Scroll Down",
            )
    }
}
