package dev.omega24.geode

import dev.omega24.geode.data.Amount
import dev.omega24.geode.data.Catalog
import dev.omega24.geode.data.MissingIngredients
import dev.omega24.geode.data.Need
import dev.omega24.geode.data.Recipe
import org.junit.jupiter.api.TestFactory

/** A wrong number here sends you mining for nothing. */
class CraftsTest {
    private class Wish(val id: String, val count: Long = 1, vararg val own: Pair<String, Long>)

    private fun craft(out: String, count: Long, vararg parts: Pair<String, Long>) = Recipe(
        Recipe.RecipeKind.CRAFTING,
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

    private fun crafts(wish: Wish) = MissingIngredients(catalog) { wish.own.toMap()[it] ?: 0 }

    private fun Need.show(): String = "$id $have/$wanted" + if (parts.isEmpty()) "" else parts.map { it.show() }

    @TestFactory
    fun `what is missing is taken apart, what is there is not`() = table(
        Case(
            "sacks",
            Wish("LARGE", 3, "MEDIUM" to 1, "SMALL" to 2, "FLAWED" to 5, "FINE" to 30),
            "LARGE 0/3[MEDIUM 1/3[SMALL 2/2, FLAWED 5/16], FINE 30/24]",
        ),
        Case("parts that come four at a time", Wish("ARROW", 5), "ARROW 0/5[STICK 0/2]"),
        Case("a circle", Wish("LOOP"), "LOOP 0/1[POOL 0/2[LOOP 0/4]]"),
    ) { crafts(it).plan(it.id, it.count).show() }

    @TestFactory
    fun `the most you can make now`() = table(
        Case("one", Wish("LARGE", own = arrayOf("MEDIUM" to 1, "FINE" to 30)), 1L),
        Case("four from each", Wish("ARROW", own = arrayOf("STICK" to 2)), 8L),
        Case("without a recipe", Wish("SMALL", own = arrayOf("SMALL" to 9)), 0L),
    ) { crafts(it).most(it.id) }
}
