package dev.omega24.geode

import dev.omega24.geode.module.storage.Ideas
import dev.omega24.geode.module.storage.Page
import dev.omega24.geode.module.storage.Thing
import org.junit.jupiter.api.TestFactory

/** An idea that is wrong costs more time than it saves. */
class IdeasTest {
    private fun page(number: Int, vararg things: Pair<String, Int>) = Page(
        "Ender Chest $number",
        9 - things.size,
        things.map { (name, count) -> Thing(name, name, count, if (name == "Sword") 1 else 64, name == "Egg") },
    )

    @TestFactory
    fun `ideas for the pages of a storage`() = table(
        Case(
            "sacks first, then half stacks, then what stands apart",
            listOf(
                page(1, "Opal" to 64, "Opal" to 64, "Opal" to 64),
                page(2, "Opal" to 64, "Jade" to 20, "Jade" to 20, "Egg" to 5, "Egg" to 16),
            ),
            listOf(
                "Egg into the sack: 2 stacks, frees 2 slots",
                "Merge split stacks: 2 part stacks, frees 1",
                "Opal to Ender Chest 1: 1 stack, Ender Chest 2",
            ),
        ),
        Case("no room", listOf(page(1, *Array(9) { "Opal" to 64 }), page(2, "Opal" to 64)), emptyList()),
        Case(
            "stacks that cannot be joined",
            listOf(page(1, "Opal" to 64, "Opal" to 3, "Sword" to 1, "Sword" to 1)),
            emptyList(),
        ),
    ) { pages -> Ideas.of(pages).map { "${it.title}: ${it.text}" } }
}
