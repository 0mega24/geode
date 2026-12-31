package dev.omega24.geode.module.protect

import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.LockedItems
import dev.omega24.geode.game.Menus
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.frame
import net.minecraft.client.Minecraft
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.Slot

/** Two slots of your inventory that change places with a shift click. After SlotBinds of Odin (BSD-3). */
internal fun Scope.pairs(key: () -> String) {
    var first: Int? = null

    fun own(slot: Slot?): Int? {
        val player = Minecraft.getInstance().player ?: return null
        if (player.containerMenu !== player.inventoryMenu || slot?.container !== player.inventory) return null
        return slot.containerSlot
    }
    Menus.key.listen { press ->
        val slot = own(press.slot)?.takeIf { press.key == key() } ?: return@listen
        press.isUsed = true
        val other = first
        first = null
        if (other == slot) return@listen
        if (other == null) {
            if (LockedItems.partner(slot) ==
                null
            ) {
                first = slot
            } else {
                Chats.tell("§7No longer a pair").also { LockedItems.part(slot) }
            }
        } else if (slot >= HOTBAR && other >= HOTBAR) {
            Chats.tell("§cOne of the two has to be in the hotbar")
        } else {
            if (slot < HOTBAR) LockedItems.pair(other, slot) else LockedItems.pair(slot, other)
            Chats.tell("§aA pair: §7a shift click on one of them swaps them")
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
        if (slot == first || isPair) view.graphics.frame(view.slot.x, view.slot.y, 16, Theme.green, 0x28)
    }
}

private const val HOTBAR = 9
