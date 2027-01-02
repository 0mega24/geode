package dev.omega24.geode.test

import com.mojang.blaze3d.platform.InputConstants
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.OriginalMenu
import dev.omega24.geode.game.StandsFor
import dev.omega24.geode.ui.OriginalButton
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** From each page of ours a button leads to the menu as the game draws it, and one leads back, in each of [windows]. */
abstract class OriginalMenus(private vararg val windows: Pair<Int, Int>) : FabricClientGameTest {
    protected lateinit var context: ClientGameTestContext
    protected lateinit var fake: FakeSkyBlock
    protected val sent = mutableListOf<String>()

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
            for ((width, height) in windows) {
                context.window(width, height, 3)
                for (menu in MENUS) there(menu) { check(replay.show("menu", menu)) { "$menu is not recorded" } }
                there("Ender Chest (3/9)") {
                    fake.menu("Ender Chest (3/9)", (9..40).associateWith { ItemStack(Items.DIAMOND) })
                }
                there("Inventory") { context.on { it.gui.setScreen(InventoryScreen(it.player!!)) } }
            }
            more(replay)
        }
    }

    protected open fun more(replay: Replay) {}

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

    private fun hints(name: String, words: String) {
        context.pointOriginal()
        check(words in Fits.frame(context)) { "$name: the button does not say $words" }
    }

    protected fun press() = context.pressOriginal()

    protected fun close() {
        context.setScreen { null }
        fake.closeMenu()
        context.settle()
        check(!context.on { OriginalMenu.isWanted }) { "it still holds after the menu is closed" }
    }

    protected fun shot(name: String) {
        context.input.setCursorPos(1.0, 1.0)
        context.settle()
        context.takeScreenshot(name.replace('/', '-'))
    }

    protected fun screen() = Minecraft
        .getInstance()
        .gui
        .screen()

    protected fun carried() = context.on { mouse() }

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
    }
}

/** Presses the button of the core to the original menu, or back. It has to be inside of the window. */
fun ClientGameTestContext.pressOriginal() {
    pointOriginal()
    input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT)
    settle()
}

fun ClientGameTestContext.pointOriginal() {
    val (at, scale) = on { game ->
        val at = checkNotNull(OriginalButton.place(game.gui.screen()!!)) { "no button on ${game.gui.screen()}" }
        check(at.left() >= 0 && at.top() >= 0 && at.right() <= game.window.guiScaledWidth) { "the button is at $at" }
        at to game.window.guiScale
    }
    input.setCursorPos((at.left() + at.width() / 2.0) * scale, (at.top() + at.height() / 2.0) * scale)
    settle()
}
