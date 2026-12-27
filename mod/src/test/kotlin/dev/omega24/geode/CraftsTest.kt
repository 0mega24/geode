package dev.omega24.geode

import dev.omega24.geode.data.Amount
import dev.omega24.geode.data.Catalog
import dev.omega24.geode.data.Crafts
import dev.omega24.geode.data.Need
import dev.omega24.geode.data.Recipe
import kotlin.test.Test
import kotlin.test.assertEquals

/** A wrong number here sends you mining for nothing. */
class CraftsTest {
    private fun craft(out: String, count: Long, vararg parts: Pair<String, Long>) = Recipe(
        Recipe.Kind.CRAFTING,
        parts.map { Amount(it.first, it.second) },
        listOf(Amount(out, count)),
    )

    private val catalog = Catalog(
        emptyMap(),
        emptyMap(),
        listOf(
            craft("LARGE", 1, "MEDIUM" to 1, "FINE" to 4, "FINE" to 4),
            craft("MEDIUM", 1, "SMALL" to 1, "FLAWED" to 8),
            craft("FLAWED", 9, "BLOCK" to 1),
            craft("BLOCK", 1, "FLAWED" to 9),
            craft("ARROW", 4, "STICK" to 1),
            craft("LOOP", 1, "POOL" to 2),
            craft("POOL", 1, "LOOP" to 2),
        ),
    )

    private fun crafts(vararg own: Pair<String, Long>) = Crafts(catalog) { own.toMap()[it] ?: 0 }

    private fun Need.show(): String = "$id $have/$wanted" + if (parts.isEmpty()) "" else parts.map { it.show() }

    @Test
    fun `what is missing is taken apart, what is there is not`() = assertEquals(
        "LARGE 0/3[MEDIUM 1/3[SMALL 2/2, FLAWED 5/16], FINE 30/24]",
        crafts("MEDIUM" to 1, "SMALL" to 2, "FLAWED" to 5, "FINE" to 30).plan("LARGE", 3).show(),
    )

    @Test
    fun `parts that come four at a time and circles`() {
        assertEquals("ARROW 0/5[STICK 0/2]", crafts().plan("ARROW", 5).show())
        assertEquals("LOOP 0/1[POOL 0/2[LOOP 0/4]]", crafts().plan("LOOP", 1).show())
    }

    @Test
    fun `the most you can make now`() {
        assertEquals(1, crafts("MEDIUM" to 1, "FINE" to 30).most("LARGE"))
        assertEquals(8, crafts("STICK" to 2).most("ARROW"))
        assertEquals(0, crafts("SMALL" to 9).most("SMALL"))
    }
}
