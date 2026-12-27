package dev.omega24.geode.module.protect

import dev.omega24.geode.core.Kind
import dev.omega24.geode.core.Module
import dev.omega24.geode.core.Page
import dev.omega24.geode.core.Scope
import dev.omega24.geode.game.Boards
import dev.omega24.geode.game.Chats
import dev.omega24.geode.game.Incoming
import dev.omega24.geode.game.Kept
import dev.omega24.geode.game.Menus
import dev.omega24.geode.game.SlotUse
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import dev.omega24.geode.hud.Theme
import dev.omega24.geode.hud.mark
import net.minecraft.client.Minecraft
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.item.ItemStack

/** Keeps items from being dropped, sold, salvaged or traded. The menus are those of Skyblocker (LGPL-3.0). */
class Main : Module() {
    override val page = Page.ITEMS
    override val title = "Keep items and slots"
    override val help = "Point at an item and press the key: it cannot be dropped, sold or traded any more"

    override fun Scope.start() {
        Kept.start()
        onStop(Kept::stop)
        val itemKey by setting("itemKey", "Key that keeps the item", "key.keyboard.v", Kind.Key)
        val slotKey by setting("slotKey", "Key that locks the slot", "key.keyboard.l", Kind.Key)
        val pairKey by setting(
            "pairKey",
            "Key that pairs two slots: a shift click swaps them",
            "key.keyboard.b",
            Kind.Key,
        )
        val inDungeons by switch("dungeons", "Let the drop key work in dungeons, for class abilities")

        val coop by switch("coop", "/coopadd needs a second time, so nobody talks you into it")
        var asked = ""
        var until = 0L
        Chats.commanding.listen { command ->
            if (!coop || !command.line.startsWith("coopadd ", ignoreCase = true)) return@listen
            val now = System.currentTimeMillis()
            if (command.line == asked && now < until) return@listen
            asked = command.line
            until = now + SURE
            command.isStopped = true
            Chats
                .tell("§cThis gives §f${command.line.substringAfter(' ')}§c all that you own. §7Send it again to do it")
        }

        // Before the locks, which look at the swap as well.
        pairs { pairKey }
        Incoming.key.listen { key ->
            val player = Minecraft.getInstance().player
            if (player == null || !Boards.place.inSkyBlock) return@listen
            if (key == itemKey) keep(player.mainHandItem)
            if (key == slotKey) lock(player.inventory.selectedSlot)
        }
        Menus.key.listen { press ->
            val slot = press.slot ?: return@listen
            val isOwn = slot.container === Minecraft.getInstance().player?.inventory
            if (press.key == itemKey && (isOwn || STORAGE.containsMatchIn(press.menu))) {
                keep(slot.item)
                press.isUsed = true
            }
            if (press.key == slotKey && isOwn) {
                lock(slot.containerSlot)
                press.isUsed = true
            }
        }
        Menus.slotUsed.listen { if (isUnsafe(it)) it.isStopped = true }
        Kept.dropping.listen {
            val isAbility = inDungeons && Boards.place.island.contains("Catacombs")
            if (!isAbility && (Kept.has(it.stack) || Kept.hasSlot(it.slot))) it.isStopped = true
        }
        Menus.overItem.listen { view ->
            val slot = view.slot
            // Both at once, such as a kept drill in a locked slot, stand side by side.
            if (Kept.has(slot.item)) view.graphics.mark(Kept.STAR, slot.x + 9, slot.y, 0.75f)
            if (Kept.hasSlot(slot)) view.graphics.mark(Kept.LOCKED, slot.x, slot.y, 0.75f)
        }
    }

    private fun isUnsafe(use: SlotUse): Boolean {
        val slot = use.slot
        // Outside the window: what you hold on the mouse would fall.
        if (slot == null) return use.input == ContainerInput.PICKUP && Kept.has(use.held)
        if (Kept.hasSlot(slot) || swapsLocked(use)) return true
        if (!Kept.has(slot.item)) return false
        return use.input == ContainerInput.THROW || SELLING.containsMatchIn(use.menu) || isShop() ||
            (use.menu == "Chest" && Boards.place.island.contains("Catacombs"))
    }

    /** A number key over any slot also moves what is in that hotbar slot. */
    private fun swapsLocked(use: SlotUse) = use.input == ContainerInput.SWAP && Kept.hasSlot(use.button)

    private fun isShop() = Minecraft
        .getInstance()
        .player
        ?.containerMenu
        ?.slots
        .orEmpty()
        .any { slot -> slot.item.plainName in SHOP || slot.item.lore.any { "buyback" in it } }

    private fun keep(stack: ItemStack) {
        if (stack.isEmpty) return
        val answer = when (Kept.toggle(stack)) {
            true -> "§aKept: "
            false -> "§7Not kept any more: "
            null -> "§cHas no number of its own, lock the slot instead: "
        }
        Chats.tell(Theme.paint(answer).copy().append(stack.hoverName))
    }

    private fun lock(slot: Int) = Chats.tell(if (Kept.toggleSlot(slot)) "§aSlot locked" else "§7Slot open")

    private companion object {
        const val SURE = 15_000L

        /** `You  ` with two spaces is the trade menu. */
        val SELLING = Regex("""^Salvage Items$|^You  |Auction House$|^Create (?:BIN )?Auction$""")
        val STORAGE =
            Regex("""^(?:Rift )?Storage|^Ender Chest|Chest|Backpack.*\(Slot #|Loadouts|Pets|(?:Equipment|Armor) Sets""")
        val SHOP = setOf("Sell Item", "Sell Inventory")
    }
}
