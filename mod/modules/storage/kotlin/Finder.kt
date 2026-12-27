package dev.omega24.geode.module.storage

import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.Shelf
import dev.omega24.geode.game.Stock
import dev.omega24.geode.game.lore
import dev.omega24.geode.game.plainName
import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.WeakHashMap

/** What you look for: all the words, in any order, in the name of an item. */
class Finder(text: String, private val readsLore: Boolean) {
    /** Where some of it is. [shelf] is null for the inventory and the sacks. */
    class Place(val name: String, val count: Long, val icon: ItemStack, val shelf: Shelf? = null)

    private val words = text.lowercase().split(' ').filter { it.isNotEmpty() }
    private val known = WeakHashMap<ItemStack, Boolean>()
    val isEmpty get() = words.isEmpty()

    fun has(stack: ItemStack): Boolean = !stack.isEmpty && known.getOrPut(stack) {
        has(stack.plainName) || (readsLore && stack.lore.any(::has))
    }

    private fun has(text: String): Boolean {
        val low = text.lowercase()
        return words.all { it in low }
    }

    /** The places with the most of it first. */
    fun places(): List<Place> {
        if (isEmpty) return emptyList()
        val inventory = Minecraft.getInstance().player?.inventory
        val carried = (0 until 36).sumOf { slot ->
            inventory?.getItem(slot)?.takeIf(::has)?.count ?: 0
        }
        val sacked = Sacks.all.entries
            .filter { it.value > 0 && has(name(it.key)) }
            .sumOf { it.value }
        val shelves = Stock.shelves.map { shelf ->
            Place(Names.of(shelf), shelf.items.filter(::has).sumOf { it.count.toLong() }, icon(shelf), shelf)
        }
        return (shelves + Place("Inventory", carried.toLong(), PLAYER) + Place("Sacks", sacked, SACK))
            .filter { it.count > 0 }
            .sortedByDescending { it.count }
    }

    private fun name(id: String) = SkyItems.catalog
        ?.items
        ?.get(id)
        ?.name
        ?.replace(CODES, "") ?: id.replace('_', ' ')

    companion object {
        private val CODES = Regex("§.")
        private val ENDER = ItemStack(Items.ENDER_CHEST)
        private val BACKPACK = ItemStack(Items.BUNDLE)
        private val CHEST = ItemStack(Items.CHEST)
        private val PLAYER = ItemStack(Items.LEATHER_CHESTPLATE)
        private val SACK = ItemStack(Items.BARREL)

        fun icon(shelf: Shelf) = when (shelf.kind) {
            Shelf.Kind.ENDER -> ENDER
            Shelf.Kind.BACKPACK -> BACKPACK
            Shelf.Kind.CHEST -> CHEST
        }
    }
}
