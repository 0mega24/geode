package dev.omega24.geode

import dev.omega24.geode.module.storage.Ideas
import dev.omega24.geode.module.storage.Page
import dev.omega24.geode.module.storage.Thing
import kotlin.test.Test
import kotlin.test.assertEquals

/** An idea that is wrong costs more time than it saves. */
class IdeasTest {
    private fun page(number: Int, vararg things: Pair<String, Int>) = Page(
        "Ender Chest $number",
        9 - things.size,
        things.map { (name, count) -> Thing(name, name, count, if (name == "Sword") 1 else 64, name == "Egg") },
    )

    private fun ideas(vararg pages: Page) = Ideas.of(pages.toList()).map { "${it.title}: ${it.text}" }

    @Test
    fun `sacks first, then half stacks, then what stands apart`() {
        val home = page(1, "Opal" to 64, "Opal" to 64, "Opal" to 64)
        val away = page(2, "Opal" to 64, "Jade" to 20, "Jade" to 20, "Egg" to 5, "Egg" to 16)
        assertEquals(
            listOf(
                "Egg into the sack: 2 stacks, frees 2 slots",
                "Merge split stacks: 2 part stacks, frees 1",
                "Opal to Ender Chest 1: 1 stack, Ender Chest 2",
            ),
            ideas(home, away),
        )
    }

    @Test
    fun `nothing goes where there is no room`() {
        val full = page(1, *Array(9) { "Opal" to 64 })
        assertEquals(emptyList(), ideas(full, page(2, "Opal" to 64)))
    }

    @Test
    fun `stacks that cannot be joined stay`() =
        assertEquals(emptyList(), ideas(page(1, "Opal" to 64, "Opal" to 3, "Sword" to 1, "Sword" to 1)))
}
