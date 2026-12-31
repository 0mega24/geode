package dev.omega24.geode.module.storage

import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Names
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.Shelf
import dev.omega24.geode.game.StorageContents
import dev.omega24.geode.game.hidden
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import net.minecraft.client.Minecraft
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.WeakHashMap

/** Looks for a [Query] in all that you have. */
class Finder(text: String, readsLore: Boolean) {
    /** Where some of it is. [shelf] is null for the inventory and the sacks. */
    class Place(val name: String, val count: Long, val icon: ItemStack, val shelf: Shelf? = null)

    private val query = Query(text, readsLore)
    private val known = WeakHashMap<ItemStack, Boolean>()
    val isEmpty get() = query.isEmpty

    fun has(stack: ItemStack): Boolean = !stack.isEmpty && known.getOrPut(stack) {
        query.finds(stack.plainName, stack.hidden ?: CompoundTag(), stack.lore)
    }

    /** The places with the most of it first. */
    fun places(): List<Place> {
        if (isEmpty) return emptyList()
        val inventory = Minecraft.getInstance().player?.inventory
        val carried = (0 until 36).sumOf { slot ->
            inventory?.getItem(slot)?.takeIf(::has)?.count ?: 0
        }
        val sacked = Sacks.all.entries
            .filter { it.value > 0 && query.finds(name(it.key)) }
            .sumOf { it.value }
        val shelves = StorageContents.shelves.map { shelf ->
            Place(Names.of(shelf), shelf.items.filter(::has).sumOf { it.count.toLong() }, icon(shelf), shelf)
        }
        return (shelves + Place(INVENTORY, carried.toLong(), PLAYER) + Place("Sacks", sacked, SACK))
            .filter { it.count > 0 }
            .sortedByDescending { it.count }
    }

    private fun name(id: String) = SkyItems.name(id).replace('_', ' ')

    companion object {
        const val INVENTORY = "Inventory"
        private val ENDER = ItemStack(Items.ENDER_CHEST)
        private val BACKPACK = ItemStack(Items.BUNDLE)
        private val CHEST = ItemStack(Items.CHEST)
        private val PLAYER = ItemStack(Items.LEATHER_CHESTPLATE)
        private val SACK = ItemStack(Items.BARREL)

        fun icon(shelf: Shelf) = when (shelf.kind) {
            Shelf.StorageKind.ENDER -> ENDER
            Shelf.StorageKind.BACKPACK -> BACKPACK
            Shelf.StorageKind.CHEST -> CHEST
        }
    }
}
