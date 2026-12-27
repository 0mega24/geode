package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.gui.screens.inventory.ContainerScreen
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket

/**
 * What you saw stays until the next menu of the server has its items. Hypixel opens a menu empty and fills it later, so
 * otherwise an empty chest flashes up in between.
 */
object Opening {
    private var next: ContainerScreen? = null
    private var isOpening = false
    private var wait = 0
    private var isQuiet = false
    private var sinceUse = LONG
    private var closing = -1

    internal fun start(scope: Scope) = with(scope) {
        Menus.slotUsed.listen { sinceUse = 0 }
        Incoming.packet.listen {
            val id = when (it) {
                is ClientboundContainerSetContentPacket -> it.containerId()
                is ClientboundContainerSetSlotPacket -> it.containerId
                else -> return@listen
            }
            val menu = next?.menu ?: return@listen
            if (id != menu.containerId) return@listen
            isQuiet = false
            // The last slot is filled last; most menus have a pane there.
            if (!menu.container.getItem(menu.container.containerSize - 1).isEmpty) show()
        }
        Incoming.tick.listen { game ->
            sinceUse++
            if (closing >= 0 && --closing < 0) game.player?.clientSideCloseContainer()
            val menu = next?.menu ?: return@listen
            val hasItems = (0 until menu.container.containerSize).any { !menu.container.getItem(it).isEmpty }
            if (--wait <= 0 || (isQuiet && hasItems)) show()
            isQuiet = true
        }
    }

    /** Around the packet that opens a menu. */
    fun opens(open: Runnable) {
        closing = -1
        isOpening = true
        try {
            open.run()
        } finally {
            isOpening = false
        }
    }

    /** Returns true when the game must not show it yet. */
    fun holds(screen: Screen?): Boolean {
        if (!isOpening || screen !is ContainerScreen || !Boards.place.inSkyBlock) return false
        // A real chest may well be empty.
        if (screen.title.string == "Chest" || screen.title.string == "Large Chest") return false
        next = screen
        wait = LONGEST
        isQuiet = false
        return true
    }

    /** Returns true when the server closed the menu that you just clicked in: mostly another one follows at once. */
    fun delaysClose(): Boolean {
        if (sinceUse > SOON || !Boards.place.inSkyBlock) return false
        if (Minecraft.getInstance().gui.screen() !is AbstractContainerScreen<*>) return false
        closing = CLOSE
        return true
    }

    private fun show() {
        val screen = next ?: return
        next = null
        val game = Minecraft.getInstance()
        // You closed it before it came.
        if (game.player?.containerMenu !== screen.menu) return
        game.gui.setScreen(screen)
        Stock.look(game)
    }

    /** In ticks. */
    private const val LONGEST = 6
    private const val SOON = 10
    private const val CLOSE = 2
    private const val LONG = 1000
}
