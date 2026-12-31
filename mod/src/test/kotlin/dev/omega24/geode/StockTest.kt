package dev.omega24.geode

import dev.omega24.geode.data.Calculator
import dev.omega24.geode.game.Sacks
import dev.omega24.geode.game.Shelf.StorageKind
import dev.omega24.geode.game.StorageContents
import dev.omega24.geode.module.storage.Tab
import org.junit.jupiter.api.TestFactory

/** Texts as Hypixel writes them; a page under a wrong name would show things where they are not. */
class StockTest {
    @TestFactory
    fun `the title tells the page`() = table(
        "Ender Chest (2/9)" gives (StorageKind.ENDER to 2),
        "Jumbo Backpack (Slot #1)" gives (StorageKind.BACKPACK to 1),
        "Greater Backpack ✦ (Slot #13)" gives (StorageKind.BACKPACK to 13),
        "Medium Backpack" gives null,
        "Ender Chest" gives null,
        "(1/3) Accessory Bag" gives null,
        rule = StorageContents::page,
    )

    @TestFactory
    fun `a sack tells how much is in it`() = table(
        ("EGG" to listOf("Stored: 5,362/20.2k", "", "Click to pickup!")) gives listOf("EGG" to 5362L),
        ("ROUGH_RUBY_GEM" to listOf(" Rough: 12,480", " Flawed: 7", " Fine: 0", "", "Stored: 13,040/60k")) gives
            listOf("ROUGH_RUBY_GEM" to 12480L, "FLAWED_RUBY_GEM" to 7L, "FINE_RUBY_GEM" to 0L),
        ("LARGE_FORAGING_SACK" to listOf("Click to view recipe!")) gives emptyList(),
    ) { (id, lore) -> Sacks.amounts(id, lore) }

    @TestFactory
    fun `sums are worked out and words are not`() = table(
        "3*160+1.2k" gives 1680.0,
        "2+3*4" gives 14.0,
        "(2+3)*4" gives 20.0,
        "2^3^2" gives 512.0,
        "-5+2" gives -3.0,
        "3s" gives 192.0,
        "1,000 / 8" gives 125.0,
        "12" gives null,
        "ruby" gives null,
        "3*" gives null,
        "1/0" gives null,
        "" gives null,
        rule = Calculator::of,
    )

    @TestFactory
    fun `the page that you open is on the tab that shows`() = table(
        Case("the ender chest", Triple(Tab(StorageKind.ENDER), StorageKind.ENDER, false), Tab(StorageKind.ENDER)),
        Case("a backpack", Triple(Tab(StorageKind.ENDER), StorageKind.BACKPACK, false), Tab(StorageKind.BACKPACK)),
        Case("in your layout", Triple(Tab(layout = "Mining"), StorageKind.BACKPACK, true), Tab(layout = "Mining")),
        Case(
            "not in your layout",
            Triple(Tab(layout = "Mining"), StorageKind.BACKPACK, false),
            Tab(StorageKind.BACKPACK),
        ),
        Case("all pages", Triple(Tab(), StorageKind.ENDER, false), Tab()),
    ) { (tab, kind, isInLayout) -> tab.after(kind, isInLayout) }
}
