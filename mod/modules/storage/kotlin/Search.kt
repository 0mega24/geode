package dev.omega24.geode.module.storage

import dev.omega24.geode.core.grouped
import dev.omega24.geode.data.Calculator
import dev.omega24.geode.data.SkyItems
import dev.omega24.geode.game.Names
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.Shelf
import dev.omega24.geode.game.StorageContents
import dev.omega24.geode.game.plainName
import net.minecraft.world.item.ItemStack
import java.util.Locale
import java.util.WeakHashMap

/** What you look for on the board: words, or the things of an idea that you clicked. A sum is worked out instead. */
class Search(private val view: View) {
    /** Equal for two stacks that go into one slot. */
    private class Same(val stack: ItemStack) {
        private val hash = ItemStack.hashItemAndComponents(stack)

        override fun hashCode() = hash

        override fun equals(other: Any?) = other is Same && ItemStack.isSameItemSameComponents(stack, other.stack)
    }

    /** One stack for each kind, to show with an idea. */
    private val icons = HashMap<Any, ItemStack>()
    private val wanted = WeakHashMap<ItemStack, Boolean>()
    private var finder = Finder("", false)
    private var sum: Double? = null

    /** Where the words are found. */
    var places = emptyList<Finder.Place>()
        private set
    var ideas = emptyList<Idea>()
        private set

    /** The idea that you clicked shows its items like a search does. */
    var idea: Idea? = null
        private set

    val hasWords get() = !finder.isEmpty
    val isLooking get() = idea != null || hasWords

    /** What stands at the right of the search. */
    val total get(): String {
        val sum = sum
        return when {
            sum != null -> "= " + number(sum)
            !hasWords -> ""
            places.isEmpty() -> "Not found"
            places.size == 1 -> "${grouped(places[0].count)} in 1 place"
            else -> "${grouped(places.sumOf { it.count })} in ${places.size} places"
        }
    }

    fun renew() {
        sum = Calculator.of(view.search)
        finder = Finder(if (sum == null) view.search else "", view.readsLore())
        wanted.clear()
        places = finder.places()
        ideas = if (!view.showsIdeas()) {
            emptyList()
        } else {
            icons.clear()
            Ideas.of(StorageContents.shelves.map(::page))
        }
    }

    fun wants(stack: ItemStack): Boolean {
        val idea = idea ?: return finder.has(stack)
        return !stack.isEmpty && wanted.getOrPut(stack) { Same(stack) in idea.kinds }
    }

    fun icon(one: Idea) = icons[one.kinds.first()]

    /** Null for none; the one that is on goes off. */
    fun turn(one: Idea?) {
        idea = if (idea === one) null else one
        wanted.clear()
    }

    private fun page(shelf: Shelf): Page {
        val things = shelf.items.filter { !it.isEmpty }.map { stack ->
            val kind = Same(stack)
            icons.putIfAbsent(kind, stack)
            Thing(kind, stack.plainName, stack.count, stack.maxStackSize, Sacks.count(SkyItems.id(stack)) != null)
        }
        return Page(Names.of(shelf), if (shelf.read == 0L) 0 else shelf.free, things)
    }

    private fun number(value: Double) = "%,.${if (value % 1 == 0.0) 0 else 2}f".format(Locale.ROOT, value)
}
