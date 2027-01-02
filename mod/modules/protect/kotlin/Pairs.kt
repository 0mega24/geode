package dev.omega24.geode.module.protect

import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Keys
import dev.omega24.geode.game.LockedItems
import dev.omega24.geode.game.Menus
import dev.omega24.geode.hud.BesidePage
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.frame
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.Slot

/** Two slots of your inventory that change places with a shift click. After SlotBinds of Odin (BSD-3). */
internal fun Scope.pairs(key: () -> String) {
    val waiting = Waiting()

    fun own(slot: Slot?): Int? {
        val player = Minecraft.getInstance().player ?: return null
        if (player.containerMenu !== player.inventoryMenu || slot?.container !== player.inventory) return null
        return slot.containerSlot
    }
    Menus.key.listen { press ->
        if (press.key == ESCAPE && waiting.slot != null) {
            waiting.slot = null
            press.isUsed = true
        }
        val slot = own(press.slot)?.takeIf { press.key == key() } ?: return@listen
        press.isUsed = true
        val other = waiting.slot
        waiting.slot = null
        if (other == slot) return@listen
        if (other == null) {
            if (LockedItems.partner(slot) == null) {
                waiting.slot = slot
            } else {
                LockedItems.part(slot)
                Chats.tell("§7Pair removed")
            }
        } else if (slot >= HOTBAR && other >= HOTBAR) {
            Chats.tell("§cOne slot must be in the hotbar")
        } else {
            if (slot < HOTBAR) LockedItems.pair(other, slot) else LockedItems.pair(slot, other)
            Chats.tell("§aPaired: §7shift-click one to swap")
        }
    }
    Menus.slotUsed.listen { use ->
        if (use.input != ContainerInput.QUICK_MOVE || !use.held.isEmpty) return@listen
        val slot = own(use.slot) ?: return@listen
        val other = LockedItems.partner(slot) ?: return@listen
        use.isStopped = true
        val (far, hotbar) = if (other < HOTBAR) slot to other else other to slot
        val menu = Minecraft.getInstance().player?.inventoryMenu ?: return@listen
        val index = menu.slots.indexOfFirst { own(it) == far }
        Menus.click(index, ContainerInput.SWAP, hotbar)
    }
    Menus.overItem.listen { view ->
        val slot = own(view.slot) ?: return@listen
        val pointed = own(Menus.pointed)
        val isPair = pointed != null && LockedItems.partner(slot) != null &&
            (slot == pointed || LockedItems.partner(slot) == pointed)
        val isFirst = slot == waiting.slot
        if (isFirst || isPair) view.graphics.frame(view.slot.x, view.slot.y, 16, Theme.green, 0x28)
        if (isFirst) waiting.tell(view.graphics, key())
    }
}

/** The slot that waits for its partner, until you close the menu in which you chose it. */
private class Waiting {
    private var menu: Screen? = null
    var slot: Int? = null
        get() = field.takeIf { menu === Minecraft.getInstance().gui.screen() }
        set(new) {
            field = new
            menu = Minecraft.getInstance().gui.screen()
        }

    /**
     * At the mouse, wherever that is; the items tell nothing meanwhile. The word before the key is small, or a tooltip
     * would read `Press V` as level 5.
     */
    fun tell(graphics: GuiGraphicsExtractor, key: String) {
        val game = Minecraft.getInstance()
        val (x, y) = game.mouseHandler.run { getScaledXPos(game.window).toInt() to getScaledYPos(game.window).toInt() }
        BesidePage.atMouse(graphics, "Now press ${Keys.name(key)} on the other slot", x, y)
    }
}

private const val HOTBAR = 9
private const val ESCAPE = "key.keyboard.escape"
