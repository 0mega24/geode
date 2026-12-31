package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.core.log
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket
import net.minecraft.util.Util
import net.minecraft.world.item.ItemStack

/**
 * What you saw stays until the next menu of the server has all its items. Hypixel opens a menu empty, then come the panes
 * and the rest, over several ticks. Otherwise the plain chest flashes up before our card.
 */
object KeepMenuUntilLoaded {
    private var next: ContainerScreen? = null
    private var isOpening = false
    private var openedAt = 0L
    private var wait = 0
    private var isQuiet = false
    private var sinceUse = LONG
    private var closing = -1

    /** What you still see while its menu is closed already. */
    private var held: Screen? = null

    internal fun start(scope: Scope) = with(scope) {
        Menus.slotUsed.listen { asked() }
        GameEvents.packet.listen {
            val id = when (it) {
                is ClientboundContainerSetContentPacket -> it.containerId()
                is ClientboundContainerSetSlotPacket -> it.containerId
                else -> return@listen
            }
            val menu = next?.menu ?: return@listen
            if (id != menu.containerId) return@listen
            isQuiet = false
            // The last slot is filled last. When our card knows what to do with it, it shows in the very next picture.
            val last = menu.container.getItem(menu.container.containerSize - 1)
            if (!last.isEmpty && (next as? OwnSlots)?.isReady() == true) show()
        }
        GameEvents.tick.listen { game ->
            sinceUse++
            if (closing >= 0 && --closing < 0) {
                // Something else may have come in its place, such as the screen of a new world.
                val screen = game.gui.screen()
                if (screen === held || screen is AbstractContainerScreen<*>) game.player?.clientSideCloseContainer()
                held = null
            }
            val menu = next?.menu ?: return@listen
            val hasItems = (0 until menu.container.containerSize).any { !menu.container.getItem(it).isEmpty }
            // A whole tick without a change: it is complete.
            if (--wait <= 0 || (isQuiet && hasItems)) show()
            isQuiet = true
        }
    }

    /** Around the packet that opens a menu. */
    fun opens(open: Runnable) {
        settle()
        isOpening = true
        try {
            open.run()
        } finally {
            isOpening = false
        }
    }

    /** Returns true when the game must not show it yet. */
    fun holds(screen: Screen?): Boolean {
        // The old menu is gone: what you open from here on is yours, and stays.
        if (screen == null) settle()
        if (!isOpening || screen !is ContainerScreen || !Boards.place.inSkyBlock) return false
        // A real chest may well be empty.
        if (screen.title.string == "Chest" || screen.title.string == "Large Chest") return false
        next = Menus.dress(screen) as ContainerScreen
        openedAt = Util.getMillis()
        wait = LONGEST
        isQuiet = false
        return true
    }

    /** You clicked in a slot, or sent a command: the server may answer with another menu. */
    internal fun asked() {
        if (Minecraft.getInstance().gui.screen() != null) sinceUse = 0
    }

    /** The server has closed the old menu or opened the next one, and you do not see that yet. */
    val isComing get() = closing >= 0 || next != null

    /** Returns true when the server closed the menu that you just asked something of: mostly another one follows. */
    fun delaysClose(): Boolean {
        if (sinceUse > SOON || !Boards.place.inSkyBlock) return false
        val game = Minecraft.getInstance()
        val player = game.player ?: return false
        held = game.gui.screen() ?: return false
        closing = CLOSE
        // Only the picture stays. The server gives back what was on the mouse, and hears no more of this menu.
        if (player.containerMenu !== player.inventoryMenu) {
            player.containerMenu.carried = ItemStack.EMPTY
            player.containerMenu = player.inventoryMenu
        }
        return true
    }

    /**
     * You leave the menu. Returns true when the server closed it before. Then it must not hear of it: it would close the
     * next one.
     */
    fun wasClosed(): Boolean = (closing >= 0).also { settle() }

    private fun settle() {
        closing = -1
        held = null
    }

    private fun show() {
        val screen = next ?: return
        next = null
        val game = Minecraft.getInstance()
        // You closed it before it came.
        if (game.player?.containerMenu !== screen.menu) return
        game.gui.setScreen(screen)
        // The mouse was free all the time. A menu that you open later has it in the middle.
        Menus.keptCursor()
        StorageContents.look(game)
        log.info("The menu {} showed {} ms after it was opened", screen.title.string, Util.getMillis() - openedAt)
    }

    /** So long a click or a command waits for its answer, in milliseconds: longer than a slow moment of Hypixel. */
    const val ANSWER_MS = 1500

    /** In ticks. */
    private const val LONGEST = 6
    private const val SOON = ANSWER_MS / 50
    private const val CLOSE = 2
    private const val LONG = 1000
}
