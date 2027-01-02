package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.LockedItems
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.OriginalMenu
import dev.omega24.geode.game.OwnSlots
import dev.omega24.geode.game.StandsFor
import dev.omega24.geode.game.TallTooltip
import dev.omega24.geode.game.Waypoints
import dev.omega24.geode.ui.OriginalButton
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** From each page of ours a button leads to the menu as the game draws it, and one leads back. A broken page goes there. */
class OriginalTest : FabricClientGameTest {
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

    private lateinit var context: ClientGameTestContext
    private lateinit var fake: FakeSkyBlock
    private val sent = mutableListOf<String>()

    override fun runTest(context: ClientGameTestContext) {
        if (!isWanted(context)) return
        this.context = context
        context.worldBuilder().create().use { world ->
            fake = FakeSkyBlock(context, world)
            val replay = Replay(context, world, fake, recorded("menus.jsonl"))
            fake.sidebar(" §7⏣ §bVillage", PURSE, BITS)
            val server = context.on { it.singleplayerServer }
            ClientSendMessageEvents.ALLOW_COMMAND.register { line ->
                // It cannot be taken off again, and the next test in this game sends commands too.
                if (Minecraft.getInstance().singleplayerServer !== server) return@register true
                sent += line
                false
            }
            world.server.runCommand("clear @p")
            for ((width, height) in WINDOWS) {
                context.window(width, height, 3)
                for (menu in MENUS) there(menu) { check(replay.show("menu", menu)) { "$menu is not recorded" } }
                there("Ender Chest (3/9)") {
                    fake.menu("Ender Chest (3/9)", (9..40).associateWith { ItemStack(Items.DIAMOND) })
                }
                there("Inventory") { context.on { it.gui.setScreen(InventoryScreen(it.player!!)) } }
            }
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
    }

    /** To the original, with an item on the mouse in both ways, and back. */
    private fun there(name: String, open: () -> Unit) {
        open()
        waitFor(context, { "$name is not ours" }) { screen() is StandsFor }
        val size = context.on { it.window.run { "${guiScaledWidth}x$guiScaledHeight" } }
        shot("$name $size ours")
        hints(name, "Vanilla menu")
        check(Fits.draws(context).sum() == 0) {
            "$name: hearts and crosshair of the game are drawn under our page: ${Fits.draws(context)}"
        }
        fake.carry(ItemStack(Items.COMPASS))
        waitFor(context, { "$name: nothing on the mouse" }) { mouse() == Items.COMPASS }
        press()
        val original = context.on { screen() as AbstractContainerScreen<*> }
        val kind = if (name == "Inventory") InventoryScreen::class.java else ContainerScreen::class.java
        check(original.javaClass == kind) { "$name leads to $original" }
        val (now, usual) = context.on { game ->
            original.menu.slots.map { it.x to it.y } to Menus.places(original.menu, game.player!!.inventory)
        }
        check(now == usual) { "$name: the slots are not where the game has them" }
        check(carried() == Items.COMPASS) { "$name: on the way there the mouse lost its item and has ${carried()}" }
        shot("$name $size original")
        hints(name, "Back to Geode")
        check(
            Fits.draws(context).all {
                it > 0
            },
        ) { "$name: on the original something of the game is gone: ${Fits.draws(context)}" }
        press()
        val back = context.on { screen() }
        check(back is StandsFor) { "$name: no way back from $back" }
        check(carried() == Items.COMPASS) { "$name: on the way back the mouse lost its item and has ${carried()}" }
        fake.carry(ItemStack.EMPTY)
        close()
    }

    /** What a button at the left says has our look, and stands between it and the edge of the window. */
    private fun beside(replay: Replay, words: String, button: String?) {
        context.window(1920, 1053, 3)
        check(replay.show("menu", "Heart of the Mountain")) { "the menu is not recorded" }
        waitFor(context, { "the page is not ours" }) { screen() is StandsFor }
        val at = context.on { game ->
            val slot =
                (screen() as AbstractContainerScreen<*>).menu.slots.firstOrNull { it.item.hoverName.string == button }
            slot?.let { it.index to field(screen() as AbstractContainerScreen<*>, "leftPos") + it.x }
                ?: (null to checkNotNull(OriginalButton.place(checkNotNull(game.gui.screen()))).left())
        }
        check(button == null || at.first != null) { "there is no $button" }
        at.first?.let(context::hover) ?: context.pointOriginal()
        var tip: TallTooltip.Seen? = null
        context.on { TallTooltip.seen = { tip = it } }
        context.settle()
        context.on { TallTooltip.seen = null }
        context.takeScreenshot("beside $words")
        val sides = checkNotNull(tip?.sides) { "$words is not in our look" }
        check(sides.first >= 0 && sides.last <= at.second * 3) {
            "$words stands at $sides, the button at ${at.second * 3}"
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

    private fun hints(name: String, words: String) {
        context.pointOriginal()
        check(words in Fits.frame(context)) { "$name: the button does not say $words" }
    }

    private fun press() = context.pressOriginal()

    private fun close() {
        context.setScreen { null }
        fake.closeMenu()
        context.settle()
        check(!context.on { OriginalMenu.isWanted }) { "it still holds after the menu is closed" }
    }

    private fun shot(name: String) {
        context.input.setCursorPos(1.0, 1.0)
        context.settle()
        context.takeScreenshot(name.replace('/', '-'))
    }

    private fun screen() = Minecraft
        .getInstance()
        .gui
        .screen()

    private fun carried() = context.on { mouse() }

    private fun mouse() = Minecraft
        .getInstance()
        .player
        ?.containerMenu
        ?.carried
        ?.item

    private companion object {
        val MENUS = listOf(
            "(1/2) Pets",
            "(1/3) Armor Sets",
            "(1/3) Loadouts",
            "Commissions",
            "Cow Minion X",
            "Heart of the Mountain",
            "SkyBlock Menu",
            "View Stash",
        )
        val WINDOWS = listOf(1920 to 1053, 1440 to 792, 960 to 720)
        const val FIRST = 10
        const val HOTBAR = 81
    }
}

/** Presses the button of the core to the original menu, or back. It has to be inside of the window. */
fun ClientGameTestContext.pressOriginal() {
    pointOriginal()
    input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
    settle()
}

private fun ClientGameTestContext.pointOriginal() {
    val (at, scale) = on { game ->
        val at = checkNotNull(OriginalButton.place(game.gui.screen()!!)) { "no button on ${game.gui.screen()}" }
        check(at.left() >= 0 && at.top() >= 0 && at.right() <= game.window.guiScaledWidth) { "the button is at $at" }
        at to game.window.guiScale
    }
    input.setCursorPos((at.left() + at.width() / 2.0) * scale, (at.top() + at.height() / 2.0) * scale)
    settle()
}
