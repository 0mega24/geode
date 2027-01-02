package dev.omega24.geode.game

import dev.omega24.geode.core.Scope
import dev.omega24.geode.data.SkyItems
import net.minecraft.client.Minecraft
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack

/** How many of an item you own and where they are: with you, in sacks, on storage pages, in bags, in island chests. */
object Owned {
    /** [shelf] is null for the inventory, the sacks and the bags. */
    class HeldAt(val name: String, val count: Long, val shelf: Shelf? = null, internal val isBag: Boolean = false) {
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
        (listOf(HeldAt(HERE, carried(id)), HeldAt(SACKS, Sacks.count(id) ?: 0)) + index()[id].orEmpty() + bags(id))
            .filter { it.count > 0 }

    /** Where you have more of [stack] than in the place that the mouse is on. */
    fun others(stack: ItemStack): List<HeldAt> {
        val all = places(SkyItems.id(stack).ifEmpty { return emptyList() })
        val slot = Menus.pointed?.takeIf { it.item === stack } ?: return all
        if (slot.container is Inventory) {
            return besides(all, HERE.takeIf { slot.containerSlot < SLOTS }, stack.count)
        }
        val title = Menus.title
        val shown = StorageContents.shown(title)
        if (shown != null) return all.filter { it.shelf !== shown }
        val page = if (title.endsWith(" Sack")) SACKS else Bags.page(title) ?: return all
        return besides(all, page, stack.count)
    }

    /** Without the [place], or without so [many] that you wear: the wardrobe has those too. */
    internal fun besides(all: List<HeldAt>, place: String?, many: Int): List<HeldAt> {
        if (place != null) return all.filter { it.name != place || it.shelf != null }
        val worn = all.firstOrNull { it.isBag } ?: return all
        return all.mapNotNull { one ->
            if (one !== worn) one else HeldAt(one.name, one.count - many, isBag = true).takeIf { it.count > 0 }
        }
    }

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
    private const val HERE = "here"
    private const val SACKS = "Sacks"
}
