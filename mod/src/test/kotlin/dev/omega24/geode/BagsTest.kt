package dev.omega24.geode

import dev.omega24.geode.game.Bags
import org.junit.jupiter.api.TestFactory

class BagsTest {
    @TestFactory
    fun `what a page of a bag is called`() = table(
        "(1/3) Armor Sets" gives "Wardrobe 1",
        "(2/2) Equipment Sets" gives "Equipment Sets 2",
        "Accessory Bag (2/3)" gives "Accessory Bag 2",
        "Accessory Bag" gives "Accessory Bag",
        "Personal Vault" gives "Vault",
        "Accessory Bag Thaumaturgy" gives null,
        "(1/3) Loadouts" gives null,
        "Ender Chest (1/9)" gives null,
    ) { Bags.page(it) }
}
