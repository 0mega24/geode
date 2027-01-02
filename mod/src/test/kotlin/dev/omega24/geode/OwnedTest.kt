package dev.omega24.geode

import dev.omega24.geode.game.Owned
import dev.omega24.geode.game.Owned.HeldAt
import org.junit.jupiter.api.TestFactory

/** What "You also have" says; the place that you point at is no part of it. */
class OwnedTest {
    private val here = HeldAt("here", 3)
    private val sacks = HeldAt("Sacks", 40)
    private val wardrobe = HeldAt("Wardrobe 1", 1, isBag = true)

    @TestFactory
    fun `where you have more`() = table(
        Case("only in your inventory", listOf(here) to "here", emptyList()),
        Case("in the sacks too", listOf(here, sacks) to "here", listOf("Sacks 40")),
        Case("you wear the one of the wardrobe", listOf(wardrobe) to null, emptyList()),
        Case("you wear one and carry more", listOf(here, wardrobe) to null, listOf("here 3")),
        Case(
            "the wardrobe has one more than you wear",
            listOf(HeldAt("Wardrobe 1", 2, isBag = true)) to null,
            listOf("Wardrobe 1 1"),
        ),
    ) { (all, place) -> Owned.besides(all, place, 1).map { "${it.name} ${it.count}" } }
}
