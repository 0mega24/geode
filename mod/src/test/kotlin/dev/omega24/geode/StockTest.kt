package dev.omega24.geode

import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.Shelf
import dev.omega24.geode.game.Stock
import dev.omega24.geode.module.storage.Sums
import kotlin.test.Test
import kotlin.test.assertEquals

/** Texts as Hypixel writes them; a page under a wrong name would show things where they are not. */
class StockTest {
    @Test
    fun `the title tells the page`() {
        val titles = mapOf(
            "Ender Chest (2/9)" to (Shelf.Kind.ENDER to 2),
            "Jumbo Backpack (Slot #1)" to (Shelf.Kind.BACKPACK to 1),
            "Greater Backpack ✦ (Slot #13)" to (Shelf.Kind.BACKPACK to 13),
            "Medium Backpack" to null,
            "Ender Chest" to null,
            "(1/3) Accessory Bag" to null,
        )
        titles.forEach { (title, page) -> assertEquals(page, Stock.page(title), title) }
    }

    @Test
    fun `a sack tells how much is in it`() {
        val egg = listOf("Stored: 5,362/20.2k", "", "Click to pickup!")
        assertEquals(listOf("EGG" to 5362L), Sacks.amounts("EGG", egg))
        val ruby = listOf(" Rough: 12,480", " Flawed: 7", " Fine: 0", "", "Stored: 13,040/60k")
        assertEquals(
            listOf("ROUGH_RUBY_GEM" to 12480L, "FLAWED_RUBY_GEM" to 7L, "FINE_RUBY_GEM" to 0L),
            Sacks.amounts("ROUGH_RUBY_GEM", ruby),
        )
        assertEquals(emptyList(), Sacks.amounts("LARGE_FORAGING_SACK", listOf("Click to view recipe!")))
    }

    @Test
    fun `sums are worked out and words are not`() {
        val sums = mapOf(
            "3*160+1.2k" to 1680.0,
            "2+3*4" to 14.0,
            "(2+3)*4" to 20.0,
            "2^3^2" to 512.0,
            "-5+2" to -3.0,
            "3s" to 192.0,
            "1,000 / 8" to 125.0,
            "12" to null,
            "ruby" to null,
            "3*" to null,
            "1/0" to null,
            "" to null,
        )
        sums.forEach { (text, value) -> assertEquals(value, Sums.of(text), text) }
    }
}
