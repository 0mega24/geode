package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.LockedItems
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.OriginalMenu
import dev.omega24.geode.game.OwnSlots
import dev.omega24.geode.game.StandsFor
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.hud.TallTooltip
import dev.omega24.geode.ui.OriginalButton
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** The pages in a large window, and all around the two buttons. A broken page goes to the original too. */
class OriginalTest : OriginalMenus(1920 to 1053) {
    /** Throws while it is made, or while it is drawn. */
    private class Broken(private val isEarly: Boolean, menu: ChestMenu, inventory: Inventory, title: Component) :
        ContainerScreen(menu, inventory, title),
        OwnSlots {
        override fun init() = if (isEarly) error("made wrong") else super.init()

        override fun extractBackground(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
            graphics.pose().pushMatrix()
            graphics.pose().translate(50f, 50f)
            error("drawn wrong")
        }
    }

    override fun more(replay: Replay) {
        listOf("Vanilla menu" to null, "Go Back" to "Go Back").forEach { (words, name) ->
            beside(replay, words, name)
        }
        under()
        goesOn()
        safe()
        listOf(true, false).forEach(::broken)
        context.window(1920, 1053, 3)
        commands()
    }

    /** What a button in the foot says has our look, and stands above it. */
    private fun beside(replay: Replay, words: String, button: String?) {
        context.window(1920, 1053, 3)
        check(replay.show("menu", "Heart of the Mountain")) { "the menu is not recorded" }
        waitFor(context, { "the page is not ours" }) { screen() is StandsFor }
        val at = context.on { game ->
            val slot =
                (screen() as AbstractContainerScreen<*>).menu.slots.firstOrNull { it.item.hoverName.string == button }
            slot?.let { it.index to field(screen() as AbstractContainerScreen<*>, "topPos") + it.y }
                ?: (null to checkNotNull(OriginalButton.place(checkNotNull(game.gui.screen()))).top())
        }
        check(button == null || at.first != null) { "there is no $button" }
        at.first?.let(context::hover) ?: context.pointOriginal()
        var tip: TallTooltip.Seen? = null
        context.on { TallTooltip.seen = { tip = it } }
        context.settle()
        context.on { TallTooltip.seen = null }
        context.takeScreenshot("beside $words")
        val seen = checkNotNull(tip?.takeIf { it.sides != null }) { "$words is not in our look" }
        check(seen.top >= 0 && seen.bottom <= at.second * 3) {
            "$words ends at ${seen.bottom}, the button begins at ${at.second * 3}"
        }
        check(words in Fits.frame(context)) { "the button does not say $words" }
        close()
    }

    /** Old chat lines and the sign of a waypoint are not below the texts of a page; what comes now still shows. */
    private fun under() {
        fake.chat("An old line")
        context.on { game ->
            val player = checkNotNull(game.player)
            Waypoints.mark("The far place", BlockPos.containing(player.eyePosition.add(player.lookAngle.scale(20.0))))
        }
        val old = listOf("An old line", "20 m")
        chest("Pets")
        check(context.on { screen() } is StandsFor) { "the page is not ours" }
        fake.chat("A new line")
        context.settle()
        shot("under")
        val page = Fits.frame(context)
        check(old.none { it in page }) { "below the page is: $page" }
        check("A new line" in page) { "a new line is not there: $page" }
        press()
        shot("under, original")
        val original = Fits.frame(context)
        check(old.all { it in original }) { "on the original they are gone: $original" }
        context.on { Waypoints.clear() }
        press()
        close()
    }

    /** It holds for the next menu, until you close it. Nothing of ours is on it. */
    private fun goesOn() {
        chest("Ender Chest (3/9)")
        press()
        context.hover(FIRST)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        chest("Ender Chest (4/9)")
        check(context.on { screen() } !is StandsFor) { "the next menu is ours again" }
        var tips = 0
        TallTooltip.seen = { tips++ }
        val drawn = mutableListOf<String>()
        val scope = Scope("test")
        with(scope) {
            Menus.overItem.listen { drawn += "over" }
            Menus.tooltip.listen { drawn += "tooltip" }
            Menus.key.listen { drawn += "key" }
        }
        context.hover(FIRST)
        context.input.pressKey(InputConstants.KEY_F7)
        context.settle()
        scope.stop()
        TallTooltip.seen = null
        check(drawn.isEmpty()) { "on the original is of ours: ${drawn.distinct()}" }
        close()
        chest("Ender Chest (4/9)")
        check(context.on { screen() } is StandsFor) { "after you closed it our page does not come" }
        close()
    }

    /** What is kept is kept there too. */
    private fun safe() {
        val sword = { FakeSkyBlock.item(Items.DIAMOND_SWORD, "SWORD", "Sword") { putString("uuid", "kept-three") } }
        fake.give(0, sword())
        context.on { LockedItems.toggle(sword()) }
        val sell = FakeSkyBlock.item(Items.HOPPER, "", "§aSell Item", "§7Click items in your inventory to sell")
        fake.menu("Gemstone Trader", mapOf(49 to sell))
        waitFor(context, { "no shop" }) { screen() is StandsFor }
        press()
        check(context.on { screen() } !is StandsFor) { "the shop is not the original" }
        context.hover(HOTBAR)
        context.input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
        context.settle()
        check(carried() == Items.AIR) { "a click in a shop took the kept ${carried()}" }
        context.on { LockedItems.toggle(sword()) }
        close()
    }

    private fun broken(isEarly: Boolean) {
        val scope = Scope("test")
        context.on { Menus.skin(scope) { menu, inventory, title -> Broken(isEarly, menu, inventory, title) } }
        fake.menu("Pets", mapOf(FIRST to ItemStack(Items.DIAMOND)))
        waitFor(context, { "the broken page stays: ${screen()}" }) {
            screen()?.javaClass == ContainerScreen::class.java
        }
        check(OriginalMenu.isWanted) { "without a way back" }
        shot("broken, early $isEarly")
        scope.stop()
        press()
        check(context.on { screen() } is StandsFor) { "no way back from a broken page" }
        close()
    }

    /** Our screens without a menu send what opens it, and that one comes as the game draws it. */
    private fun commands() {
        for ((page, command) in listOf("find" to "storage", "pull" to "sacks", "warp" to "warp")) {
            context.command(page)
            waitFor(context, { "$page does not open" }) { screen() is StandsFor }
            shot("$page ours")
            sent.clear()
            press()
            check(sent == listOf(command)) { "$page sent $sent" }
            fake.menu("Sack of Sacks", mapOf(FIRST to ItemStack(Items.DIAMOND)))
            waitFor(context, { "$page: not the original" }) { screen()?.javaClass == ContainerScreen::class.java }
            close()
        }
    }

    private fun chest(title: String) {
        fake.menu(title, mapOf(FIRST to ItemStack(Items.DIAMOND)))
        waitFor(context, { "$title does not open" }) { screen()?.title?.string == title }
        context.settle()
    }

    private companion object {
        const val FIRST = 10
        const val HOTBAR = 81
    }
}
