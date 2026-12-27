package dev.omega24.geode.module.storage

/** One move that makes room or puts like things together. You make it; Geode only shows it. */
class Idea(
    val title: String,
    val text: String,
    /** How many slots it frees. */
    val frees: Int,
    /** The [Thing.kind]s to look at for it. */
    val kinds: Set<Any>,
)

/** One stack. Two with the same [kind] fit into one slot, up to [most]. */
class Thing(val kind: Any, val name: String, val count: Int, val most: Int, val isForSack: Boolean)

class Page(val title: String, val free: Int, val things: List<Thing>)

/** Finds moves in what the pages held when you last saw them. */
object Ideas {
    private class Pile(val page: Page, val thing: Thing)

    /** The best come first. */
    fun of(pages: List<Page>): List<Idea> {
        val kinds = pages
            .flatMap { page -> page.things.filter { it.most > 1 }.map { Pile(page, it) } }
            .groupBy { it.thing.kind }
            .values
        val (sacked, others) = kinds.partition { it[0].thing.isForSack }
        val sacks = sacked.map { piles ->
            val thing = piles[0].thing
            Idea("${thing.name} into the sack", stacks(piles.size) + frees(piles.size), piles.size, setOf(thing.kind))
        }
        val halves = others.filter { spare(it) > 0 }
        val merge = if (halves.isEmpty()) {
            emptyList()
        } else {
            val free = halves.sumOf(::spare)
            val parts = halves.flatten().count { it.thing.count < it.thing.most }
            listOf(
                Idea(
                    "Merge split stacks",
                    "$parts part stacks, frees $free",
                    free,
                    halves.map { it[0].thing.kind }.toSet(),
                ),
            )
        }
        return (sacks + merge).sortedByDescending { it.frees } + others.mapNotNull(::gather)
    }

    /** What stands in two or more places goes where most of it is, when there is room for it. */
    private fun gather(piles: List<Pile>): Idea? {
        val places = piles.groupBy { it.page }
        if (places.size < 2) return null
        val home = places.maxBy { it.value.size }.key
        val away = piles.filter { it.page !== home }
        if (away.size > home.free) return null
        val from = if (places.size == 2) away[0].page.title else "${places.size - 1} places"
        val thing = piles[0].thing
        return Idea("${thing.name} to ${home.title}", "${stacks(away.size)}, $from", 0, setOf(thing.kind))
    }

    /** How many slots are free when the stacks are filled up. */
    private fun spare(piles: List<Pile>): Int {
        val most = piles[0].thing.most
        return piles.size - (piles.sumOf { it.thing.count } + most - 1) / most
    }

    private fun stacks(count: Int) = if (count == 1) "1 stack" else "$count stacks"

    private fun frees(count: Int) = if (count == 1) ", frees 1 slot" else ", frees $count slots"
}
