package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.SkyItems
import net.minecraft.client.Minecraft

/** How many of an item you own and where they are: with you, in sacks, on storage pages, in bags, in island chests. */
object Owned {
    /** [shelf] is null for the inventory, the sacks and the bags. */
    class HeldAt(val name: String, val count: Long, val shelf: Shelf? = null, private val isBag: Boolean = false) {
        val isChest get() = shelf?.at != null

        /** Supercraft reads the inventory, sacks and storage, but no chests and no bags. */
        val isAtHand get() = !isChest && !isBag
    }

    /** Built at the first question after a page has changed. */
    private var shelves: Map<String, List<HeldAt>>? = null

    internal fun start(scope: Scope) = with(scope) { StorageContents.changed.listen { shelves = null } }

    fun carried(id: String): Long {
        val inventory = Minecraft.getInstance().player?.inventory ?: return 0
        return (0 until SLOTS).map(inventory::getItem).filter { SkyItems.id(it) == id }.sumOf { it.count.toLong() }
    }

    fun places(id: String): List<HeldAt> =
        (listOf(HeldAt("here", carried(id)), HeldAt("Sacks", Sacks.count(id) ?: 0)) + index()[id].orEmpty() + bags(id))
            .filter { it.count > 0 }

    private fun bags(id: String) = Bags.counts(id).map { (page, count) -> HeldAt(page, count, isBag = true) }

    fun count(id: String) = places(id).sumOf { it.count }

    private fun index() = shelves ?: StorageContents.shelves
        .flatMap { shelf ->
            shelf.items
                .filter { !it.isEmpty }
                .groupingBy(SkyItems::id)
                .fold(0L) { sum, stack -> sum + stack.count }
                .map { (id, count) -> id to HeldAt(Names.of(shelf), count, shelf) }
        }.groupBy({ it.first }, { it.second })
        .also { shelves = it }

    private const val SLOTS = 36
}
