package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.SkyItems
import net.minecraft.client.Minecraft

/** How many of an item you own and where they are: with you, in sacks, on storage pages, in island chests. */
object Owned {
    /** [shelf] is null for the inventory and the sacks. */
    class Place(val name: String, val count: Long, val shelf: Shelf? = null) {
        /** Supercraft reads the inventory, sacks and storage, but no chests. */
        val isChest get() = shelf?.at != null
    }

    /** Built at the first question after a page has changed. */
    private var shelves: Map<String, List<Place>>? = null

    internal fun start(scope: Scope) = with(scope) { Stock.changed.listen { shelves = null } }

    fun carried(id: String): Long {
        val inventory = Minecraft.getInstance().player?.inventory ?: return 0
        return (0 until SLOTS).map(inventory::getItem).filter { SkyItems.id(it) == id }.sumOf { it.count.toLong() }
    }

    fun places(id: String): List<Place> =
        (listOf(Place("here", carried(id)), Place("Sacks", Sacks.count(id) ?: 0)) + index()[id].orEmpty())
            .filter { it.count > 0 }

    fun count(id: String) = places(id).sumOf { it.count }

    private fun index() = shelves ?: Stock.shelves
        .flatMap { shelf ->
            shelf.items
                .filter { !it.isEmpty }
                .groupingBy(SkyItems::id)
                .fold(0L) { sum, stack -> sum + stack.count }
                .map { (id, count) -> id to Place(Names.of(shelf), count, shelf) }
        }.groupBy({ it.first }, { it.second })
        .also { shelves = it }

    private const val SLOTS = 36
}
