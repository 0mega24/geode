package dev.omega24.geode.game

import dev.omega24.geode.loader.OwnScreen
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.navigation.ScreenRectangle
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.inventory.InventoryMenu
import org.slf4j.LoggerFactory

/** A screen of ours that stands in place of a menu of the server. */
interface StandsFor : OwnScreen {
    /** Where it leaves room for the button to that menu; null for the corner of the window. */
    val spare: ScreenRectangle? get() = null

    /** Where its card is; null where the game has the menu. */
    val card: ScreenRectangle? get() = null

    /** What the mouse is on, when its slots are not as large as those of the game or stand elsewhere. */
    val pointedAt: ScreenRectangle? get() = null

    /** Whether that is a button in the foot of the page: what it says stands above it. */
    val isAtFoot: Boolean get() = false

    /** What opens that menu, for a screen that has none open. */
    val command: String? get() = null
}

/**
 * The menus as the game draws them, with nothing of ours. You ask for them with a button, or a page of ours is broken.
 * It holds for the menus that you click on to, until you close them.
 */
object OriginalMenu {
    private val log = LoggerFactory.getLogger("geode")

    /** Whether the next menu comes as the game draws it. */
    var isWanted = false
        private set

    /** The page that threw something. It is not drawn again. */
    private var broken: Screen? = null

    /** Whether you see one now. */
    val isShown get() = isWanted && Minecraft
        .getInstance()
        .gui
        .screen()
        .let { isOriginal(it) }

    fun isOriginal(screen: Screen?) = screen is AbstractContainerScreen<*> && screen !is StandsFor

    fun closed() {
        isWanted = false
    }

    /** From our page to the original. Without an open menu it is one command. */
    fun show(screen: Screen) {
        val command = (screen as? StandsFor)?.command
        isWanted = command == null || Chats.send(command)
        if (command == null) again(screen)
    }

    /** And back. */
    fun leave(screen: Screen) {
        isWanted = false
        again(screen)
    }

    /** The same menu in a new screen: nothing is sent, and the items stay, also the one on the mouse. */
    fun again(old: Screen) {
        val game = Minecraft.getInstance()
        val player = game.player ?: return
        val menu = (old as? AbstractContainerScreen<*>)?.menu
        // It gives the slots back their places; the new one may be the plain one of the game.
        if (menu != null) old.removed()
        when (menu) {
            is ChestMenu -> game.gui.setScreen(ContainerScreen(menu, player.inventory, old.title))
            is InventoryMenu -> game.gui.setScreen(InventoryScreen(player))
            else -> old.resize(old.width, old.height)
        }
    }

    /** Returns true for a page that must not be drawn. It goes as soon as this picture is done. */
    fun isBroken(screen: Screen) = (screen === broken).also { if (it) replace(screen) }

    /** A page threw [error] while it was made or drawn. */
    fun broke(name: String, error: Throwable, screen: Screen? = null) {
        log.error("The page for {} is broken, the original menu comes in its place", name, error)
        isWanted = true
        broken = screen
        if (screen != null) replace(screen)
    }

    private fun replace(screen: Screen) {
        val game = Minecraft.getInstance()
        game.schedule {
            if (game.gui.screen() !== screen) return@schedule
            broken = null
            if (screen is AbstractContainerScreen<*>) return@schedule again(screen)
            // Nobody pressed a key, so nothing may be sent.
            game.gui.setScreen(null)
            (screen as? StandsFor)?.command?.let {
                Chats.tell("§cThis page is broken. §f$it §copens the vanilla menu")
            }
        }
    }
}
